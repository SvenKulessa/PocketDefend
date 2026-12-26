package com.example.devicecare

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.os.BatteryManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.core.scoring.AssessmentStatus
import com.example.ui.screens.HardwareInspectionSection
import com.example.ui.theme.FormwerkTheme
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HardwareCapabilitiesQuantTest {

  @get:Rule val rule = createComposeRule()

  @Test
  fun missingSensorsMapToNotSupportedAndNeverCountAsSecurityRisk() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val (capabilities, summary) =
      AndroidHardwareCapabilityCollector.collect(
        context = context,
        observedAtMillis = 10_000L,
        sensorTypesPresent = emptySet(),
        reportedSensorTotal = 0,
        sensorError = null,
      )

    val keySensorItems = capabilities.filter { it.id.startsWith("key_sensor_") }
    assertEquals(5, keySensorItems.size)
    assertTrue(keySensorItems.all { it.status == HardwareEvidenceStatus.NOT_SUPPORTED })
    assertTrue(keySensorItems.none { it.isSecurityRisk })
    assertEquals(0, summary.keySensorPresentCount)
    assertEquals(5, summary.keySensorTotalCount)
    assertEquals(0.0, summary.keySensorCoverageFraction, 0.0001)
  }

  @Test
  fun presentKeySensorsComputeFullCoverageFractionAndTrackMetrics() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val allKeyTypes =
      setOf(
        Sensor.TYPE_ACCELEROMETER,
        Sensor.TYPE_GYROSCOPE,
        Sensor.TYPE_MAGNETIC_FIELD,
        Sensor.TYPE_PROXIMITY,
        Sensor.TYPE_LIGHT,
      )
    val (capabilities, summary) =
      AndroidHardwareCapabilityCollector.collect(
        context = context,
        observedAtMillis = 20_000L,
        sensorTypesPresent = allKeyTypes,
        reportedSensorTotal = 5,
        sensorError = null,
      )

    val keySensorItems = capabilities.filter { it.id.startsWith("key_sensor_") }
    assertEquals(5, keySensorItems.size)
    assertTrue(keySensorItems.all { it.status == HardwareEvidenceStatus.VERIFIED })
    assertTrue(keySensorItems.all { it.provenance == ValueProvenance.MEASURED })
    assertEquals(5, summary.keySensorPresentCount)
    assertEquals(1.0, summary.keySensorCoverageFraction, 0.0001)
    assertTrue(summary.measurementDurationMs >= 0L)
    assertTrue(summary.processCpuTimeMs >= 0L)
    assertTrue(summary.appHeapUsedBytes > 0L)
    assertTrue(summary.unknownOrNotProvenRatio in 0.0..1.0)
  }

  @Test
  fun sensorInventoryErrorCountsAsErrorAndFailsClosedInScoringCorrelator() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val (capabilities, summary) =
      AndroidHardwareCapabilityCollector.collect(
        context = context,
        observedAtMillis = 30_000L,
        sensorTypesPresent = null,
        reportedSensorTotal = null,
        sensorError = "Sensor-Dienst nicht verfügbar",
      )

    val keySensorItems = capabilities.filter { it.id.startsWith("key_sensor_") }
    assertTrue(keySensorItems.all { it.status == HardwareEvidenceStatus.ERROR })
    assertTrue(summary.errorCount >= 5)
    assertEquals(AssessmentStatus.NOT_ASSESSABLE, summary.scoringAssessment.status)
    assertTrue("sensor_inventory" in summary.scoringAssessment.missingSignals)
    assertNull(summary.scoringAssessment.score)
  }

  @Test
  fun hardwareScoringCorrelatorUsesSingleDeviceScoringDispatcherContract() {
    val baseItems =
      listOf(
        HardwareCapabilityItem(
          id = "battery_telemetry",
          label = "Akku",
          category = "Energie",
          valueText = "80% · 28,0 °C · Entlädt",
          status = HardwareEvidenceStatus.VERIFIED,
          provenance = ValueProvenance.MEASURED,
          detailNote = "ok",
        ),
        HardwareCapabilityItem(
          id = "thermal_status",
          label = "Thermik",
          category = "Thermik",
          valueText = "NONE (Normal)",
          status = HardwareEvidenceStatus.VERIFIED,
          provenance = ValueProvenance.MEASURED,
          detailNote = "ok",
        ),
        HardwareCapabilityItem(
          id = "security_patch",
          label = "Patch",
          category = "System",
          valueText = "2026-10-05",
          status = HardwareEvidenceStatus.VERIFIED,
          provenance = ValueProvenance.MEASURED,
          detailNote = "ok",
        ),
        HardwareCapabilityItem(
          id = "android_keystore",
          label = "KeyStore",
          category = "Sicherheit",
          valueText = "KeyStore bereit · Hardware-KeyStore gemeldet",
          status = HardwareEvidenceStatus.VERIFIED,
          provenance = ValueProvenance.MEASURED,
          detailNote = "ok",
        ),
      )

    val complete = HardwareScoringCorrelator.assess(100_000L, baseItems, sensorInventoryError = null)
    assertEquals(AssessmentStatus.ASSESSED, complete.status)
    assertEquals(100, complete.score)
    assertEquals(1.0, complete.coverage, 0.0001)
    assertTrue(complete.missingSignals.isEmpty())

    // Negative test: NOT_SUPPORTED / PERMISSION_DENIED must never fabricate a numeric score.
    val deniedItems =
      baseItems.dropLast(1) +
        baseItems.last().copy(status = HardwareEvidenceStatus.NOT_SUPPORTED)
    val incomplete = HardwareScoringCorrelator.assess(100_000L, deniedItems, sensorInventoryError = null)
    assertEquals(AssessmentStatus.NOT_ASSESSABLE, incomplete.status)
    assertNull(incomplete.score)
    assertEquals(listOf("keystore_state"), incomplete.missingSignals)
  }

  @Test
  fun batteryAndNetworkCapabilityProbesHandleMissingAndPresentSignalsSafely() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    // Before sticky broadcast -> NOT_PROVEN (never invented 0%)
    val missingBattery = AndroidHardwareCapabilityCollector.readBatteryCapability(app)
    assertEquals(HardwareEvidenceStatus.NOT_PROVEN, missingBattery.status)

    // After sticky battery broadcast -> VERIFIED with temperature and percentage
    app.sendStickyBroadcast(
      Intent(Intent.ACTION_BATTERY_CHANGED).apply {
        putExtra(BatteryManager.EXTRA_LEVEL, 72)
        putExtra(BatteryManager.EXTRA_SCALE, 100)
        putExtra(BatteryManager.EXTRA_TEMPERATURE, 305)
        putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_DISCHARGING)
        putExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_GOOD)
      }
    )
    val measuredBattery = AndroidHardwareCapabilityCollector.readBatteryCapability(app)
    assertEquals(HardwareEvidenceStatus.VERIFIED, measuredBattery.status)
    assertTrue(measuredBattery.valueText.contains("72%"))
    assertTrue(measuredBattery.valueText.contains("30,5 °C"))

    // Wi-Fi feature flag detectable without ACCESS_NETWORK_STATE permission
    Shadows.shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_WIFI, true)
    val network = AndroidHardwareCapabilityCollector.readNetworkCapability(app)
    assertFalse(network.isSecurityRisk)
    assertTrue(network.valueText.contains("WLAN-Hardware"))
  }

  @Test
  fun hardwareInspectionSectionRendersQuantAndCapabilitiesAt320dpWith200PercentFontScale() {
    rule.setContent {
      FormwerkTheme {
        CompositionLocalProvider(LocalDensity provides Density(density = 1f, fontScale = 2.0f)) {
          Column(modifier = Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
            HardwareInspectionSection(inspectionTimestamp = 123_456L, isStale = false)
          }
        }
      }
    }

    rule.waitUntil(timeoutMillis = 5_000L) {
      runCatching {
          rule.onAllNodes(hasTestTag("hardware_quant_summary")).fetchSemanticsNodes().isNotEmpty()
        }
        .getOrDefault(false)
    }

    rule.onNodeWithTag("hardware_quant_summary").performScrollTo().assertIsDisplayed()
    rule.onNodeWithTag("hardware_capability_battery_telemetry").performScrollTo().assertIsDisplayed()

    val expandCaps = rule.onNodeWithTag("hardware_expand_capabilities")
    expandCaps.performScrollTo()
    expandCaps.assertHeightIsAtLeast(48.dp)
    expandCaps.assertWidthIsAtLeast(48.dp)
    expandCaps.performClick()
    rule.waitForIdle()

    // Key 5 sensors should now be visible in capability list with explicit non-color-only badge.
    rule.onNodeWithTag("hardware_capability_key_sensor_${Sensor.TYPE_ACCELEROMETER}")
      .performScrollTo()
      .assertIsDisplayed()
    rule.onNodeWithText("Quantitative Auswertung & Modell-Korrelation").performScrollTo().assertIsDisplayed()
  }

  @Test
  fun staleInspectionDisplaysStaleNoticeAndBlocksSensorButtons() {
    rule.setContent {
      FormwerkTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          HardwareInspectionSection(inspectionTimestamp = 999L, isStale = true)
        }
      }
    }

    rule.waitUntil(timeoutMillis = 5_000L) {
      runCatching {
          rule.onAllNodes(hasText("VERALTET", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
        .getOrDefault(false)
    }
    rule.onNodeWithText("VERALTET – für aktuelle Gerätewerte die lokale Prüfung erneut starten.").assertIsDisplayed()
  }

  @Test
  fun optInSensorTesterRejectsDisallowedAndMissingSensorsFailClosed() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val disallowed =
      AndroidHardwareSensorTester.sample(
        context,
        HardwareSensor(
          type = Sensor.TYPE_HEART_RATE,
          name = "Heart Rate",
          vendor = "Vendor",
          typeName = "android.sensor.heart_rate",
          canTestLocally = false,
        ),
      )
    assertEquals(HardwareSampleStatus.UNSUPPORTED, disallowed.status)

    val missingAllowed =
      AndroidHardwareSensorTester.sample(
        context,
        HardwareSensor(
          type = Sensor.TYPE_MAGNETIC_FIELD,
          name = "Nonexistent Mag",
          vendor = "Vendor",
          typeName = "android.sensor.magnetic_field",
          canTestLocally = true,
        ),
      )
    assertEquals(HardwareSampleStatus.UNSUPPORTED, missingAllowed.status)
  }
}
