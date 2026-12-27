package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalConfiguration
import android.content.res.Configuration
import java.util.Locale
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.ui.screens.PrivacyPolicyScreen
import com.example.ui.theme.FormwerkTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** UI-only checks: not a legal approval or proof of on-device network behavior. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PrivacyPolicyUiTest {

  @get:Rule val rule = createAndroidComposeRule<MainActivity>()

  @Test
  fun privacyAvailableBeforeInspectionAndBackNavigationWorks() {
    rule.waitForIdle()
    rule.onNodeWithTag("planet_privacy_info").performScrollTo().performClick()
    rule.waitForIdle()

    rule.onNodeWithTag("privacy_policy_screen").assertExists()
    rule.onNodeWithTag("privacy_policy_title").assertExists()
    rule.onNodeWithTag("privacy_policy_controller").assertExists()
    rule.onNodeWithTag("privacy_policy_access").assertExists()
    rule.onNodeWithTag("privacy_policy_network").assertExists()
    // Scanning must not be accessible from the standalone policy view.
    rule.onNodeWithTag("inspection_start_button").assertDoesNotExist()

    rule.onNodeWithTag("privacy_policy_back").performClick()
    rule.waitForIdle()

    rule.onNodeWithTag("planet_navigation_hub").assertExists()
    rule.onNodeWithTag("inspection_start_button").assertDoesNotExist()
    rule.onNodeWithTag("planet_privacy_info").assertExists()
    rule.onNodeWithTag("planet_system_health").performScrollTo().performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("inspection_start_button").assertExists()
    rule.onNodeWithTag("hardware_inspection").assertDoesNotExist()
  }
}

/** Locale changes must update the visible privacy notice without recreating the screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PrivacyPolicyLocaleUiTest {
  @get:Rule val rule = createComposeRule()

  @Test
  fun noticeRecomposesWhenLocaleChanges() {
    val locale = mutableStateOf(Configuration().apply { setLocale(Locale.forLanguageTag("en-US")) })
    rule.setContent {
      FormwerkTheme {
        CompositionLocalProvider(LocalConfiguration provides locale.value) {
          PrivacyPolicyScreen(onBack = {})
        }
      }
    }
    rule.onNodeWithTag("privacy_policy_title").assertTextEquals("Privacy Policy")
    rule.runOnIdle { locale.value = Configuration().apply { setLocale(Locale.forLanguageTag("de-DE")) } }
    rule.onNodeWithTag("privacy_policy_title").assertTextEquals("Datenschutz & Transparenz")
    rule.runOnIdle { locale.value = Configuration().apply { setLocale(Locale.forLanguageTag("en-US")) } }
    rule.onNodeWithTag("privacy_policy_title").assertTextEquals("Privacy Policy")
  }
}
