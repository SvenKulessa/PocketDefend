package com.example.devicecare

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.biometrics.BiometricManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import com.example.core.evidence.Availability
import com.example.core.evidence.DeviceEvidence
import com.example.core.evidence.ObservationContract
import com.example.core.evidence.RiskLevel
import com.example.core.scoring.DeviceAssessment
import com.example.core.scoring.DeviceModel
import com.example.core.scoring.DeviceScoringDispatcher
import com.example.core.scoring.StaticDeviceModelRegistry
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.Security
import java.util.Locale
import kotlin.math.roundToInt

/** Epistemic hardware evidence status model (distinct from UI colors). */
enum class HardwareEvidenceStatus(val badgeText: String, val labelDe: String) {
  VERIFIED("BESTÄTIGT", "Verifiziert (lokal gemessen)"),
  FAIL("FEHLER", "Prüfung fehlgeschlagen"),
  UNKNOWN("UNBEKANNT", "Unbekannt / nicht lesbar"),
  NOT_SUPPORTED("NICHT UNTERSTÜTZT", "Hardware/API nicht unterstützt"),
  PERMISSION_DENIED("BERECHTIGUNG FEHLT", "Zugriff ohne Berechtigung verweigert"),
  NOT_PROVEN("UNBESTÄTIGT", "Nicht nachgewiesen"),
  ERROR("ABBRUCH/FEHLER", "Laufzeitfehler bei Abfrage"),
}

/** Strict provenance classification for numeric or categorical hardware readings. */
enum class ValueProvenance(val labelDe: String) {
  MEASURED("MESSWERT"),
  DERIVED("ABGELEITET"),
  ESTIMATED("GESCHÄTZT"),
  EXTERNAL("EXTERN"),
}

data class HardwareCapabilityItem(
  val id: String,
  val label: String,
  val category: String,
  val valueText: String,
  val status: HardwareEvidenceStatus,
  val provenance: ValueProvenance,
  val detailNote: String,
  val isSecurityRisk: Boolean = false,
)

data class HardwareQuantitativeSummary(
  val observedAtMillis: Long,
  val freshnessValidUntilMillis: Long,
  val measurementDurationMs: Long,
  val processCpuTimeMs: Long,
  val appHeapUsedBytes: Long,
  val availableCapabilitiesCount: Int,
  val totalCapabilitiesCount: Int,
  val keySensorPresentCount: Int,
  val keySensorTotalCount: Int,
  val keySensorCoverageFraction: Double,
  val reportedSensorTotal: Int?,
  val unknownOrNotProvenRatio: Double,
  val thermalStatusText: String,
  val errorCount: Int,
  val cancelledSamplesCount: Int,
  val scoringAssessment: DeviceAssessment,
)

/**
 * Single authoritative scoring correlation using the existing [DeviceScoringDispatcher].
 * Missing sensors are never marked as security risks or synthetic failures.
 */
object HardwareScoringCorrelator {
  const val MODEL_ID = "hardware_posture_v1"

  private val registry =
    StaticDeviceModelRegistry(
      mapOf(
        MODEL_ID to
          DeviceModel(
            modelId = MODEL_ID,
            version = "1.0.0",
            requiredSignals =
              setOf(
                "battery_state",
                "thermal_state",
                "security_patch",
                "keystore_state",
                "sensor_inventory",
              ),
          )
      )
    )

  private val dispatcher = DeviceScoringDispatcher(registry)

  fun assess(
    observedAtMillis: Long,
    capabilities: List<HardwareCapabilityItem>,
    sensorInventoryError: String?,
  ): DeviceAssessment {
    val expiresAt = observedAtMillis + ObservationContract.MAX_AGE_MILLIS
    val byId = capabilities.associateBy { it.id }

    fun toEvidence(
      signalId: String,
      item: HardwareCapabilityItem?,
      riskMapper: (HardwareCapabilityItem) -> RiskLevel,
    ): DeviceEvidence {
      if (item == null) {
        return DeviceEvidence(signalId, "hardware_inventory", Availability.ERROR, null, null, null)
      }
      return when (item.status) {
        HardwareEvidenceStatus.VERIFIED ->
          DeviceEvidence(
            id = signalId,
            source = "hardware_inventory",
            availability = Availability.OBSERVED,
            observedAtMillis = observedAtMillis,
            expiresAtMillis = expiresAt,
            riskLevel = riskMapper(item),
          )
        HardwareEvidenceStatus.FAIL ->
          DeviceEvidence(
            id = signalId,
            source = "hardware_inventory",
            availability = Availability.OBSERVED,
            observedAtMillis = observedAtMillis,
            expiresAtMillis = expiresAt,
            riskLevel = RiskLevel.HIGH,
          )
        HardwareEvidenceStatus.NOT_SUPPORTED ->
          DeviceEvidence(signalId, "hardware_inventory", Availability.UNSUPPORTED, observedAtMillis, expiresAt, null)
        HardwareEvidenceStatus.PERMISSION_DENIED ->
          DeviceEvidence(signalId, "hardware_inventory", Availability.DENIED, observedAtMillis, expiresAt, null)
        HardwareEvidenceStatus.UNKNOWN,
        HardwareEvidenceStatus.NOT_PROVEN,
        HardwareEvidenceStatus.ERROR ->
          DeviceEvidence(signalId, "hardware_inventory", Availability.ERROR, observedAtMillis, expiresAt, null)
      }
    }

    val batteryEvidence =
      toEvidence("battery_state", byId["battery_telemetry"]) { item ->
        if (item.valueText.contains("Überhitz", ignoreCase = true)) RiskLevel.HIGH else RiskLevel.NONE
      }

    val thermalEvidence =
      toEvidence("thermal_state", byId["thermal_status"]) { item ->
        when {
          item.valueText.contains("CRITICAL", ignoreCase = true) ||
            item.valueText.contains("EMERGENCY", ignoreCase = true) ||
            item.valueText.contains("SHUTDOWN", ignoreCase = true) -> RiskLevel.HIGH
          item.valueText.contains("SEVERE", ignoreCase = true) -> RiskLevel.MEDIUM
          item.valueText.contains("MODERATE", ignoreCase = true) -> RiskLevel.LOW
          else -> RiskLevel.NONE
        }
      }

    val patchEvidence =
      toEvidence("security_patch", byId["security_patch"]) { RiskLevel.NONE }

    val keystoreEvidence =
      toEvidence("keystore_state", byId["android_keystore"]) { item ->
        if (item.valueText.contains("Kein Hardware-Backing", ignoreCase = true)) RiskLevel.LOW
        else RiskLevel.NONE
      }

    val sensorEvidence =
      if (sensorInventoryError == null) {
        DeviceEvidence(
          id = "sensor_inventory",
          source = "hardware_inventory",
          availability = Availability.OBSERVED,
          observedAtMillis = observedAtMillis,
          expiresAtMillis = expiresAt,
          riskLevel = RiskLevel.NONE,
        )
      } else {
        DeviceEvidence(
          id = "sensor_inventory",
          source = "hardware_inventory",
          availability = Availability.ERROR,
          observedAtMillis = observedAtMillis,
          expiresAtMillis = expiresAt,
          riskLevel = null,
        )
      }

    return dispatcher.assess(
      MODEL_ID,
      listOf(batteryEvidence, thermalEvidence, patchEvidence, keystoreEvidence, sensorEvidence),
      observedAtMillis,
    )
  }
}

internal object AndroidHardwareCapabilityCollector {
  private val keySensors =
    listOf(
      Sensor.TYPE_ACCELEROMETER to "Beschleunigungssensor",
      Sensor.TYPE_GYROSCOPE to "Gyroskop",
      Sensor.TYPE_MAGNETIC_FIELD to "Magnetfeldsensor",
      Sensor.TYPE_PROXIMITY to "Näherungssensor",
      Sensor.TYPE_LIGHT to "Umgebungslichtsensor",
    )

  fun collect(
    context: Context,
    observedAtMillis: Long,
    sensorTypesPresent: Set<Int>?,
    reportedSensorTotal: Int?,
    sensorError: String?,
    measurementStartElapsedMs: Long = SystemClock.elapsedRealtime(),
    cpuStartMs: Long = safeCpuTimeMs(),
  ): Pair<List<HardwareCapabilityItem>, HardwareQuantitativeSummary> {
    val items = mutableListOf<HardwareCapabilityItem>()

    val batteryItem = readBatteryCapability(context)
    val thermalItem = readThermalCapability(context)
    val patchItem = readSecurityPatchCapability()
    val networkItem = readNetworkCapability(context)
    val biometricItem = readBiometricCapability(context)
    val keyStoreItem = readKeyStoreCapability(context)

    items += batteryItem
    items += thermalItem
    items += patchItem
    items += networkItem
    items += biometricItem
    items += keyStoreItem
    items += buildKeySensorItems(sensorTypesPresent, sensorError)

    val durationMs = (SystemClock.elapsedRealtime() - measurementStartElapsedMs).coerceAtLeast(0L)
    val cpuDeltaMs = (safeCpuTimeMs() - cpuStartMs).coerceAtLeast(0L)
    val runtime = Runtime.getRuntime()
    val heapUsedBytes = (runtime.totalMemory() - runtime.freeMemory()).coerceAtLeast(0L)

    val keySensorPresentCount =
      if (sensorTypesPresent == null) 0 else keySensors.count { (type, _) -> type in sensorTypesPresent }
    val totalCount = items.size.coerceAtLeast(1)
    val availableCount = items.count { it.status == HardwareEvidenceStatus.VERIFIED }
    val unknownOrNotProvenCount =
      items.count {
        it.status == HardwareEvidenceStatus.UNKNOWN || it.status == HardwareEvidenceStatus.NOT_PROVEN
      }
    val errorCount =
      items.count {
        it.status == HardwareEvidenceStatus.ERROR || it.status == HardwareEvidenceStatus.FAIL
      }

    val assessment =
      HardwareScoringCorrelator.assess(
        observedAtMillis = observedAtMillis,
        capabilities = items,
        sensorInventoryError = sensorError,
      )

    val summary =
      HardwareQuantitativeSummary(
        observedAtMillis = observedAtMillis,
        freshnessValidUntilMillis = observedAtMillis + ObservationContract.MAX_AGE_MILLIS,
        measurementDurationMs = durationMs,
        processCpuTimeMs = cpuDeltaMs,
        appHeapUsedBytes = heapUsedBytes,
        availableCapabilitiesCount = availableCount,
        totalCapabilitiesCount = items.size,
        keySensorPresentCount = keySensorPresentCount,
        keySensorTotalCount = keySensors.size,
        keySensorCoverageFraction = keySensorPresentCount.toDouble() / keySensors.size.toDouble(),
        reportedSensorTotal = reportedSensorTotal,
        unknownOrNotProvenRatio = unknownOrNotProvenCount.toDouble() / totalCount.toDouble(),
        thermalStatusText = thermalItem.valueText,
        errorCount = errorCount,
        cancelledSamplesCount = 0,
        scoringAssessment = assessment,
      )
    return items to summary
  }

  private fun safeCpuTimeMs(): Long =
    try {
      Process.getElapsedCpuTime()
    } catch (_: RuntimeException) {
      0L
    }

  internal fun readBatteryCapability(context: Context): HardwareCapabilityItem {
    return try {
      val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
      if (intent == null) {
        return HardwareCapabilityItem(
          id = "battery_telemetry",
          label = "Akku & Temperatur",
          category = "Energie",
          valueText = "Kein Akku-Intent verfügbar",
          status = HardwareEvidenceStatus.NOT_PROVEN,
          provenance = ValueProvenance.MEASURED,
          detailNote = "Android lieferte keinen ACTION_BATTERY_CHANGED-Broadcast; kein Ersatzwert erzeugt.",
        )
      }
      val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
      val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
      val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
      val statusCode = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
      val healthCode = intent.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)

      val pctText =
        if (level >= 0 && scale > 0) "${((level * 100f) / scale).roundToInt().coerceIn(0, 100)}%"
        else "Unbekannt"
      val tempText =
        if (tempTenths != Int.MIN_VALUE && tempTenths > -500 && tempTenths < 1500) {
          String.format(Locale.GERMANY, "%.1f °C", tempTenths / 10.0)
        } else {
          "Unbekannt"
        }
      val chargeText =
        when (statusCode) {
          BatteryManager.BATTERY_STATUS_CHARGING -> "Lädt"
          BatteryManager.BATTERY_STATUS_DISCHARGING -> "Entlädt"
          BatteryManager.BATTERY_STATUS_FULL -> "Voll"
          BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Lädt nicht"
          else -> "Unbekannt"
        }
      val healthTag =
        when (healthCode) {
          BatteryManager.BATTERY_HEALTH_OVERHEAT -> " (Überhitzung gemeldet)"
          BatteryManager.BATTERY_HEALTH_DEAD -> " (Zustand kritisch)"
          else -> ""
        }
      val status =
        if (level >= 0 && scale > 0) HardwareEvidenceStatus.VERIFIED
        else HardwareEvidenceStatus.UNKNOWN
      HardwareCapabilityItem(
        id = "battery_telemetry",
        label = "Akku, Temperatur & Ladezustand",
        category = "Energie",
        valueText = "$pctText · $tempText · $chargeText$healthTag",
        status = status,
        provenance = ValueProvenance.MEASURED,
        detailNote = "Direkt über Android BatteryManager/Broadcast gemessen.",
      )
    } catch (_: SecurityException) {
      HardwareCapabilityItem(
        id = "battery_telemetry",
        label = "Akku & Temperatur",
        category = "Energie",
        valueText = "Berechtigung verweigert",
        status = HardwareEvidenceStatus.PERMISSION_DENIED,
        provenance = ValueProvenance.MEASURED,
        detailNote = "Akkuabfrage durch Android verweigert.",
      )
    } catch (_: RuntimeException) {
      HardwareCapabilityItem(
        id = "battery_telemetry",
        label = "Akku & Temperatur",
        category = "Energie",
        valueText = "Abfrage fehlgeschlagen",
        status = HardwareEvidenceStatus.ERROR,
        provenance = ValueProvenance.MEASURED,
        detailNote = "Laufzeitfehler beim Lesen der Akkuwerte.",
      )
    }
  }

  internal fun readThermalCapability(context: Context): HardwareCapabilityItem {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
      return HardwareCapabilityItem(
        id = "thermal_status",
        label = "Thermal-Status",
        category = "Thermik",
        valueText = "API < 29 nicht unterstützt",
        status = HardwareEvidenceStatus.NOT_SUPPORTED,
        provenance = ValueProvenance.MEASURED,
        detailNote = "PowerManager.getCurrentThermalStatus erfordert Android 10 (API 29).",
      )
    }
    return try {
      val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        ?: return HardwareCapabilityItem(
          id = "thermal_status",
          label = "Thermal-Status",
          category = "Thermik",
          valueText = "PowerManager nicht verfügbar",
          status = HardwareEvidenceStatus.UNKNOWN,
          provenance = ValueProvenance.MEASURED,
          detailNote = "Systemdienst POWER_SERVICE nicht vorhanden.",
        )
      val code = powerManager.currentThermalStatus
      val label =
        when (code) {
          PowerManager.THERMAL_STATUS_NONE -> "NONE (Normal)"
          PowerManager.THERMAL_STATUS_LIGHT -> "LIGHT (Leicht erhöht)"
          PowerManager.THERMAL_STATUS_MODERATE -> "MODERATE (Mäßig)"
          PowerManager.THERMAL_STATUS_SEVERE -> "SEVERE (Hoch)"
          PowerManager.THERMAL_STATUS_CRITICAL -> "CRITICAL (Kritisch)"
          PowerManager.THERMAL_STATUS_EMERGENCY -> "EMERGENCY (Notfall)"
          PowerManager.THERMAL_STATUS_SHUTDOWN -> "SHUTDOWN (Abschaltung droht)"
          else -> "Unbekannt ($code)"
        }
      val status =
        if (code in PowerManager.THERMAL_STATUS_NONE..PowerManager.THERMAL_STATUS_SHUTDOWN) {
          HardwareEvidenceStatus.VERIFIED
        } else {
          HardwareEvidenceStatus.UNKNOWN
        }
      HardwareCapabilityItem(
        id = "thermal_status",
        label = "Thermal-Status",
        category = "Thermik",
        valueText = label,
        status = status,
        provenance = ValueProvenance.MEASURED,
        detailNote = "PowerManager.getCurrentThermalStatus() auf API ${Build.VERSION.SDK_INT}.",
      )
    } catch (_: SecurityException) {
      HardwareCapabilityItem(
        id = "thermal_status",
        label = "Thermal-Status",
        category = "Thermik",
        valueText = "Zugriff verweigert",
        status = HardwareEvidenceStatus.PERMISSION_DENIED,
        provenance = ValueProvenance.MEASURED,
        detailNote = "Thermik-Status nicht abrufbar.",
      )
    } catch (_: RuntimeException) {
      HardwareCapabilityItem(
        id = "thermal_status",
        label = "Thermal-Status",
        category = "Thermik",
        valueText = "Abfrage fehlgeschlagen",
        status = HardwareEvidenceStatus.ERROR,
        provenance = ValueProvenance.MEASURED,
        detailNote = "PowerManager meldete einen Laufzeitfehler.",
      )
    }
  }

  internal fun readSecurityPatchCapability(): HardwareCapabilityItem {
    val patch = Build.VERSION.SECURITY_PATCH.trim()
    return if (patch.isNotEmpty()) {
      HardwareCapabilityItem(
        id = "security_patch",
        label = "Android-Sicherheitspatch",
        category = "System",
        valueText = patch,
        status = HardwareEvidenceStatus.VERIFIED,
        provenance = ValueProvenance.MEASURED,
        detailNote = "Lokales Build-Datum; externe CVE-, Play-System- oder OEM-OTA-Aktualität unbestätigt.",
      )
    } else {
      HardwareCapabilityItem(
        id = "security_patch",
        label = "Android-Sicherheitspatch",
        category = "System",
        valueText = "Nicht angegeben",
        status = HardwareEvidenceStatus.UNKNOWN,
        provenance = ValueProvenance.MEASURED,
        detailNote = "Build.VERSION.SECURITY_PATCH ist leer.",
      )
    }
  }

  internal fun readNetworkCapability(context: Context): HardwareCapabilityItem {
    val pm = context.packageManager
    val hwTransports =
      buildList {
        if (safeHasFeature(pm, PackageManager.FEATURE_WIFI)) add("WLAN-Hardware")
        if (safeHasFeature(pm, PackageManager.FEATURE_TELEPHONY)) add("Mobilfunk-Hardware")
        if (safeHasFeature(pm, PackageManager.FEATURE_ETHERNET)) add("Ethernet-Hardware")
      }
    val hwSummary = if (hwTransports.isEmpty()) "keine gemeldet" else hwTransports.joinToString(", ")

    return try {
      val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return HardwareCapabilityItem(
          id = "network_capabilities",
          label = "Netzwerkfähigkeiten",
          category = "Konnektivität",
          valueText = "ConnectivityManager fehlt · $hwSummary",
          status = HardwareEvidenceStatus.UNKNOWN,
          provenance = ValueProvenance.MEASURED,
          detailNote = "Kein aktiver Netzwerkdienst; PackageManager-Merkmale separat geprüft.",
        )
      val activeNetwork = cm.activeNetwork
      val caps = if (activeNetwork != null) cm.getNetworkCapabilities(activeNetwork) else null
      if (caps == null) {
        HardwareCapabilityItem(
          id = "network_capabilities",
          label = "Netzwerkfähigkeiten",
          category = "Konnektivität",
          valueText = "Kein aktives Netz · Adapter: $hwSummary",
          status = HardwareEvidenceStatus.VERIFIED,
          provenance = ValueProvenance.MEASURED,
          detailNote = "Kein aktiver Netzwerkpfad gemeldet; kein Scan nach WLAN-SSIDs.",
        )
      } else {
        val transports =
          buildList {
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add("WLAN")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add("Mobilfunk")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) add("Ethernet")
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) add("VPN")
          }.ifEmpty { listOf("Sonstiger Transport") }
        val validated =
          if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) "validiert" else "nicht validiert"
        val metered =
          if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)) "ungetaktet" else "getaktet"
        HardwareCapabilityItem(
          id = "network_capabilities",
          label = "Netzwerkfähigkeiten",
          category = "Konnektivität",
          valueText = "${transports.joinToString(" + ")} ($validated, $metered) · Adapter: $hwSummary",
          status = HardwareEvidenceStatus.VERIFIED,
          provenance = ValueProvenance.MEASURED,
          detailNote = "Nur Transportklassen über ConnectivityManager geprüft; keine IP/SSID-Abfrage.",
        )
      }
    } catch (_: SecurityException) {
      HardwareCapabilityItem(
        id = "network_capabilities",
        label = "Netzwerkfähigkeiten",
        category = "Konnektivität",
        valueText = "Status ohne ACCESS_NETWORK_STATE verweigert · Adapter: $hwSummary",
        status = HardwareEvidenceStatus.PERMISSION_DENIED,
        provenance = ValueProvenance.MEASURED,
        detailNote = "Fail-closed: ACCESS_NETWORK_STATE ist absichtlich nicht deklariert; nur Hardwareflags gelesen.",
      )
    } catch (_: RuntimeException) {
      HardwareCapabilityItem(
        id = "network_capabilities",
        label = "Netzwerkfähigkeiten",
        category = "Konnektivität",
        valueText = "Abfrage fehlgeschlagen · Adapter: $hwSummary",
        status = HardwareEvidenceStatus.ERROR,
        provenance = ValueProvenance.MEASURED,
        detailNote = "ConnectivityManager meldete einen Laufzeitfehler.",
      )
    }
  }

  internal fun readBiometricCapability(context: Context): HardwareCapabilityItem {
    val pm = context.packageManager
    val featureFlags =
      buildList {
        if (safeHasFeature(pm, PackageManager.FEATURE_FINGERPRINT)) add("Fingerabdruck")
        if (safeHasFeature(pm, PackageManager.FEATURE_FACE)) add("Gesicht")
        if (safeHasFeature(pm, PackageManager.FEATURE_IRIS)) add("Iris")
      }
    val flagSummary = if (featureFlags.isEmpty()) "keine Feature-Flags" else featureFlags.joinToString(", ")

    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
      val status =
        if (featureFlags.isNotEmpty()) HardwareEvidenceStatus.NOT_PROVEN
        else HardwareEvidenceStatus.NOT_SUPPORTED
      return HardwareCapabilityItem(
        id = "biometrics_capability",
        label = "Biometrie-Hardware",
        category = "Sicherheit",
        valueText = "$flagSummary (API < 29)",
        status = status,
        provenance = ValueProvenance.MEASURED,
        detailNote = "BiometricManager ab API 29 verfügbar; keine Biometrieabfrage ausgelöst.",
      )
    }

    return try {
      val manager = context.getSystemService(BiometricManager::class.java)
        ?: return HardwareCapabilityItem(
          id = "biometrics_capability",
          label = "Biometrie-Hardware",
          category = "Sicherheit",
          valueText = "Dienst fehlt · Flags: $flagSummary",
          status = HardwareEvidenceStatus.NOT_SUPPORTED,
          provenance = ValueProvenance.MEASURED,
          detailNote = "Kein BiometricManager-Dienst; kein BiometricPrompt gestartet.",
        )
      @Suppress("DEPRECATION")
      val code =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          manager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
              BiometricManager.Authenticators.BIOMETRIC_WEAK
          )
        } else {
          manager.canAuthenticate()
        }
      when (code) {
        BiometricManager.BIOMETRIC_SUCCESS ->
          HardwareCapabilityItem(
            id = "biometrics_capability",
            label = "Biometrie-Hardware",
            category = "Sicherheit",
            valueText = "Hardware bereit & eingerichtet ($flagSummary)",
            status = HardwareEvidenceStatus.VERIFIED,
            provenance = ValueProvenance.MEASURED,
            detailNote = "BiometricManager.canAuthenticate() meldet BIOMETRIC_SUCCESS ohne Nutzereingabe.",
          )
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
          HardwareCapabilityItem(
            id = "biometrics_capability",
            label = "Biometrie-Hardware",
            category = "Sicherheit",
            valueText = "Hardware vorhanden, nicht eingerichtet ($flagSummary)",
            status = HardwareEvidenceStatus.VERIFIED,
            provenance = ValueProvenance.MEASURED,
            detailNote = "Sensor gemeldet, aber keine biometrischen Daten im System hinterlegt.",
          )
        BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ->
          HardwareCapabilityItem(
            id = "biometrics_capability",
            label = "Biometrie-Hardware",
            category = "Sicherheit",
            valueText = "Keine Biometrie-Hardware gemeldet",
            status = HardwareEvidenceStatus.NOT_SUPPORTED,
            provenance = ValueProvenance.MEASURED,
            detailNote = "Fehlende Biometrie-Hardware ist kein Sicherheitsrisiko.",
          )
        BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
          HardwareCapabilityItem(
            id = "biometrics_capability",
            label = "Biometrie-Hardware",
            category = "Sicherheit",
            valueText = "Hardware derzeit nicht verfügbar ($flagSummary)",
            status = HardwareEvidenceStatus.UNKNOWN,
            provenance = ValueProvenance.MEASURED,
            detailNote = "BiometricManager meldet BIOMETRIC_ERROR_HW_UNAVAILABLE.",
          )
        BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED ->
          HardwareCapabilityItem(
            id = "biometrics_capability",
            label = "Biometrie-Hardware",
            category = "Sicherheit",
            valueText = "Sicherheitsupdate für Biometrie erforderlich",
            status = HardwareEvidenceStatus.FAIL,
            provenance = ValueProvenance.MEASURED,
            detailNote = "Android meldet BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED.",
            isSecurityRisk = true,
          )
        else ->
          HardwareCapabilityItem(
            id = "biometrics_capability",
            label = "Biometrie-Hardware",
            category = "Sicherheit",
            valueText = "Statuscode $code ($flagSummary)",
            status = HardwareEvidenceStatus.UNKNOWN,
            provenance = ValueProvenance.MEASURED,
            detailNote = "Nicht eindeutiger BiometricManager-Rückgabewert.",
          )
      }
    } catch (_: SecurityException) {
      HardwareCapabilityItem(
        id = "biometrics_capability",
        label = "Biometrie-Hardware",
        category = "Sicherheit",
        valueText = "Berechtigung verweigert ($flagSummary)",
        status = HardwareEvidenceStatus.PERMISSION_DENIED,
        provenance = ValueProvenance.MEASURED,
        detailNote = "BiometricManager warf SecurityException (z. B. ohne USE_BIOMETRIC auf älteren Builds).",
      )
    } catch (_: RuntimeException) {
      HardwareCapabilityItem(
        id = "biometrics_capability",
        label = "Biometrie-Hardware",
        category = "Sicherheit",
        valueText = "Abfrage fehlgeschlagen",
        status = HardwareEvidenceStatus.ERROR,
        provenance = ValueProvenance.MEASURED,
        detailNote = "Laufzeitfehler bei BiometricManager-Abfrage.",
      )
    }
  }

  internal fun readKeyStoreCapability(context: Context): HardwareCapabilityItem {
    val pm = context.packageManager
    val hasStrongBox =
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
        safeHasFeature(pm, PackageManager.FEATURE_STRONGBOX_KEYSTORE)
    val hasHardwareKeystore =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        safeHasFeature(pm, PackageManager.FEATURE_HARDWARE_KEYSTORE)
      } else {
        null
      }

    if (Security.getProvider("AndroidKeyStore") == null) {
      val pmFlagNote =
        when (hasHardwareKeystore) {
          true -> "Hardware-Flag aktiv"
          false -> "Kein Hardware-Flag"
          null -> "Hardware-Flag erst ab API 31"
        }
      return HardwareCapabilityItem(
        id = "android_keystore",
        label = "AndroidKeyStore & StrongBox",
        category = "Sicherheit",
        valueText = "Provider nicht verfügbar ($pmFlagNote)",
        status = HardwareEvidenceStatus.NOT_SUPPORTED,
        provenance = ValueProvenance.MEASURED,
        detailNote = "AndroidKeyStore-Sicherheitsprovider fehlt in dieser Laufzeitumgebung.",
      )
    }

    return try {
      val keyStore = KeyStore.getInstance("AndroidKeyStore")
      keyStore.load(null)
      val hardwarePart =
        when (hasHardwareKeystore) {
          true -> "Hardware-KeyStore gemeldet"
          false -> "Kein Hardware-Backing gemeldet"
          null -> "Hardware-Flag erst ab API 31"
        }
      val strongBoxPart = if (hasStrongBox) "StrongBox aktiv" else "kein StrongBox"
      val status =
        if (hasHardwareKeystore == false && !hasStrongBox) {
          HardwareEvidenceStatus.VERIFIED
        } else if (hasHardwareKeystore == true || hasStrongBox) {
          HardwareEvidenceStatus.VERIFIED
        } else {
          HardwareEvidenceStatus.NOT_PROVEN
        }
      HardwareCapabilityItem(
        id = "android_keystore",
        label = "AndroidKeyStore & StrongBox",
        category = "Sicherheit",
        valueText = "KeyStore bereit · $hardwarePart · $strongBoxPart",
        status = status,
        provenance = ValueProvenance.MEASURED,
        detailNote = "Nur Provider-Initialisierung geprüft; keine Schlüssel erzeugt oder geändert.",
      )
    } catch (_: GeneralSecurityException) {
      HardwareCapabilityItem(
        id = "android_keystore",
        label = "AndroidKeyStore & StrongBox",
        category = "Sicherheit",
        valueText = "AndroidKeyStore-Ladevorgang fehlgeschlagen",
        status = HardwareEvidenceStatus.ERROR,
        provenance = ValueProvenance.MEASURED,
        detailNote = "KeyStore.getInstance(\"AndroidKeyStore\") schlug fehl.",
      )
    } catch (_: RuntimeException) {
      HardwareCapabilityItem(
        id = "android_keystore",
        label = "AndroidKeyStore & StrongBox",
        category = "Sicherheit",
        valueText = "Laufzeitfehler bei KeyStore-Prüfung",
        status = HardwareEvidenceStatus.ERROR,
        provenance = ValueProvenance.MEASURED,
        detailNote = "AndroidKeyStore konnte nicht gelesen werden.",
      )
    }
  }

  private fun buildKeySensorItems(
    sensorTypesPresent: Set<Int>?,
    sensorError: String?,
  ): List<HardwareCapabilityItem> {
    if (sensorTypesPresent == null) {
      return keySensors.map { (type, label) ->
        HardwareCapabilityItem(
          id = "key_sensor_$type",
          label = label,
          category = "Kernsensorik",
          valueText = sensorError ?: "Sensorliste nicht lesbar",
          status = HardwareEvidenceStatus.ERROR,
          provenance = ValueProvenance.MEASURED,
          detailNote = "SensorManager lieferte keine Sensorliste.",
          isSecurityRisk = false,
        )
      }
    }
    return keySensors.map { (type, label) ->
      val present = type in sensorTypesPresent
      HardwareCapabilityItem(
        id = "key_sensor_$type",
        label = label,
        category = "Kernsensorik",
        valueText = if (present) "Gemeldet (Test nur auf Tippen)" else "Nicht verbaut / nicht gemeldet",
        status = if (present) HardwareEvidenceStatus.VERIFIED else HardwareEvidenceStatus.NOT_SUPPORTED,
        provenance = ValueProvenance.MEASURED,
        detailNote =
          if (present) "Über SensorManager.getSensorList(TYPE_ALL) gelistet; Funktion erst nach Opt-in-Messung."
          else "Fehlender Sensor ist kein Sicherheitsrisiko.",
        isSecurityRisk = false,
      )
    }
  }

  private fun safeHasFeature(pm: PackageManager?, feature: String): Boolean =
    try {
      pm?.hasSystemFeature(feature) == true
    } catch (_: RuntimeException) {
      false
    }
}
