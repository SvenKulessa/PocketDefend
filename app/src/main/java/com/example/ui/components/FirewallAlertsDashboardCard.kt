package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.GppMaybe
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.features.permissions.InstalledAppsScanResult
import com.example.security.firewall.FirewallAction
import com.example.security.firewall.RethinkFirewallRuleEngine
import com.example.ui.theme.MonoTokenTextStyle

data class FirewallAlertPreviewItem(
  val packageName: String,
  val appName: String,
  val alertBadge: String,
  val reasonText: String,
  val level: HealthIndicatorLevel,
)

data class FirewallAlertsSummary(
  val isScanned: Boolean,
  val hasError: Boolean,
  val errorMessage: String? = null,
  val scannedAppsCount: Int,
  val blockedAppsCount: Int,
  val restrictedBgCount: Int,
  val tamperWarningsCount: Int,
  val cleartextRiskCount: Int,
  val activeRethinkRulesCount: Int,
  val totalAlertAppsCount: Int,
  val alertItems: List<FirewallAlertPreviewItem>,
  val indicator: HealthMetricIndicator,
)

internal fun computeFirewallAlertsSummary(
  scanResult: InstalledAppsScanResult?,
  ruleOverrides: Map<String, Map<String, Boolean>>,
): FirewallAlertsSummary {
  if (scanResult == null) {
    return FirewallAlertsSummary(
      isScanned = false,
      hasError = false,
      scannedAppsCount = 0,
      blockedAppsCount = 0,
      restrictedBgCount = 0,
      tamperWarningsCount = 0,
      cleartextRiskCount = 0,
      activeRethinkRulesCount = 0,
      totalAlertAppsCount = 0,
      alertItems = emptyList(),
      indicator =
        HealthMetricIndicator(
          level = HealthIndicatorLevel.UNVERIFIED,
          label = "BEREIT",
          icon = Icons.Filled.Shield,
          contentDescription = "Firewall-Alarme warten auf manuellen App-Scan",
        ),
    )
  }

  if (scanResult.errorMessage != null) {
    return FirewallAlertsSummary(
      isScanned = true,
      hasError = true,
      errorMessage = scanResult.errorMessage,
      scannedAppsCount = scanResult.visiblePackageCount,
      blockedAppsCount = 0,
      restrictedBgCount = 0,
      tamperWarningsCount = 0,
      cleartextRiskCount = 0,
      activeRethinkRulesCount = 0,
      totalAlertAppsCount = 0,
      alertItems = emptyList(),
      indicator =
        HealthMetricIndicator(
          level = HealthIndicatorLevel.CAUTION,
          label = "FEHLER",
          icon = Icons.Filled.GppMaybe,
          contentDescription = "App-Scan für Firewall-Alarme lokal fehlgeschlagen",
        ),
    )
  }

  var blockedCount = 0
  var restrictedBgCount = 0
  var tamperCount = 0
  var cleartextCount = 0
  var activeRulesTotal = 0
  val previewCandidates = mutableListOf<FirewallAlertPreviewItem>()

  scanResult.apps.forEach { app ->
    val posture = app.securityPosture ?: return@forEach
    val overridesForApp = ruleOverrides[app.packageName].orEmpty()
    val effectiveStates =
      RethinkFirewallRuleEngine.resolveEffectiveStates(
        rules = posture.rethinkFirewallRules,
        overrides = overridesForApp,
      )
    activeRulesTotal += effectiveStates.values.count { it }

    val blockAllActive =
      effectiveStates["rule_block_all"] == true ||
        (posture.rethinkFirewallRules.isEmpty() &&
          posture.firewallRecommendation.action == FirewallAction.BLOCK_ALL)
    val blockBgActive =
      effectiveStates["rule_block_background"] == true ||
        (posture.rethinkFirewallRules.isEmpty() &&
          posture.firewallRecommendation.action == FirewallAction.ALLOW_FOREGROUND_ONLY)
    val hasTamper = posture.hasManipulationWarnings
    val hasCleartext = posture.networkActivityProfile.usesCleartextTraffic

    if (blockAllActive) blockedCount++
    if (blockBgActive) restrictedBgCount++
    if (hasTamper) tamperCount++
    if (hasCleartext) cleartextCount++

    val itemLevel =
      when {
        blockAllActive || hasTamper -> HealthIndicatorLevel.CRITICAL
        blockBgActive || hasCleartext -> HealthIndicatorLevel.CAUTION
        else -> null
      }
    if (itemLevel != null) {
      val badge =
        when {
          blockAllActive && hasTamper -> "SPERRE + HINWEIS"
          blockAllActive -> "BLOCKIEREN"
          hasTamper -> "PRÜFHINWEIS"
          hasCleartext -> "KLARTEXT-HTTP"
          else -> "HINTERGRUND"
        }
      val reason =
        when {
          hasTamper ->
            posture.tamperSignals.firstOrNull()?.label
              ?: posture.firewallRecommendation.rethinkRuleHint
          blockAllActive -> posture.firewallRecommendation.rethinkRuleHint
          hasCleartext -> "Unverschlüsselter Datenverkehr erlaubt · DNS-Filter empfohlen"
          else -> posture.firewallRecommendation.rethinkRuleHint
        }
      previewCandidates.add(
        FirewallAlertPreviewItem(
          packageName = app.packageName,
          appName = app.appName,
          alertBadge = badge,
          reasonText = reason,
          level = itemLevel,
        )
      )
    }
  }

  val sortedAlerts =
    previewCandidates.sortedWith(
      compareByDescending<FirewallAlertPreviewItem> { it.level.rank }.thenBy { it.appName }
    )

  val indicator =
    when {
      blockedCount > 0 || tamperCount > 0 ->
        HealthMetricIndicator(
          level = HealthIndicatorLevel.CRITICAL,
          label = "WARNUNG",
          icon = Icons.Filled.WarningAmber,
          contentDescription = "Aktive Firewall-Alarme oder Prüfhinweise erkannt",
        )
      restrictedBgCount > 0 || cleartextCount > 0 ->
        HealthMetricIndicator(
          level = HealthIndicatorLevel.CAUTION,
          label = "HINWEIS",
          icon = Icons.Filled.GppMaybe,
          contentDescription = "Empfohlene Hintergrund- oder DNS-Regeln gefunden",
        )
      else ->
        HealthMetricIndicator(
          level = HealthIndicatorLevel.GOOD,
          label = "SICHER",
          icon = Icons.Filled.VerifiedUser,
          contentDescription = "Keine auffälligen Firewall-Alarme bei gescannten Apps",
        )
    }

  return FirewallAlertsSummary(
    isScanned = true,
    hasError = false,
    scannedAppsCount = scanResult.apps.size.coerceAtLeast(scanResult.visiblePackageCount),
    blockedAppsCount = blockedCount,
    restrictedBgCount = restrictedBgCount,
    tamperWarningsCount = tamperCount,
    cleartextRiskCount = cleartextCount,
    activeRethinkRulesCount = activeRulesTotal,
    totalAlertAppsCount = sortedAlerts.size,
    alertItems = sortedAlerts,
    indicator = indicator,
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FirewallAlertsDashboardCard(
  summary: FirewallAlertsSummary,
  isScanning: Boolean,
  onRunAppScan: (() -> Unit)?,
  onOpenAppPermissions: () -> Unit,
  onOpenRethinkGuide: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val (accentColor, iconBg, iconTint) =
    when (summary.indicator.level) {
      HealthIndicatorLevel.GOOD ->
        Triple(
          MaterialTheme.colorScheme.secondary,
          MaterialTheme.colorScheme.secondaryContainer,
          MaterialTheme.colorScheme.onSecondaryContainer,
        )
      HealthIndicatorLevel.CAUTION ->
        Triple(
          MaterialTheme.colorScheme.tertiary,
          MaterialTheme.colorScheme.tertiaryContainer,
          MaterialTheme.colorScheme.onTertiaryContainer,
        )
      HealthIndicatorLevel.CRITICAL ->
        Triple(
          MaterialTheme.colorScheme.error,
          MaterialTheme.colorScheme.errorContainer,
          MaterialTheme.colorScheme.onErrorContainer,
        )
      HealthIndicatorLevel.UNVERIFIED ->
        Triple(
          MaterialTheme.colorScheme.outline,
          MaterialTheme.colorScheme.surfaceContainerHighest,
          MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

  val totalDenominator = summary.scannedAppsCount.coerceAtLeast(1).toFloat()
  val criticalShareTarget =
    if (!summary.isScanned || summary.hasError) 0f
    else ((summary.blockedAppsCount + summary.tamperWarningsCount).coerceAtMost(summary.scannedAppsCount) / totalDenominator)
  val cautionShareTarget =
    if (!summary.isScanned || summary.hasError) 0f
    else ((summary.totalAlertAppsCount - summary.alertItems.count { it.level == HealthIndicatorLevel.CRITICAL })
      .coerceAtLeast(0) / totalDenominator)
  val safeShareTarget =
    if (!summary.isScanned || summary.hasError) 0f
    else (1f - (summary.totalAlertAppsCount / totalDenominator)).coerceIn(0f, 1f)

  val criticalAnim by
    animateFloatAsState(
      targetValue = criticalShareTarget.coerceIn(0f, 1f),
      animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
      label = "fw_critical_bar",
    )
  val cautionAnim by
    animateFloatAsState(
      targetValue = cautionShareTarget.coerceIn(0f, 1f),
      animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
      label = "fw_caution_bar",
    )
  val safeAnim by
    animateFloatAsState(
      targetValue = safeShareTarget.coerceIn(0f, 1f),
      animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
      label = "fw_safe_bar",
    )

  val criticalBarColor = MaterialTheme.colorScheme.error
  val cautionBarColor = MaterialTheme.colorScheme.tertiary
  val safeBarColor = MaterialTheme.colorScheme.secondary
  val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest

  Card(
    modifier = modifier.fillMaxWidth().testTag("hub_firewall_alerts_card"),
    shape = MaterialTheme.shapes.large,
    colors =
      CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    border =
      BorderStroke(
        width = 1.dp,
        color =
          if (summary.indicator.level == HealthIndicatorLevel.CRITICAL) accentColor.copy(alpha = 0.6f)
          else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
      ),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Header row
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          modifier = Modifier.weight(1f),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Surface(shape = CircleShape, color = iconBg) {
            Icon(
              imageVector = Icons.Filled.Security,
              contentDescription = null,
              tint = iconTint,
              modifier = Modifier.padding(7.dp).size(18.dp),
            )
          }
          Column {
            Text(
              text = "Firewall-Hinweise",
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.semantics { heading() },
            )
            Text(
              text =
                when {
                  !summary.isScanned -> "Wartet auf manuellen App- & Firewall-Scan"
                  summary.hasError -> summary.errorMessage ?: "Prüfung fehlgeschlagen"
                  summary.totalAlertAppsCount == 0 ->
                    "${summary.scannedAppsCount} Apps geprüft · ${summary.activeRethinkRulesCount} gewählte Vorschläge"
                  else ->
                    "${summary.totalAlertAppsCount} Hinweise in ${summary.scannedAppsCount} Apps · ${summary.activeRethinkRulesCount} Regeln"
                },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Surface(
          shape = MaterialTheme.shapes.small,
          color = iconBg,
          modifier = Modifier.testTag("hub_firewall_status_icon"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(
              imageVector = summary.indicator.icon,
              contentDescription = summary.indicator.contentDescription,
              tint = accentColor,
              modifier = Modifier.size(13.dp),
            )
            Text(
              text = summary.indicator.label,
              style = MonoTokenTextStyle,
              color = iconTint,
              maxLines = 1,
            )
          }
        }
      }

      // Segmented Firewall Alert Distribution Canvas
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(
          modifier =
            Modifier.fillMaxWidth().height(10.dp).testTag("hub_firewall_distribution_bar")
        ) {
          val radius = CornerRadius(size.height / 2f, size.height / 2f)
          drawRoundRect(color = trackColor, size = size, cornerRadius = radius)
          if (summary.isScanned && !summary.hasError && summary.scannedAppsCount > 0) {
            var xCursor = 0f
            val segments =
              listOf(
                criticalAnim to criticalBarColor,
                cautionAnim to cautionBarColor,
                safeAnim to safeBarColor,
              )
            segments.forEach { (share, segColor) ->
              val segWidth = (size.width * share).coerceAtMost(size.width - xCursor)
              if (segWidth > 2f) {
                drawRoundRect(
                  color = segColor,
                  topLeft = Offset(xCursor, 0f),
                  size = Size(width = segWidth, height = size.height),
                  cornerRadius = radius,
                )
                xCursor += segWidth
              }
            }
          }
        }

        // Breakdown counter pills
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FirewallCounterChip(
            label = "Sperren",
            value = if (summary.isScanned) summary.blockedAppsCount.toString() else "—",
            isAlert = summary.blockedAppsCount > 0,
            isCritical = true,
            testTag = "hub_firewall_metric_blocked",
          )
          FirewallCounterChip(
            label = "Hintergrund",
            value = if (summary.isScanned) summary.restrictedBgCount.toString() else "—",
            isAlert = summary.restrictedBgCount > 0,
            isCritical = false,
            testTag = "hub_firewall_metric_background",
          )
          FirewallCounterChip(
            label = "Manipulation",
            value = if (summary.isScanned) summary.tamperWarningsCount.toString() else "—",
            isAlert = summary.tamperWarningsCount > 0,
            isCritical = true,
            testTag = "hub_firewall_metric_tamper",
          )
          FirewallCounterChip(
            label = "HTTP-Klartext",
            value = if (summary.isScanned) summary.cleartextRiskCount.toString() else "—",
            isAlert = summary.cleartextRiskCount > 0,
            isCritical = false,
            testTag = "hub_firewall_metric_cleartext",
          )
        }
      }

      // Top flagged app alert preview list
      if (summary.isScanned && summary.alertItems.isNotEmpty()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          summary.alertItems.take(3).forEach { alert ->
            val badgeContainer =
              if (alert.level == HealthIndicatorLevel.CRITICAL)
                MaterialTheme.colorScheme.errorContainer
              else MaterialTheme.colorScheme.tertiaryContainer
            val badgeContent =
              if (alert.level == HealthIndicatorLevel.CRITICAL)
                MaterialTheme.colorScheme.onErrorContainer
              else MaterialTheme.colorScheme.onTertiaryContainer

            Surface(
              modifier =
                Modifier.fillMaxWidth()
                  .clip(MaterialTheme.shapes.medium)
                  .minimumInteractiveComponentSize()
                  .clickable(onClick = onOpenAppPermissions)
                  .testTag("hub_firewall_alert_item_${alert.packageName}")
                  .semantics(mergeDescendants = true) {
                    contentDescription = "${alert.appName}: ${alert.alertBadge}, ${alert.reasonText}"
                  },
              shape = MaterialTheme.shapes.medium,
              color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Box(modifier = Modifier.weight(1f)) {
                  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                      text = alert.appName,
                      style = MaterialTheme.typography.labelLarge,
                      color = MaterialTheme.colorScheme.onSurface,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                      text = alert.reasonText,
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                }
                Surface(shape = MaterialTheme.shapes.small, color = badgeContainer) {
                  Text(
                    text = alert.alertBadge,
                    style = MonoTokenTextStyle,
                    color = badgeContent,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                  )
                }
              }
            }
          }
        }
      }

      // Action buttons
      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (onRunAppScan != null) {
          Button(
            onClick = onRunAppScan,
            enabled = !isScanning,
            modifier =
              Modifier.minimumInteractiveComponentSize().testTag("hub_firewall_scan_button"),
          ) {
            if (isScanning) {
              CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text("Scan läuft …")
            } else {
              Icon(
                imageVector = Icons.Filled.Security,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(if (summary.isScanned) "Alarme aktualisieren" else "Apps & Alarme scannen")
            }
          }
        }

        FilledTonalButton(
          onClick = onOpenAppPermissions,
          modifier =
            Modifier.minimumInteractiveComponentSize().testTag("hub_firewall_open_apps_button"),
        ) {
          Text("App-Firewall öffnen")
          Spacer(modifier = Modifier.width(6.dp))
          Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
        }

        FilledTonalButton(
          onClick = onOpenRethinkGuide,
          modifier =
            Modifier.minimumInteractiveComponentSize().testTag("hub_firewall_open_rethink_button"),
        ) {
          Icon(
            imageVector = Icons.Filled.Dns,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text("Firewall-Regeln")
        }
      }
    }
  }
}

@Composable
private fun FirewallCounterChip(
  label: String,
  value: String,
  isAlert: Boolean,
  isCritical: Boolean,
  testTag: String,
) {
  val bgColor =
    when {
      isAlert && isCritical -> MaterialTheme.colorScheme.errorContainer
      isAlert -> MaterialTheme.colorScheme.tertiaryContainer
      else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
  val fgColor =
    when {
      isAlert && isCritical -> MaterialTheme.colorScheme.onErrorContainer
      isAlert -> MaterialTheme.colorScheme.onTertiaryContainer
      else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

  Surface(
    shape = MaterialTheme.shapes.small,
    color = bgColor,
    modifier = Modifier.testTag(testTag),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
      horizontalArrangement = Arrangement.spacedBy(5.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = fgColor,
      )
      Text(
        text = value,
        style = MonoTokenTextStyle,
        fontWeight = FontWeight.Bold,
        color = fgColor,
      )
    }
  }
}
