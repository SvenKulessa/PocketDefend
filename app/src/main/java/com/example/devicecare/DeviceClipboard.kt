package com.example.devicecare

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import com.example.security.firewall.RethinkProfile
import com.example.security.firewall.RethinkSettingRecommendation
import java.util.Locale

data class ClipboardCopyRequest(
  val label: String,
  val text: String,
  val isSensitive: Boolean = false,
)

data class ClipboardCopyOutcome(
  val copied: Boolean,
  val markedSensitive: Boolean,
  val usesNativeSystemConfirmation: Boolean,
  val accessibleConfirmationMessage: String? = null,
  val reasonCode: String? = null,
)

/**
 * Shared local-only interface around Android's [ClipboardManager] and [ClipData].
 *
 * Strictly write-only on explicit user action:
 * - No clipboard listeners or background polling.
 * - No clipboard reads outside designated input fields' standard context menus.
 * - Sensitive items set `EXTRA_IS_SENSITIVE` (Android 13+ hides system preview), which is never
 *   treated or presented as access control against other apps reading the clipboard.
 */
object DeviceClipboardHelper {

  const val EXTRA_IS_SENSITIVE_COMPAT = "android.content.extra.IS_SENSITIVE"

  fun copy(
    context: Context,
    request: ClipboardCopyRequest,
    sdkInt: Int = Build.VERSION.SDK_INT,
  ): ClipboardCopyOutcome {
    val cleanLabel = request.label.trim().take(80)
    val cleanText = request.text
    if (cleanLabel.isBlank() || cleanText.isBlank()) {
      return ClipboardCopyOutcome(
        copied = false,
        markedSensitive = false,
        usesNativeSystemConfirmation = false,
        accessibleConfirmationMessage = null,
        reasonCode = "EMPTY_CONTENT",
      )
    }

    val manager =
      try {
        context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
      } catch (_: RuntimeException) {
        null
      }
        ?: return ClipboardCopyOutcome(
          copied = false,
          markedSensitive = false,
          usesNativeSystemConfirmation = false,
          accessibleConfirmationMessage = null,
          reasonCode = "CLIPBOARD_UNAVAILABLE",
        )

    val clip = ClipData.newPlainText(cleanLabel, cleanText)
    if (request.isSensitive) {
      val key =
        if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
          ClipDescription.EXTRA_IS_SENSITIVE
        } else {
          EXTRA_IS_SENSITIVE_COMPAT
        }
      clip.description.extras = PersistableBundle().apply { putBoolean(key, true) }
    }

    return try {
      manager.setPrimaryClip(clip)
      val usesNative = sdkInt >= Build.VERSION_CODES.TIRAMISU
      val legacyMsg =
        if (!usesNative) {
          if (request.isSensitive) {
            "$cleanLabel in Zwischenablage kopiert (als sensibel markiert; kein Zugriffsschutz)."
          } else {
            "$cleanLabel in Zwischenablage kopiert."
          }
        } else {
          null
        }
      ClipboardCopyOutcome(
        copied = true,
        markedSensitive = request.isSensitive,
        usesNativeSystemConfirmation = usesNative,
        accessibleConfirmationMessage = legacyMsg,
      )
    } catch (_: RuntimeException) {
      ClipboardCopyOutcome(
        copied = false,
        markedSensitive = false,
        usesNativeSystemConfirmation = false,
        accessibleConfirmationMessage = null,
        reasonCode = "CLIPBOARD_WRITE_ERROR",
      )
    }
  }
}

object DiagnosticClipboardFormatter {

  fun formatHardwareSnapshot(
    snapshot: HardwareSnapshot,
    cancelledSamplesCount: Int,
  ): String = buildString {
    appendLine("Lokale Hardware-Diagnose (nur lokale Momentaufnahme)")
    snapshot.metrics.forEach { metric -> appendLine("• ${metric.label}: ${metric.value}") }
    snapshot.quantitativeSummary?.let { quant ->
      val heapMiB =
        String.format(Locale.GERMANY, "%.1f MiB", quant.appHeapUsedBytes / (1024.0 * 1024.0))
      val sensorPct = (quant.keySensorCoverageFraction * 100.0).toInt()
      val unknownPct = (quant.unknownOrNotProvenRatio * 100.0).toInt()
      appendLine("Quantitative Auswertung:")
      appendLine(
        "• Dauer: ${quant.measurementDurationMs} ms · CPU: ${quant.processCpuTimeMs} ms · App-Heap: $heapMiB"
      )
      appendLine(
        "• Fähigkeiten: ${quant.availableCapabilitiesCount}/${quant.totalCapabilitiesCount} · Kernsensoren: ${quant.keySensorPresentCount}/${quant.keySensorTotalCount} ($sensorPct%) · Offen: $unknownPct%"
      )
      appendLine(
        "• Thermik: ${quant.thermalStatusText} · Fehler/Abbrüche: ${quant.errorCount}/${quant.cancelledSamplesCount + cancelledSamplesCount}"
      )
    }
    if (snapshot.capabilities.isNotEmpty()) {
      appendLine("Gerätefähigkeiten (${snapshot.capabilities.size}):")
      snapshot.capabilities.take(10).forEach { cap ->
        appendLine("• ${cap.label}: [${cap.status.badgeText}] ${cap.valueText}")
      }
    }
    appendLine("Sensoren gemeldet: ${snapshot.sensorTotal ?: "unbekannt"}")
  }.trimEnd()

  fun formatInspectionResult(result: InspectionResult, isStale: Boolean): String = buildString {
    appendLine("Lokaler Gerätestatus (Momentaufnahme)")
    if (isStale) {
      appendLine("Status: VERALTET (> 60 s)")
    }
    appendLine(result.budgetSummary)
    result.profileMetrics.forEach { (key, value) -> appendLine("• $key: $value") }
    if (result.batteryObservations.isNotEmpty()) {
      appendLine("Akku-Messwerte:")
      result.batteryObservations.forEach { row ->
        appendLine("• ${row.label}: ${row.valueText}")
      }
    }
    if (result.permissionObservations.isNotEmpty()) {
      appendLine("Berechtigungs-Stichprobe:")
      result.permissionObservations.forEach { row ->
        appendLine("• ${row.label}: ${row.valueText}")
      }
    }
    appendLine("Messaufwand: ${result.elapsedMs} ms · Prozess-CPU: ${result.cpuMs} ms")
  }.trimEnd()

  internal fun formatOwnAppIdentity(identity: OwnAppInstallIdentity): String = buildString {
    appendLine("Installierte App-Identität & Signatur (lokal)")
    appendLine("• Paket: ${identity.packageName}")
    appendLine(
      "• Version: ${identity.versionName ?: "Nicht verfügbar"} (${identity.versionCode ?: "—"})"
    )
    appendLine("• Status: ${identity.evidenceStatus}")
    if (identity.signerFingerprintsSha256.isNotEmpty()) {
      identity.signerFingerprintsSha256.forEachIndexed { idx, fp ->
        appendLine("• Signer #${idx + 1} SHA-256: $fp")
      }
    } else {
      appendLine("• Signatur-Fingerabdruck: Nicht verfügbar")
    }
  }.trimEnd()

  fun formatSystemSecurityEvidence(evidenceLines: List<String>): String = buildString {
    appendLine("System- & Google-Sicherheitscheck (lokale Prüfergebnisse)")
    evidenceLines.forEach { line -> appendLine("• $line") }
  }.trimEnd()

  fun formatRethinkProfileRecommendations(
    profile: RethinkProfile,
    recommendations: List<RethinkSettingRecommendation>,
    scanSummaryLine: String? = null,
  ): String = buildString {
    appendLine("Rethink-Schutzprofil: ${profile.title}")
    appendLine(profile.subtitle)
    if (!scanSummaryLine.isNullOrBlank()) {
      appendLine("App-Abgleich: $scanSummaryLine")
    }
    recommendations.forEach { rec ->
      appendLine(
        "• [${rec.category.label} · ${rec.priorityLabel}] ${rec.title}: ${rec.recommendedValue} (${rec.settingPath})"
      )
    }
  }.trimEnd()

  fun formatRethinkRecommendation(rec: RethinkSettingRecommendation): String = buildString {
    appendLine("${rec.category.label} · PRIORITÄT ${rec.priorityLabel}: ${rec.title}")
    appendLine("Pfad: ${rec.settingPath}")
    appendLine("Empfehlung: ${rec.recommendedValue}")
    appendLine(rec.plainExplanation)
  }.trimEnd()

  fun formatPrivacySummary(report: PrivacySummaryReport): String = buildString {
    appendLine("Datenschutz-Cockpit (${report.postureTier.badge} · ${report.postureTier.title})")
    appendLine("Prüfabdeckung: ${report.checksCompletedCount}/${report.checksTotalCount} Module")
    if (report.hasPermissionScan) {
      appendLine(
        "Apps: ${report.visibleAppsCount} sichtbar · ${report.appsWithCriticalSensorsCount} kritische Sensoren · ${report.multiCriticalApps.size} mehrfach kritisch"
      )
    }
    if (report.hasSecurityCheck) {
      appendLine(
        "System: ${report.androidReleaseLabel ?: "—"} · Patch ${report.securityPatch ?: "nicht verfügbar"} (${report.securitySnapshotStatusLabel})"
      )
    }
    if (report.adviceItems.isNotEmpty()) {
      appendLine("Empfehlungen:")
      report.adviceItems.forEach { item ->
        appendLine("• [${item.priority.label}] ${item.title}")
      }
    }
  }.trimEnd()
}
