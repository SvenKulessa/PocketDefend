package com.example.ui.screens

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsSelected
import com.example.security.firewall.FirewallSession
import com.example.security.firewall.RethinkProfile
import com.example.security.firewall.TrafficJournal
import com.example.ui.DeviceCareUiState
import com.example.ui.theme.FormwerkTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FirewallPanelTest {
  @get:Rule val rule = createComposeRule()

  @Test fun changingProfilesDoesNotActivateVpnOrLogging() {
    rule.setContent {
      FormwerkTheme { RethinkRecommendationsScreen(DeviceCareUiState(), {}, {}, {}) }
    }
    rule.onNodeWithTag("firewall_open_panel").performClick()
    for (profile in RethinkProfile.entries) {
      val option = rule.onNodeWithTag("firewall_level_" + profile.name)
      option.performScrollTo().performClick()
      option.assertIsSelected()
    }
    rule.onNodeWithTag("firewall_start").performScrollTo().performClick()
    rule.onNodeWithText("Zustimmen und fortfahren").assertExists()
    rule.onNodeWithText("Abbrechen").performClick()
    rule.onNodeWithText("Zustimmen und fortfahren").assertDoesNotExist()
    assertNull(FirewallSession.active.value)
    rule.onNodeWithTag("firewall_log_OFF").assertIsSelected()
    rule.onNodeWithTag("firewall_level_EVERYDAY").performScrollTo().performClick()
    rule.onNodeWithText("Diagnose ansehen und senden").performScrollTo().performClick()
    rule.onNodeWithText("Abbrechen").performClick()
    assertNull(FirewallSession.active.value)
    assertFalse(FirewallSession.alerts.value)
    assertEquals(TrafficJournal.Mode.OFF, FirewallSession.mode.value)
    assertEquals(0, FirewallSession.journal.size())
  }
}
