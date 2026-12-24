package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.scoring.AssessmentStatus
import com.example.devicecare.AndroidHardwareInventory
import com.example.devicecare.AndroidHardwareSensorTester
import com.example.devicecare.DiagnosticClipboardFormatter
import com.example.devicecare.HardwareCapabilityItem
import com.example.devicecare.HardwareEvidenceStatus
import com.example.devicecare.HardwareQuantitativeSummary
import com.example.devicecare.HardwareSample
import com.example.devicecare.HardwareSamplePublicationPolicy
import com.example.devicecare.HardwareSampleStatus
import com.example.devicecare.HardwareSnapshot
import com.example.ui.components.NativeCopyActionButton
import com.example.ui.components.SelectableDiagnosticContent
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Inline section of the existing user-initiated local inspection; no cloud calls or persistence. */
@Composable
fun HardwareInspectionSection(inspectionTimestamp: Long, isStale: Boolean) {
  val context = LocalContext.current
  var snapshot by remember { mutableStateOf<HardwareSnapshot?>(null) }
  var inventoryError by remember { mutableStateOf<String?>(null) }
  var showAllSensors by remember { mutableStateOf(false) }
  var showAllFeatures by remember { mutableStateOf(false) }
  var activeSensorKey by remember { mutableStateOf<String?>(null) }
  val sensorResults = remember { mutableStateMapOf<String, HardwareSample>() }
  val scope = rememberCoroutineScope()
  var inspectionEpoch by remember { mutableIntStateOf(0) }
  var activeSampleJob by remember { mutableStateOf<Job?>(null) }
  var cancelledSamplesCount by remember { mutableIntStateOf(0) }
  var showAllCapabilities by remember { mutableStateOf(false) }
  val currentInspectionAt by rememberUpdatedState(inspectionTimestamp)
  val currentIsStale by rememberUpdatedState(isStale)

  DisposableEffect(Unit) {
    onDispose {
      activeSampleJob?.cancel()
      activeSampleJob = null
    }
  }

  LaunchedEffect(inspectionTimestamp) {
    // Invalidate and cancel an unfinished opt-in sample before clearing the display.
    inspectionEpoch += 1
    if (activeSampleJob?.isActive == true) {
      cancelledSamplesCount += 1
    }
    activeSampleJob?.cancel()
    activeSampleJob = null
    snapshot = null
    inventoryError = null
    showAllSensors = false
    showAllFeatures = false
    showAllCapabilities = false
    activeSensorKey = null
    sensorResults.clear()
    try {
      snapshot = withContext(Dispatchers.IO) { AndroidHardwareInventory.collect(context) }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: RuntimeException) {
      inventoryError = "Hardwareinventur fehlgeschlagen; keine Werte erfunden."
    }
  }

  Card(
    modifier = Modifier.fillMaxWidth().testTag("hardware_inspection"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text("Hardware & Gerätefunktionen · lokal",
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.semantics { heading() })
      Text(
        "CPU, RAM, interne Datenpartition, alle von Android gemeldeten Sensoren und Systemmerkmale. "
          + "Keine Gerätekennungen, kein Export und kein Hintergrundtest. "
          + "Erkennung ist kein Funktions- oder Defektnachweis.",
        style = MaterialTheme.typography.bodySmall,
      )
      if (isStale) {
        Text("VERALTET – für aktuelle Gerätewerte die lokale Prüfung erneut starten.",
          color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
      }
      if (inventoryError != null) {
        Text(inventoryError!!, color = MaterialTheme.colorScheme.error)
      }
      val data = snapshot
      if (data == null && inventoryError == null) {
        Text("Inventur wird lokal gelesen …", style = MaterialTheme.typography.bodyMedium)
      }
      if (data != null) {
        HorizontalDivider()
        SelectableDiagnosticContent {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            data.metrics.forEach { metric ->
              Column {
                Text(metric.label, style = MaterialTheme.typography.labelMedium)
                Text(metric.value, style = MaterialTheme.typography.bodyMedium)
              }
            }
            Text(
              "CPU-Kerne sind aus App-Sicht verfügbar, nicht zwingend physische SoC-Kerne. " +
                "RAM ist Kernel-RAM; Speicher bezieht sich nur auf die interne App-Datenpartition.",
              style = MaterialTheme.typography.bodySmall,
            )
          }
        }
        NativeCopyActionButton(
          buttonText = stringResource(R.string.action_copy_hardware_report),
          clipLabel = "Lokale Hardware-Diagnose",
          provideCopyText = {
            DiagnosticClipboardFormatter.formatHardwareSnapshot(data, cancelledSamplesCount)
          },
          testTagName = "hardware_copy_button",
          isSensitive = true,
          modifier = Modifier.fillMaxWidth(),
        )
        HorizontalDivider()

        val quant = data.quantitativeSummary
        if (quant != null) {
          HardwareQuantitativeSummaryBlock(
            summary = quant,
            cancelledSamplesCount = quant.cancelledSamplesCount + cancelledSamplesCount,
          )
          HorizontalDivider()
        }

        if (data.capabilities.isNotEmpty()) {
          Text(
            text = "Gerätefähigkeiten & Hardware-Status (${data.capabilities.size})",
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { heading() },
          )
          val visibleCapabilities =
            if (showAllCapabilities) data.capabilities else data.capabilities.take(6)
          visibleCapabilities.forEach { capability ->
            HardwareCapabilityRow(item = capability)
          }
          if (data.capabilities.size > 6) {
            FilledTonalButton(
              onClick = { showAllCapabilities = !showAllCapabilities },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("hardware_expand_capabilities"),
            ) {
              Text(
                if (showAllCapabilities) "Gerätefähigkeiten kürzen"
                else "Alle ${data.capabilities.size} Gerätefähigkeiten anzeigen"
              )
            }
          }
          HorizontalDivider()
        }

        Text("Sensoren (" + (data.sensorTotal?.toString() ?: "unbekannt") + " gemeldet)",
          style = MaterialTheme.typography.titleSmall,
          modifier = Modifier.semantics { heading() })
        if (data.sensorError != null) {
          Text(data.sensorError, color = MaterialTheme.colorScheme.error)
        }
        if (data.sensorTotal != null && data.sensorTotal > data.sensors.size) {
          Text("Inventur begrenzt auf " + data.sensors.size + " Sensoren; Rest nicht geprüft.",
            style = MaterialTheme.typography.bodySmall)
        }
        if (data.sensorTotal == 0) {
          Text("Android meldet keine Sensoren.", style = MaterialTheme.typography.bodySmall)
        }
        data.sensors.take(if (showAllSensors) data.sensors.size else 12).forEachIndexed { index, sensor ->
          val key = sensor.type.toString() + "|" + sensor.name + "|" + sensor.vendor
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(sensor.name, style = MaterialTheme.typography.bodyMedium)
            Text(sensor.typeName + " · " + sensor.vendor,
              style = MaterialTheme.typography.labelSmall)
            if (sensor.canTestLocally) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                FilledTonalButton(
                  enabled = activeSensorKey == null && !isStale,
                  onClick = {
                    if (activeSensorKey == null && !isStale) {
                      val requestEpoch = inspectionEpoch
                      val requestedInspectionAt = inspectionTimestamp
                      activeSensorKey = key
                      activeSampleJob = scope.launch {
                        fun mayPublish() = HardwareSamplePublicationPolicy.isCurrent(
                          requestedEpoch = requestEpoch,
                          currentEpoch = inspectionEpoch,
                          requestedInspectionAt = requestedInspectionAt,
                          currentInspectionAt = currentInspectionAt,
                          isStale = currentIsStale,
                        )
                        try {
                          val sample = AndroidHardwareSensorTester.sample(context, sensor)
                          if (mayPublish()) sensorResults[key] = sample
                        } catch (cancelled: CancellationException) {
                          throw cancelled
                        } catch (_: RuntimeException) {
                          if (mayPublish()) {
                            sensorResults[key] = HardwareSample(
                              HardwareSampleStatus.NOT_PROVEN,
                              "Sensormessung fehlgeschlagen; keine Werte erfunden.",
                            )
                          }
                        } finally {
                          // A superseded request must not clear a newer request's UI state.
                          if (requestEpoch == inspectionEpoch) {
                            activeSensorKey = null
                            activeSampleJob = null
                          }
                        }
                      }
                    }
                  },
                  modifier = Modifier.minimumInteractiveComponentSize().testTag("hardware_test_sensor_" + index),
                ) {
                  Text(if (activeSensorKey == key) "Messung läuft …" else "Sensor einmal messen")
                }
              }
              Text("Nur nach Antippen; höchstens 3 Sekunden, normale Abtastrate.",
                style = MaterialTheme.typography.labelSmall)
            } else {
              Text("Automatischer Test nicht freigegeben (Berechtigung, Privatsphäre oder Sensortyp).",
                style = MaterialTheme.typography.labelSmall)
            }
            val observation = sensorResults[key]
            if (observation != null) {
              Text(observation.status.name + " · " + observation.message,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            } else {
              Text("Noch nicht getestet · Funktion unbestätigt.",
                style = MaterialTheme.typography.labelSmall)
            }
          }
          HorizontalDivider()
        }
        if (data.sensors.size > 12) {
          FilledTonalButton(
            onClick = { showAllSensors = !showAllSensors },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("hardware_expand_sensors"),
          ) { Text(if (showAllSensors) "Sensorliste kürzen" else "Alle Sensoren anzeigen") }
        }

        Text("Weitere Gerätefunktionen (" + (data.featureTotal?.toString() ?: "unbekannt") + " Einträge)",
          style = MaterialTheme.typography.titleSmall,
          modifier = Modifier.semantics { heading() })
        if (data.featureError != null) {
          Text(data.featureError, color = MaterialTheme.colorScheme.error)
        }
        if (data.featureTotal != null && data.featureTotal > data.features.size) {
          Text("Systemmerkmal-Liste auf " + data.features.size + " Einträge begrenzt.",
            style = MaterialTheme.typography.bodySmall)
        }
        data.features.take(if (showAllFeatures) data.features.size else 12).forEach { feature ->
          Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(feature.label + ": " + if (feature.present) "ERKANNT" else "NICHT GEMELDET",
              style = MaterialTheme.typography.bodyMedium)
            if (feature.present) {
              Text("Testoption: " + feature.testHint + " · bis zum echten Nutzertest unbestätigt.",
                style = MaterialTheme.typography.bodySmall)
            }
          }
        }
        if (data.features.size > 12) {
          FilledTonalButton(
            onClick = { showAllFeatures = !showAllFeatures },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("hardware_expand_features"),
          ) { Text(if (showAllFeatures) "Funktionsliste kürzen" else "Alle Funktionen anzeigen") }
        }
        Text("Ein empfangenes Sensorereignis beweist weder korrekte Kalibrierung noch "
          + "ausfallsichere Hardware. Kamera, Mikrofon, Standort, Biometrie und "
          + "andere geschützte Funktionen werden nicht automatisch aktiviert.",
          style = MaterialTheme.typography.bodySmall)
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HardwareQuantitativeSummaryBlock(
  summary: HardwareQuantitativeSummary,
  cancelledSamplesCount: Int,
) {
  val heapMiB = String.format(Locale.GERMANY, "%.1f MiB", summary.appHeapUsedBytes / (1024.0 * 1024.0))
  val sensorCovPct = (summary.keySensorCoverageFraction * 100.0).toInt()
  val unknownPct = (summary.unknownOrNotProvenRatio * 100.0).toInt()
  val scoringText =
    when (summary.scoringAssessment.status) {
      AssessmentStatus.ASSESSED ->
        "ASSESSED · ${summary.scoringAssessment.score ?: 0}/100 (Abdeckung ${(summary.scoringAssessment.coverage * 100).toInt()}%)"
      AssessmentStatus.NOT_ASSESSABLE ->
        "NOT_ASSESSABLE · fehlende Signale: ${summary.scoringAssessment.missingSignals.joinToString(", ")}"
    }

  SelectableDiagnosticContent {
    Column(
      modifier = Modifier.fillMaxWidth().testTag("hardware_quant_summary"),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(
        text = "Quantitative Auswertung & Modell-Korrelation",
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.semantics { heading() },
      )
      Text(
        text = "Korrelation über DeviceScoringDispatcher (${summary.scoringAssessment.modelId} v${summary.scoringAssessment.modelVersion}): $scoringText",
        style = MaterialTheme.typography.bodySmall,
      )
      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        QuantMetricChip("Dauer", "${summary.measurementDurationMs} ms · MESSWERT")
        QuantMetricChip("Prozess-CPU", "${summary.processCpuTimeMs} ms · MESSWERT")
        QuantMetricChip("App-Heap", "$heapMiB · MESSWERT")
        QuantMetricChip(
          "Fähigkeiten",
          "${summary.availableCapabilitiesCount}/${summary.totalCapabilitiesCount} bestätigt · ABGELEITET",
        )
        QuantMetricChip(
          "Kernsensoren",
          "${summary.keySensorPresentCount}/${summary.keySensorTotalCount} ($sensorCovPct%) · ABGELEITET",
        )
        QuantMetricChip("Unbekannt/Offen", "$unknownPct% · ABGELEITET")
        QuantMetricChip("Thermik", summary.thermalStatusText)
        QuantMetricChip("Fehler / Abbrüche", "${summary.errorCount} / $cancelledSamplesCount")
      }
    }
  }
}

@Composable
private fun QuantMetricChip(label: String, value: String) {
  Surface(
    shape = MaterialTheme.shapes.small,
    color = MaterialTheme.colorScheme.surfaceContainer,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
      Text(text = label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      Text(text = value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
  }
}

@Composable
private fun HardwareCapabilityRow(item: HardwareCapabilityItem) {
  val (icon, tint, container) = statusVisuals(item.status)
  Surface(
    shape = MaterialTheme.shapes.medium,
    color = container,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth().testTag("hardware_capability_${item.id}"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = icon,
          contentDescription = item.status.labelDe,
          tint = tint,
          modifier = Modifier.size(18.dp),
        )
        Text(
          text = item.label,
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
      SelectableDiagnosticContent {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
            text = "[${item.status.badgeText}] · ${item.provenance.labelDe} · ${item.category}",
            style = MaterialTheme.typography.labelSmall,
            color = tint,
          )
          Text(
            text = item.valueText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = item.detailNote,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
private fun statusVisuals(status: HardwareEvidenceStatus): Triple<ImageVector, Color, Color> =
  when (status) {
    HardwareEvidenceStatus.VERIFIED ->
      Triple(
        Icons.Filled.CheckCircle,
        MaterialTheme.colorScheme.secondary,
        MaterialTheme.colorScheme.surfaceContainer,
      )
    HardwareEvidenceStatus.FAIL,
    HardwareEvidenceStatus.ERROR ->
      Triple(
        Icons.Filled.ErrorOutline,
        MaterialTheme.colorScheme.error,
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
      )
    HardwareEvidenceStatus.PERMISSION_DENIED ->
      Triple(
        Icons.Filled.Lock,
        MaterialTheme.colorScheme.tertiary,
        MaterialTheme.colorScheme.surfaceContainer,
      )
    HardwareEvidenceStatus.NOT_SUPPORTED ->
      Triple(
        Icons.Filled.RemoveCircleOutline,
        MaterialTheme.colorScheme.onSurfaceVariant,
        MaterialTheme.colorScheme.surfaceContainerLow,
      )
    HardwareEvidenceStatus.UNKNOWN,
    HardwareEvidenceStatus.NOT_PROVEN ->
      Triple(
        Icons.AutoMirrored.Filled.HelpOutline,
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.surfaceContainer,
      )
  }
