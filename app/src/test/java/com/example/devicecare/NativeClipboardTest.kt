package com.example.devicecare

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.security.firewall.RethinkProfile
import com.example.ui.DeviceCareUiState
import com.example.ui.components.NativeCopyActionButton
import com.example.ui.screens.HardwareInspectionSection
import com.example.ui.screens.InspectionScreen
import com.example.ui.screens.PrivacySummaryScreen
import com.example.ui.screens.RethinkRecommendationsScreen
import com.example.ui.screens.SystemSecurityWorkflowScreen
import com.example.ui.theme.FormwerkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NativeClipboardTest {

  @get:Rule val rule = createComposeRule()

  @Test
  fun copyHelperSetsClipDataAndSensitiveFlagCorrectly() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    val sensitiveOutcome =
      DeviceClipboardHelper.copy(
        context = context,
        request =
          ClipboardCopyRequest(
            label = "Signatur",
            text = "SHA256:AABBCC",
            isSensitive = true,
          ),
        sdkInt = Build.VERSION_CODES.TIRAMISU,
      )
    assertTrue(sensitiveOutcome.copied)
    assertTrue(sensitiveOutcome.markedSensitive)
    assertTrue(sensitiveOutcome.usesNativeSystemConfirmation)
    assertNull(sensitiveOutcome.accessibleConfirmationMessage)

    val sensitiveClip = clipboard.primaryClip
    assertNotNull(sensitiveClip)
    assertEquals("SHA256:AABBCC", sensitiveClip!!.getItemAt(0).text.toString())
    assertTrue(
      sensitiveClip.description.extras?.getBoolean(DeviceClipboardHelper.EXTRA_IS_SENSITIVE_COMPAT) ==
        true
    )

    val plainOutcome =
      DeviceClipboardHelper.copy(
        context = context,
        request =
          ClipboardCopyRequest(
            label = "Rethink Profil",
            text = "Alltag-Profil",
            isSensitive = false,
          ),
        sdkInt = Build.VERSION_CODES.TIRAMISU,
      )
    assertTrue(plainOutcome.copied)
    assertFalse(plainOutcome.markedSensitive)
    val plainClip = clipboard.primaryClip!!
    assertEquals("Alltag-Profil", plainClip.getItemAt(0).text.toString())
    assertFalse(
      plainClip.description.extras?.getBoolean(DeviceClipboardHelper.EXTRA_IS_SENSITIVE_COMPAT) ==
        true
    )
  }

  @Test
  fun legacyAndroidShowsAccessibleConfirmationAndRejectsEmptyContent() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("Baseline", "Vorheriger Wert"))

    val rejected =
      DeviceClipboardHelper.copy(
        context = context,
        request = ClipboardCopyRequest(label = "Leer", text = "   ", isSensitive = true),
        sdkInt = Build.VERSION_CODES.R,
      )
    assertFalse(rejected.copied)
    assertEquals("EMPTY_CONTENT", rejected.reasonCode)
    assertEquals("Vorheriger Wert", clipboard.primaryClip?.getItemAt(0)?.text?.toString())

    val legacy =
      DeviceClipboardHelper.copy(
        context = context,
        request = ClipboardCopyRequest(label = "Sicherheitscheck", text = "Android 15", isSensitive = true),
        sdkInt = Build.VERSION_CODES.R,
      )
    assertTrue(legacy.copied)
    assertFalse(legacy.usesNativeSystemConfirmation)
    assertNotNull(legacy.accessibleConfirmationMessage)
    assertTrue(legacy.accessibleConfirmationMessage!!.contains("Sicherheitscheck"))
    assertTrue(legacy.accessibleConfirmationMessage!!.contains("kein Zugriffsschutz"))
    assertEquals("Android 15", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
  }

  @Test
  fun preAndroid13ButtonDisplaysAccessibleConfirmationAndCallback() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val announcements = mutableListOf<String>()

    rule.setContent {
      FormwerkTheme {
        NativeCopyActionButton(
          buttonText = "Diagnose kopieren",
          clipLabel = "Geräte-Diagnose",
          provideCopyText = { "Diagnosezeile 1" },
          testTagName = "legacy_copy_btn",
          isSensitive = true,
          sdkInt = Build.VERSION_CODES.R,
          onAccessibleConfirmation = { announcements.add(it) },
        )
      }
    }
    rule.waitForIdle()

    rule.onNodeWithTag("legacy_copy_btn").performClick()
    rule.waitForIdle()

    assertEquals("Diagnosezeile 1", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
    rule.onNodeWithTag("legacy_copy_btn_confirmation").assertExists()
    assertTrue(announcements.any { it.contains("Geräte-Diagnose") && it.contains("kopiert") })
  }

  @Test
  fun systemSecurityViewCopiesSensitiveEvidenceToClipboard() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    rule.setContent {
      FormwerkTheme {
        SystemSecurityWorkflowScreen(
          busy = false,
          evidenceLines =
            listOf(
              "Evidence: devicecare-system-update/1",
              "Android: 15 (API 35) [VERIFIED: System-API]",
              "Play Protect: NOT_PROVEN",
            ),
          settingsMessage = null,
          onBack = {},
          onInspect = {},
          onOpenSecuritySettings = {},
          onOpenServicesSettings = {},
          onOpenWebViewSettings = {},
          onOpenPlayStore = {},
          onOpenGoogleReleases = {},
        )
      }
    }
    rule.waitForIdle()

    rule.onNodeWithTag("system_security_copy_button").performScrollTo().performClick()
    rule.waitForIdle()

    val clip = clipboard.primaryClip!!
    val text = clip.getItemAt(0).text.toString()
    assertTrue(text.contains("Prüfbasis: devicecare-system-update/1"))
    assertTrue(text.contains("Lokal nicht bestätigt"))
    assertTrue(
      clip.description.extras?.getBoolean(DeviceClipboardHelper.EXTRA_IS_SENSITIVE_COMPAT) == true
    )
  }

  @Test
  fun hardwareSectionCopiesLocalInventoryWithSensitiveFlag() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    rule.setContent {
      FormwerkTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          HardwareInspectionSection(inspectionTimestamp = 999L, isStale = false)
        }
      }
    }
    rule.waitUntil(timeoutMillis = 5_000) {
      rule.onAllNodes(hasTestTag("hardware_copy_button")).fetchSemanticsNodes().isNotEmpty()
    }
    rule.waitForIdle()

    rule.onNodeWithTag("hardware_copy_button").performScrollTo().performClick()
    rule.waitForIdle()

    val clip = clipboard.primaryClip!!
    val text = clip.getItemAt(0).text.toString()
    assertTrue(text.contains("Lokale Hardware-Diagnose"))
    assertTrue(
      clip.description.extras?.getBoolean(DeviceClipboardHelper.EXTRA_IS_SENSITIVE_COMPAT) == true
    )
  }

  @Test
  fun ownAppIdentityViewCopiesSignerIdentityAsSensitive() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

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
        )
      }
    }
    rule.waitForIdle()

    rule.onNodeWithTag("devicecare_scroll_content").performScrollToNode(hasTestTag("own_app_identity_card"))
    rule.onNodeWithTag("own_app_identity_read_button").performScrollTo().performClick()
    rule.waitForIdle()

    rule.onNodeWithTag("devicecare_scroll_content").performScrollToNode(hasTestTag("own_app_identity_copy_button"))
    rule.onNodeWithTag("own_app_identity_copy_button").performClick()
    rule.waitForIdle()

    val clip = clipboard.primaryClip!!
    val text = clip.getItemAt(0).text.toString()
    assertTrue(text.contains(context.packageName))
    assertTrue(
      clip.description.extras?.getBoolean(DeviceClipboardHelper.EXTRA_IS_SENSITIVE_COMPAT) == true
    )
  }

  @Test
  fun rethinkRecommendationsViewCopiesProfileAndSingleRecommendation() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    rule.setContent {
      FormwerkTheme {
        RethinkRecommendationsScreen(
          uiState = DeviceCareUiState(),
          onBack = {},
          onOpenAppPermissions = {},
          onShowSnackbar = {},
        )
      }
    }
    rule.waitForIdle()

    rule
      .onNodeWithTag("rethink_recommendations_list")
      .performScrollToNode(hasTestTag("rethink_copy_profile_button"))
    rule.onNodeWithTag("rethink_copy_profile_button").performClick()
    rule.waitForIdle()

    val profileClip = clipboard.primaryClip!!
    val profileText = profileClip.getItemAt(0).text.toString()
    assertTrue(profileText.contains(RethinkProfile.EVERYDAY.title))
    assertFalse(
      profileClip.description.extras?.getBoolean(DeviceClipboardHelper.EXTRA_IS_SENSITIVE_COMPAT) ==
        true
    )

    rule
      .onNodeWithTag("rethink_recommendations_list")
      .performScrollToNode(hasTestTag("rethink_copy_rec_dns_doh_rdns"))
    rule.onNodeWithTag("rethink_copy_rec_dns_doh_rdns").performClick()
    rule.waitForIdle()

    val recText = clipboard.primaryClip!!.getItemAt(0).text.toString()
    assertTrue(recText.contains("DNS"))
  }

  @Test
  fun privacySummaryCopiesCheckedDiagnosticReport() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    rule.setContent {
      FormwerkTheme {
        PrivacySummaryScreen(
          uiState =
            DeviceCareUiState(
              inspectionResult =
                InspectionResult(
                  collectedAtMillis = 123L,
                  batteryPercent = 88,
                )
            ),
          privacyAnalysisState = com.example.ai.PermissionPrivacyAnalysisState.Idle,
          onBack = {},
          onRunCombinedCheck = {},
          onOpenAppPermissions = {},
          onOpenSystemSecurity = {},
          onOpenAiAdvisor = {},
          onShowSnackbar = {},
        )
      }
    }
    rule.waitForIdle()

    rule.onNodeWithTag("privacy_summary_copy_button").performScrollTo().performClick()
    rule.waitForIdle()

    val clip = clipboard.primaryClip!!
    val text = clip.getItemAt(0).text.toString()
    assertTrue(text.contains("Datenschutz-Cockpit"))
    assertTrue(
      clip.description.extras?.getBoolean(DeviceClipboardHelper.EXTRA_IS_SENSITIVE_COMPAT) == true
    )
  }
}
