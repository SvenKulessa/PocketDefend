package com.example.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.BuildConfig
import com.example.ai.AiAdvisorViewModel
import com.example.ui.components.PlanetNavigationHub
import com.example.ui.components.planetDestination
import androidx.compose.material3.TextButton
import com.example.ui.components.UniverseCosmicBackground
import com.example.ui.components.UniverseDiagnosticCategory
import com.example.ui.screens.AiAdvisorScreen
import com.example.ui.screens.AppPermissionsScreen
import com.example.ui.screens.BatteryDashboardScreen
import com.example.ui.screens.CloudSyncScreen
import com.example.ui.screens.DesignSystemScreen
import com.example.ui.screens.InspectionScreen
import com.example.ui.screens.PrivacyPolicyScreen
import com.example.ui.screens.PrivacySummaryScreen
import com.example.ui.screens.RethinkRecommendationsScreen
import com.example.ui.screens.SystemSecurityFeatureScreen
import com.example.ui.theme.FormwerkTheme
import kotlinx.coroutines.launch

object Routes {
  const val ROUTE_PLANETS = "planets"
  const val ROUTE_INSPECTION = "inspection"
  const val ROUTE_BATTERY = "battery"
  const val ROUTE_AI_ADVISOR = "ai_advisor"
  const val ROUTE_CLOUD_SYNC = "cloud_sync"
  const val ROUTE_SYSTEM_SECURITY = "system_security"
  const val ROUTE_PRIVACY_SUMMARY = "privacy_summary"
  const val ROUTE_RETHINK_GUIDE = "rethink_guide"
  const val ROUTE_APPS = "apps"
  const val ROUTE_DESIGN = "design"
  const val ROUTE_PRIVACY_POLICY = "privacy_policy"
}

@Composable
fun DeviceCareApp(
  viewModel: DeviceCareViewModel = viewModel(),
  aiAdvisorViewModel: AiAdvisorViewModel = viewModel(),
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val aiState by aiAdvisorViewModel.uiState.collectAsStateWithLifecycle()
  val privacyAnalysisState by aiAdvisorViewModel.privacyAnalysisState.collectAsStateWithLifecycle()
  val postureNextStepsState by aiAdvisorViewModel.postureNextStepsState.collectAsStateWithLifecycle()
  val navController = rememberNavController()
  val navBackStackEntry by navController.currentBackStackEntryAsState()
  val currentDestination = navBackStackEntry?.destination
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val haptics = LocalHapticFeedback.current
  var selectedUniverseCategory by remember {
    mutableStateOf(UniverseDiagnosticCategory.SYSTEM_HEALTH)
  }
  var planetPulseNonce by remember { mutableIntStateOf(0) }

  fun performHaptic() {
    if (uiState.preferences.hapticPreview) {
      haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
  }

  fun pulsePlanet(category: UniverseDiagnosticCategory? = null) {
    if (category != null) {
      selectedUniverseCategory = category
    }
    planetPulseNonce += 1
  }

  fun showMessage(message: String) {
    scope.launch {
      snackbarHostState.currentSnackbarData?.dismiss()
      snackbarHostState.showSnackbar(message)
    }
  }

  fun navigateTopLevel(route: String) {
    performHaptic()
    val mapped =
      when (route) {
        Routes.ROUTE_INSPECTION -> UniverseDiagnosticCategory.SYSTEM_HEALTH
        Routes.ROUTE_APPS -> UniverseDiagnosticCategory.APPS_SECURITY
        Routes.ROUTE_RETHINK_GUIDE -> UniverseDiagnosticCategory.NETWORK_RETHINK
        Routes.ROUTE_PRIVACY_SUMMARY -> UniverseDiagnosticCategory.PRIVACY_COCKPIT
        else -> null
      }
    pulsePlanet(mapped)
    navController.navigate(route) {
      popUpTo(navController.graph.findStartDestination().id) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  fun launchUniverseCategoryAction(category: UniverseDiagnosticCategory) {
    performHaptic()
    pulsePlanet(category)
    navController.navigate(planetDestination(category)) { launchSingleTop = true }
  }

  FormwerkTheme(
    palette = uiState.preferences.palette,
    themeMode = uiState.preferences.themeMode,
    cornerStyle = uiState.preferences.cornerStyle,
  ) {
    Surface(
      modifier = Modifier.fillMaxSize(),
      color = MaterialTheme.colorScheme.background,
    ) {
      Box(modifier = Modifier.fillMaxSize()) {

        UniverseCosmicBackground(
          activeCategory = selectedUniverseCategory,
          planetPulseNonce = planetPulseNonce,
          themeMode = uiState.preferences.themeMode,
          modifier = Modifier.fillMaxSize(),
        )

        Scaffold(
          modifier = Modifier.fillMaxSize(),
          containerColor = Color.Transparent,
          contentWindowInsets = WindowInsets.safeDrawing,
          snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
          bottomBar = {
            if (currentDestination?.route != null && currentDestination?.route != Routes.ROUTE_PLANETS) {
              Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(4.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
                  TextButton(
                    onClick = {
                      pulsePlanet()
                      navController.popBackStack(Routes.ROUTE_PLANETS, inclusive = false)
                    },
                    modifier = Modifier.testTag("nav_planets_home"),
                  ) { Text("Zur Planetenübersicht") }
                }
              }
            }
          },
        ) { innerPadding ->
          Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
              NavHost(
                navController = navController,
                startDestination = Routes.ROUTE_PLANETS,
                modifier = Modifier.fillMaxSize(),
              ) {
                composable(Routes.ROUTE_PLANETS) {
                  PlanetNavigationHub(
                    offlineQa = BuildConfig.OFFLINE_QA,
                    onOpenCategory = ::launchUniverseCategoryAction,
                    onOpenDesign = { navigateTopLevel(Routes.ROUTE_DESIGN) },
                    onOpenPrivacyInfo = { navigateTopLevel(Routes.ROUTE_PRIVACY_POLICY) },
                  )
                }

                composable(Routes.ROUTE_INSPECTION) {
                  InspectionScreen(
                    uiState = uiState,
                    focusedCategory = true,
                    onStartInspection = {
                      performHaptic()
                      pulsePlanet(UniverseDiagnosticCategory.SYSTEM_HEALTH)
                      viewModel.startManualInspection()
                    },
                    onCycleThemeMode = {
                      performHaptic()
                      pulsePlanet()
                      viewModel.cycleThemeMode()
                    },
                    onSettingsMessage = viewModel::setSettingsMessage,
                    onOpenBatteryMonitor = {
                      performHaptic()
                      pulsePlanet(UniverseDiagnosticCategory.BATTERY)
                      navController.navigate(Routes.ROUTE_BATTERY)
                    },
                    onOpenAiAdvisor = {
                      performHaptic()
                      pulsePlanet(UniverseDiagnosticCategory.AI_ADVISOR)
                      navController.navigate(Routes.ROUTE_AI_ADVISOR)
                    },
                    onOpenCloudSync = {
                      performHaptic()
                      pulsePlanet(UniverseDiagnosticCategory.CLOUD_NOTES)
                      navController.navigate(Routes.ROUTE_CLOUD_SYNC)
                    },
                    onOpenSystemSecurity = {
                      performHaptic()
                      pulsePlanet(UniverseDiagnosticCategory.PRIVACY_COCKPIT)
                      navController.navigate(Routes.ROUTE_SYSTEM_SECURITY)
                    },
                    onOpenPrivacySummary = { navigateTopLevel(Routes.ROUTE_PRIVACY_SUMMARY) },
                    onOpenAppPermissions = { navigateTopLevel(Routes.ROUTE_APPS) },
                    onOpenPrivacyPolicy = {
                      performHaptic()
                      navController.navigate(Routes.ROUTE_PRIVACY_POLICY)
                    },
                    onOpenRethinkGuide = { navigateTopLevel(Routes.ROUTE_RETHINK_GUIDE) },
                    selectedUniverseCategory = selectedUniverseCategory,
                    planetPulseNonce = planetPulseNonce,
                    onSelectUniverseCategory = { cat ->
                      performHaptic()
                      pulsePlanet(cat)
                    },
                    onPlanetTap = {
                      performHaptic()
                      val nextIdx =
                        (selectedUniverseCategory.ordinal + 1) %
                          UniverseDiagnosticCategory.entries.size
                      pulsePlanet(UniverseDiagnosticCategory.entries[nextIdx])
                    },
                    onTriggerUniverseAction = ::launchUniverseCategoryAction,
                    onRunAppScan = {
                      performHaptic()
                      pulsePlanet(UniverseDiagnosticCategory.APPS_SECURITY)
                      viewModel.startInstalledAppsScan()
                    },
                    onRefreshBatteryTrend = {
                      performHaptic()
                      pulsePlanet(UniverseDiagnosticCategory.BATTERY)
                      viewModel.refreshBatteryMonitor()
                    },
                    onScanStorageCaches = {
                      performHaptic()
                      pulsePlanet(UniverseDiagnosticCategory.SYSTEM_HEALTH)
                      viewModel.scanOwnAppStorageCaches()
                    },
                    onReleaseDiagnosticMemory = { viewModel.releaseOwnDiagnosticMemory() },
                    onClearStorageCacheItem = { item ->
                      performHaptic()
                      viewModel.clearOwnAppCacheItem(item)
                    },
                  )
                }

                composable(Routes.ROUTE_BATTERY) {
                  BatteryDashboardScreen(
                    uiState = uiState,
                    onBack = { navController.popBackStack() },
                    onRefresh = {
                      pulsePlanet(UniverseDiagnosticCategory.BATTERY)
                      viewModel.refreshBatteryMonitor(it)
                    },
                    onShowSnackbar = ::showMessage,
                    onToggleLowBatteryAlerts = { enabled ->
                      performHaptic()
                      pulsePlanet(UniverseDiagnosticCategory.BATTERY)
                      viewModel.setLowBatteryAlertsEnabled(enabled)
                    },
                  )
                }

                composable(Routes.ROUTE_AI_ADVISOR) {
                  AiAdvisorScreen(
                    aiState = aiState,
                    hasOptionalContextAvailable =
                      uiState.batterySnapshot != null || uiState.installedAppsScanResult != null,
                    onBack = { navController.popBackStack() },
                    onSendPrompt = { prompt ->
                      performHaptic()
                      pulsePlanet(UniverseDiagnosticCategory.AI_ADVISOR)
                      if (BuildConfig.OFFLINE_QA) {
                        showMessage("Offline-QA: KI-Dienste deaktiviert.")
                      } else {
                        aiAdvisorViewModel.sendPrompt(
                          rawPrompt = prompt,
                          batterySnapshot = uiState.batterySnapshot,
                          appsScanResult = uiState.installedAppsScanResult,
                        )
                      }
                    },
                    onToggleContext = {
                      performHaptic()
                      aiAdvisorViewModel.toggleIncludeAnonymizedContext()
                    },
                    onClearChat = {
                      performHaptic()
                      aiAdvisorViewModel.clearChat()
                    },
                  )
                }

                composable(Routes.ROUTE_CLOUD_SYNC) {
                  CloudSyncScreen(
                    onBack = { navController.popBackStack() },
                    onShowSnackbar = ::showMessage,
                  )
                }

                composable(Routes.ROUTE_SYSTEM_SECURITY) {
                  SystemSecurityFeatureScreen(onBack = { navController.popBackStack() })
                }

                composable(Routes.ROUTE_PRIVACY_POLICY) {
                  PrivacyPolicyScreen(onBack = { navController.popBackStack() })
                }

                composable(Routes.ROUTE_PRIVACY_SUMMARY) {
                  PrivacySummaryScreen(
                    uiState = uiState,
                    privacyAnalysisState = privacyAnalysisState,
                    postureNextStepsState = postureNextStepsState,
                    onBack = { navController.popBackStack() },
                    onRunCombinedCheck = {
                      performHaptic()
                      pulsePlanet(UniverseDiagnosticCategory.PRIVACY_COCKPIT)
                      viewModel.runPrivacyAndSecurityOverview()
                    },
                    onAnalyzePostureWithGemini = { summaryReport ->
                      performHaptic()
                      pulsePlanet(UniverseDiagnosticCategory.AI_ADVISOR)
                      if (BuildConfig.OFFLINE_QA) {
                        showMessage("Offline-QA: KI-Dienste deaktiviert.")
                      } else {
                        aiAdvisorViewModel.generatePostureNextSteps(
                          summaryReport = summaryReport,
                          batterySnapshot = uiState.batterySnapshot,
                        )
                      }
                    },
                    onClearPostureNextSteps = {
                      performHaptic()
                      aiAdvisorViewModel.clearPostureNextSteps()
                    },
                    onOpenAppPermissions = { navigateTopLevel(Routes.ROUTE_APPS) },
                    onOpenSystemSecurity = {
                      performHaptic()
                      navController.navigate(Routes.ROUTE_SYSTEM_SECURITY)
                    },
                    onOpenAiAdvisor = {
                      performHaptic()
                      navController.navigate(Routes.ROUTE_AI_ADVISOR)
                    },
                    onShowSnackbar = ::showMessage,
                    onScanInstalledApps = {
                      performHaptic()
                      pulsePlanet(UniverseDiagnosticCategory.APPS_SECURITY)
                      viewModel.startInstalledAppsScan()
                    },
                  )
                }

                composable(Routes.ROUTE_RETHINK_GUIDE) {
                  RethinkRecommendationsScreen(
                    uiState = uiState,
                    onBack = { navController.popBackStack() },
                    onOpenAppPermissions = { navigateTopLevel(Routes.ROUTE_APPS) },
                    onShowSnackbar = ::showMessage,
                  )
                }

                composable(Routes.ROUTE_APPS) {
                  AppPermissionsScreen(
                    uiState = uiState,
                    privacyAnalysisState = privacyAnalysisState,
                    onStartScan = {
                      performHaptic()
                      pulsePlanet(UniverseDiagnosticCategory.APPS_SECURITY)
                      viewModel.startInstalledAppsScan()
                    },
                    onAnalyzePrivacy = {
                      performHaptic()
                      pulsePlanet(UniverseDiagnosticCategory.AI_ADVISOR)
                      if (BuildConfig.OFFLINE_QA) {
                        showMessage("Offline-QA: KI-Dienste deaktiviert.")
                      } else {
                        aiAdvisorViewModel.analyzePermissionsPrivacy(uiState.installedAppsScanResult)
                      }
                    },
                    onClearPrivacyAnalysis = {
                      performHaptic()
                      aiAdvisorViewModel.clearPrivacyAnalysis()
                    },
                    onSearchQueryChange = viewModel::updateAppSearchQuery,
                    onSelectFilter = { filter ->
                      performHaptic()
                      viewModel.selectAppFilter(filter)
                    },
                    onToggleHideSystemApps = {
                      performHaptic()
                      viewModel.toggleHideSystemApps()
                    },
                    onToggleSectionCollapsed = { section ->
                      performHaptic()
                      viewModel.toggleAppSectionCollapsed(section)
                    },
                    onShowSnackbar = ::showMessage,
                    onSelectOriginFilter = { origin ->
                      performHaptic()
                      viewModel.selectAppOriginFilter(origin)
                    },
                    onOpenRethinkGuide = { navigateTopLevel(Routes.ROUTE_RETHINK_GUIDE) },
                    onToggleAppRethinkRule = { pkg, ruleId, enabled ->
                      performHaptic()
                      viewModel.setAppRethinkRuleEnabled(pkg, ruleId, enabled)
                    },
                    onResetAppRethinkRules = { pkg ->
                      performHaptic()
                      viewModel.resetAppRethinkRules(pkg)
                    },
                  )
                }

                composable(Routes.ROUTE_DESIGN) {
                  DesignSystemScreen(
                    uiState = uiState,
                    onSelectPalette = { palette ->
                      performHaptic()
                      pulsePlanet()
                      viewModel.setPalette(palette)
                      showMessage("Palette: ${palette.displayName}")
                    },
                    onSelectThemeMode = { mode ->
                      performHaptic()
                      pulsePlanet()
                      viewModel.setThemeMode(mode)
                    },
                    onSelectCornerStyle = { style ->
                      performHaptic()
                      viewModel.setCornerStyle(style)
                    },
                    onToggleCompactDensity = { enabled ->
                      performHaptic()
                      viewModel.setCompactDensity(enabled)
                    },
                    onToggleHapticPreview = { enabled -> viewModel.setHapticPreview(enabled) },
                    onResetDefaults = {
                      performHaptic()
                      pulsePlanet()
                      viewModel.resetDesignDefaults()
                      showMessage("Standarddesign wiederhergestellt")
                    },
                    onShowSnackbar = { msg ->
                      performHaptic()
                      showMessage(msg)
                    },
                  )
                }
              }
          }
        }
      }
    }
  }
}
