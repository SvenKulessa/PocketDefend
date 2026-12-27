package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.Routes

/** Navigation only: opening a category must never start a scan or provider request. */
internal fun planetDestination(category: UniverseDiagnosticCategory): String = when (category) {
  UniverseDiagnosticCategory.SYSTEM_HEALTH -> Routes.ROUTE_INSPECTION
  UniverseDiagnosticCategory.BATTERY -> Routes.ROUTE_BATTERY
  UniverseDiagnosticCategory.APPS_SECURITY -> Routes.ROUTE_APPS
  UniverseDiagnosticCategory.NETWORK_RETHINK -> Routes.ROUTE_RETHINK_GUIDE
  UniverseDiagnosticCategory.PRIVACY_COCKPIT -> Routes.ROUTE_PRIVACY_SUMMARY
  UniverseDiagnosticCategory.AI_ADVISOR -> Routes.ROUTE_AI_ADVISOR
  UniverseDiagnosticCategory.CLOUD_NOTES -> Routes.ROUTE_CLOUD_SYNC
}

@Composable
internal fun PlanetNavigationHub(
  offlineQa: Boolean,
  onOpenCategory: (UniverseDiagnosticCategory) -> Unit,
  onOpenDesign: () -> Unit,
  onOpenPrivacyInfo: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BoxWithConstraints(modifier.fillMaxSize().testTag("planet_navigation_hub")) {
    val fontScale = LocalDensity.current.fontScale
    val columns = PlanetGridLayout.columns(maxWidth.value, fontScale)
    val stackFooter = PlanetGridLayout.stackFooter(maxWidth.value, fontScale)
    val groups = UniverseDiagnosticCategory.entries.chunked(columns)
    Column(
      Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 10.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      // Preserve the approved artwork; crop the rectangular edge into a theme-colored orbital badge.
      Surface(
        modifier = Modifier.size(78.dp).testTag("planet_brand_logo"),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = .7f)),
      ) {
        Image(
          painter = painterResource(R.drawable.pocketdefend_logo),
          contentDescription = "PocketDefend Logo",
          modifier = Modifier.fillMaxSize().padding(3.dp).clip(CircleShape),
          contentScale = ContentScale.Crop,
        )
      }
      Text("PocketDefend", style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.semantics { heading() })
      if (offlineQa) Text("QA · Offline", style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onBackground)
      Text("Wähle deinen Schutzplaneten", color = MaterialTheme.colorScheme.onBackground,
        style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
      Surface(
        modifier = Modifier.widthIn(max = PlanetGridLayout.MAX_SURFACE_WIDTH_DP.dp).fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = .94f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      ) {
        Column(Modifier.padding(PlanetGridLayout.GRID_PADDING_DP.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          groups.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
              row.forEach { category ->
                Column(
                  Modifier.weight(1f).heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium)
                    .clickable(role = Role.Button, onClickLabel = "${category.title} öffnen") { onOpenCategory(category) }
                    .testTag("planet_${category.id}").padding(4.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                  val accent = category.accentColor
                  Box(
                    Modifier.size(58.dp).clip(CircleShape)
                      .background(Brush.radialGradient(listOf(accent.copy(alpha = .34f), MaterialTheme.colorScheme.surfaceContainerHigh))),
                    contentAlignment = Alignment.Center,
                  ) {
                    Surface(
                      shape = CircleShape,
                      modifier = Modifier.fillMaxSize(),
                      color = Color.Transparent,
                      border = BorderStroke(2.dp, accent),
                    ) {}
                    Icon(category.icon, contentDescription = null, modifier = Modifier.size(28.dp),
                      tint = MaterialTheme.colorScheme.onSurface)
                  }
                  Text(category.shortLabel, style = MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurface)
                }
              }
              repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
          }
        }
      }
      if (stackFooter) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
          PlanetFooterActions(onOpenDesign, onOpenPrivacyInfo)
        }
      } else {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
          PlanetFooterActions(onOpenDesign, onOpenPrivacyInfo)
        }
      }
    }
  }
}

@Composable
private fun PlanetFooterActions(onOpenDesign: () -> Unit, onOpenPrivacyInfo: () -> Unit) {
  TextButton(onClick = onOpenDesign, modifier = Modifier.heightIn(min = 48.dp).testTag("planet_design")) { Text("Design") }
  TextButton(onClick = onOpenPrivacyInfo, modifier = Modifier.heightIn(min = 48.dp).testTag("planet_privacy_info")) { Text("Datenschutzinfo", textAlign = TextAlign.Center) }
}
