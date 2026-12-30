package com.example.ui.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.ui.DeviceCareUiState
import com.example.ui.Routes
import com.example.ui.screens.InspectionScreen
import com.example.ui.theme.FormwerkTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-mdpi")
class PlanetNavigationHubTest {
  @get:Rule val rule = createComposeRule()

  @Test fun adaptiveGridWidthAndFontScale() {
    PlanetGridLayoutContract.verify()
  }

  @Test fun allSevenPlanetsOpenDistinctExistingCategoriesWithoutScan() {
    val opened = mutableListOf<UniverseDiagnosticCategory>()
    var settings = 0
    var privacy = 0
    rule.setContent {
      FormwerkTheme {
        PlanetNavigationHub(true, { opened.add(it) }, { settings++ }, { privacy++ })
      }
    }
    rule.waitForIdle()
    assertEquals(emptyList<UniverseDiagnosticCategory>(), opened)
    rule.onNodeWithTag("planet_brand_logo").assertIsDisplayed()
    UniverseDiagnosticCategory.entries.forEach {
      rule.onNodeWithTag("planet_" + it.id).assertIsDisplayed().performClick()
    }
    assertEquals(UniverseDiagnosticCategory.entries.toList(), opened)
    assertEquals(listOf(Routes.ROUTE_INSPECTION, Routes.ROUTE_BATTERY, Routes.ROUTE_APPS,
      Routes.ROUTE_RETHINK_GUIDE, Routes.ROUTE_PRIVACY_SUMMARY, Routes.ROUTE_AI_ADVISOR,
      Routes.ROUTE_CLOUD_SYNC), opened.map(::planetDestination))
    rule.onNodeWithTag("planet_design").assertIsDisplayed().performClick()
    rule.onNodeWithTag("planet_privacy_info").assertIsDisplayed().performClick()
    assertEquals(1, settings)
    assertEquals(1, privacy)
  }

  @Test fun focusedSystemStartsOnlyOnActionAndSeparatesIdentity() {
    var scans = 0
    rule.setContent {
      FormwerkTheme {
        InspectionScreen(
          uiState = DeviceCareUiState(),
          onStartInspection = { scans++ },
          onCycleThemeMode = {},
          onSettingsMessage = {},
          onOpenBatteryMonitor = {},
          onOpenAiAdvisor = {},
          onOpenCloudSync = {},
          onOpenSystemSecurity = {},
          onOpenPrivacySummary = {},
          onOpenAppPermissions = {},
          focusedCategory = true,
        )
      }
    }
    assertEquals(0, scans)
    rule.onNodeWithTag("hero_inspection_card").assertDoesNotExist()
    rule.onNodeWithTag("interactive_universe_orbit_card").assertDoesNotExist()
    rule.onNodeWithTag("quick_nav_menu_button").assertDoesNotExist()
    rule.onNodeWithTag("inspection_start_button").assertIsDisplayed().performClick()
    assertEquals(1, scans)
    rule.onNodeWithTag("system_section_identität").assertIsDisplayed().performClick()
    rule.onNodeWithTag("own_app_identity_read_button").assertIsDisplayed()
    rule.onNodeWithTag("own_app_identity_readback").assertDoesNotExist()
    rule.onNodeWithTag("own_app_identity_read_button").performClick()
    rule.onNodeWithTag("own_app_identity_readback").assertExists()
    rule.onNodeWithTag("inspection_start_button").assertDoesNotExist()
    rule.onNodeWithTag("system_section_speicher").assertIsDisplayed().performClick()
    rule.onNodeWithTag("own_app_identity_readback").assertDoesNotExist()
    assertEquals(1, scans)
  }
}
