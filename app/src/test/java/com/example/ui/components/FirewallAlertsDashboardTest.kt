package com.example.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.example.devicecare.InspectionResult
import com.example.devicecare.SystemHealthSnapshot
import com.example.features.permissions.GrantedDangerousPermission
import com.example.features.permissions.InstalledAppPermissionInfo
import com.example.features.permissions.InstalledAppsScanResult
import com.example.features.permissions.SensitivityCategory
import com.example.security.firewall.AppProtectionAnalyzer
import com.example.ui.DeviceCareUiState
import com.example.ui.screens.InspectionScreen
import com.example.ui.theme.FormwerkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class FirewallAlertsDashboardTest {

  @get:Rule val rule = createComposeRule()

  @Test
  fun computeSummaryFailsClosedBeforeScanAndOnError() {
    val idle = computeFirewallAlertsSummary(scanResult = null, ruleOverrides = emptyMap())
    assertFalse(idle.isScanned)
    assertFalse(idle.hasError)
    assertEquals(0, idle.blockedAppsCount)
    assertEquals(0, idle.tamperWarningsCount)
    assertEquals(HealthIndicatorLevel.UNVERIFIED, idle.indicator.level)
    assertEquals("BEREIT", idle.indicator.label)

    val failed =
      computeFirewallAlertsSummary(
        scanResult =
          InstalledAppsScanResult(
            scannedAtMillis = 100L,
            visiblePackageCount = 0,
            apps = emptyList(),
            errorMessage = "Paketliste nicht verfügbar",
          ),
        ruleOverrides = emptyMap(),
      )
    assertTrue(failed.isScanned)
    assertTrue(failed.hasError)
    assertEquals("FEHLER", failed.indicator.label)
    assertEquals(0, failed.totalAlertAppsCount)
  }

  @Test
  fun dashboardVisualizesActiveFirewallAlertsAndOverridesFromScannedApps() {
    val torchAppBase =
      InstalledAppPermissionInfo(
        packageName = "com.example.sideloadtorch",
        appName = "Flash Debug",
        isSystemApp = false,
        totalRequestedPermissions = 2,
        grantedDangerousPermissions = emptyList(),
      )
    val torchApp =
      torchAppBase.copy(
        securityPosture =
          AppProtectionAnalyzer.analyzeMetadata(
            app = torchAppBase,
            requestedPermissions = setOf("android.permission.INTERNET"),
            grantedPermissions = emptySet(),
            installerPackage = null,
            isDebuggable = true,
            isTestOnly = false,
            lastUpdateTimeMillis = 100L,
            signerSha256Prefixes = listOf("AA11"),
            hasInternetPermission = true,
            declaresAccessibilityService = false,
            usesCleartextTraffic = false,
          )
      )

    val streamAppBase =
      InstalledAppPermissionInfo(
        packageName = "com.example.httpreader",
        appName = "News Reader",
        isSystemApp = false,
        totalRequestedPermissions = 3,
        grantedDangerousPermissions =
          listOf(
            GrantedDangerousPermission(
              fullName = "android.permission.ACCESS_FINE_LOCATION",
              shortName = "ACCESS_FINE_LOCATION",
              category = SensitivityCategory.LOCATION,
              description = null,
            )
          ),
      )
    val streamApp =
      streamAppBase.copy(
        securityPosture =
          AppProtectionAnalyzer.analyzeMetadata(
            app = streamAppBase,
            requestedPermissions =
              setOf("android.permission.INTERNET", "android.permission.ACCESS_FINE_LOCATION"),
            grantedPermissions = setOf("android.permission.ACCESS_FINE_LOCATION"),
            installerPackage = "com.android.vending",
            isDebuggable = false,
            isTestOnly = false,
            lastUpdateTimeMillis = 100L,
            signerSha256Prefixes = listOf("BB22"),
            hasInternetPermission = true,
            declaresAccessibilityService = false,
            usesCleartextTraffic = true,
          )
      )

    val scanResult =
      InstalledAppsScanResult(
        scannedAtMillis = 5_000L,
        visiblePackageCount = 2,
        apps = listOf(torchApp, streamApp),
      )

    var scanClicks = 0
    var openAppsClicks = 0
    var openRethinkClicks = 0

    rule.setContent {
      FormwerkTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          SystemHealthDashboardHub(
            uiState =
              DeviceCareUiState(
                inspectionResult =
                  InspectionResult(
                    collectedAtMillis = 5_000L,
                    batteryPercent = 76,
                    batteryChargingState = "DISCHARGING",
                    batteryTemperatureDisplay = "31.0 °C",
                    systemHealthSnapshot =
                      SystemHealthSnapshot(
                        storageTotalBytes = 100L * 1024L * 1024L * 1024L,
                        storageAvailableBytes = 40L * 1024L * 1024L * 1024L,
                        memoryTotalBytes = 8L * 1024L * 1024L * 1024L,
                        memoryAvailableBytes = 4L * 1024L * 1024L * 1024L,
                      ),
                  ),
                installedAppsScanResult = scanResult,
                appRethinkRuleOverrides =
                  mapOf("com.example.httpreader" to mapOf("rule_block_all" to true)),
              ),
            isWide = false,
            onStartInspection = {},
            onOpenBatteryMonitor = {},
            onOpenAppPermissions = { openAppsClicks++ },
            onOpenSystemSecurity = {},
            onOpenPrivacySummary = {},
            onOpenAiAdvisor = {},
            onOpenCloudSync = {},
            onOpenRethinkGuide = { openRethinkClicks++ },
            onRunAppScan = { scanClicks++ },
          )
        }
      }
    }
    rule.waitForIdle()

    rule.onNodeWithTag("hub_firewall_alerts_card").assertExists()
    rule.onNodeWithTag("hub_firewall_status_icon", useUnmergedTree = true).assertExists()
    rule.onNodeWithTag("hub_firewall_distribution_bar", useUnmergedTree = true).assertExists()
    rule.onNodeWithText("WARNUNG").assertExists()
    rule.onNodeWithText("Flash Debug").assertExists()
    rule.onNodeWithText("News Reader").assertExists()

    rule.onNodeWithTag("hub_firewall_scan_button").performScrollTo().performClick()
    rule.onNodeWithTag("hub_firewall_open_apps_button").performScrollTo().performClick()
    rule.onNodeWithTag("hub_firewall_open_rethink_button").performScrollTo().performClick()

    assertEquals(1, scanClicks)
    assertEquals(1, openAppsClicks)
    assertEquals(1, openRethinkClicks)
  }

  @Test
  fun centralInspectionScreenRendersIdleFirewallAlertsWithoutFabricatedAlerts() {
    var appScanTriggered = 0
    rule.setContent {
      FormwerkTheme {
        InspectionScreen(
          uiState = DeviceCareUiState(),
          onStartInspection = {},
          onCycleThemeMode = {},
          onSettingsMessage = {},
          onOpenBatteryMonitor = {},
          onOpenAiAdvisor = {},
          onOpenCloudSync = {},
          onOpenSystemSecurity = {},
          onOpenPrivacySummary = {},
          onOpenAppPermissions = {},
          onRunAppScan = { appScanTriggered++ },
        )
      }
    }
    rule.waitForIdle()

    rule.onNodeWithTag("devicecare_scroll_content")
      .performScrollToNode(hasTestTag("system_health_dashboard_hub"))
    rule.onNodeWithTag("hub_firewall_scan_button").assertIsDisplayed().performClick()
    assertEquals(1, appScanTriggered)
  }
}
