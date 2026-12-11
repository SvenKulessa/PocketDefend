package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import android.app.ActivityManager
import android.content.Context
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.devicecare.OwnAppStorageCacheAnalyzer
import com.example.devicecare.StorageCacheAnalysisResult
import com.example.devicecare.StorageCacheItem
import com.example.devicecare.StorageItemCategory
import com.example.ui.theme.MonoTokenTextStyle

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StorageCacheAnalysisCard(
  analysisResult: StorageCacheAnalysisResult?,
  isScanning: Boolean,
  clearingItemId: String?,
  onStartStorageScan: () -> Unit,
  onClearCacheItem: (StorageCacheItem) -> Unit,
  onOpenSystemStorageSettings: () -> Unit,
  modifier: Modifier = Modifier,
  onReleaseDiagnosticMemory: (() -> Boolean)? = null,
) {
  val context = LocalContext.current
  var memoryReport by remember { mutableStateOf<String?>(null) }
  var pendingCache by remember { mutableStateOf<StorageCacheItem?>(null) }
  pendingCache?.let { item ->
    AlertDialog(
      onDismissRequest = { pendingCache = null },
      title = { Text("Eigenen Cache löschen?") },
      text = { Text("${item.displayName}: temporäre Dateien werden dauerhaft entfernt. Offene Exporte können betroffen sein.") },
      confirmButton = {
        Button(onClick = { pendingCache = null; onClearCacheItem(item) },
          enabled = !isScanning && clearingItemId == null) { Text("Löschen") }
      },
      dismissButton = { OutlinedButton(onClick = { pendingCache = null }) { Text("Abbrechen") } },
    )
  }
  Card(
    modifier = modifier.fillMaxWidth().testTag("storage_cache_analysis_card"),
    shape = MaterialTheme.shapes.large,
    colors =
      CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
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
          Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
          ) {
            Icon(
              imageVector = Icons.Filled.CleaningServices,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.padding(8.dp).size(20.dp),
            )
          }
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Junk Cleaner · Speicher & Cache",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.semantics { heading() },
            )
            Text(
              text =
                "Findet löschbaren Sandbox-Cache und größere eigene App-Dateien (keine Dritt-App-Eingriffe).",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      if (onReleaseDiagnosticMemory != null) {
        Text("RAM Cleaner", style = MaterialTheme.typography.titleMedium,
          modifier = Modifier.semantics { heading() })
        Text("Gibt eigene temporäre Diagnose-Referenzen frei. Android verwaltet den System-RAM; keine fremden Prozesse werden beendet.",
          style = MaterialTheme.typography.bodySmall)
        OutlinedButton(
          onClick = {
            val before = readAvailableRam(context)
            val released = onReleaseDiagnosticMemory()
            val after = readAvailableRam(context)
            memoryReport = if (!released) "Diagnose läuft. Bitte später erneut versuchen."
              else "Eigene Diagnose-Referenzen zurückgesetzt. RAM verfügbar: ${before ?: "nicht messbar"} → ${after ?: "nicht messbar"}. Kein garantierter Freigabewert."
          },
          enabled = !isScanning && clearingItemId == null,
          modifier = Modifier.testTag("ram_cleaner_button"),
        ) { Text("RAM entlasten") }
        memoryReport?.let { Text(it, style = MaterialTheme.typography.bodySmall,
          modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        HorizontalDivider()
      }

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Button(
          onClick = onStartStorageScan,
          enabled = !isScanning && clearingItemId == null,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("storage_cache_scan_button"),
        ) {
          if (isScanning) {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.onPrimary,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Analyse läuft …")
          } else {
            Icon(Icons.Filled.Storage, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Speicher & Cache prüfen")
          }
        }

        OutlinedButton(
          onClick = onOpenSystemStorageSettings,
          modifier =
            Modifier.minimumInteractiveComponentSize().testTag("open_system_storage_settings_button"),
        ) {
          Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Android-Speicher öffnen")
        }
      }

      if (analysisResult == null) {
        Surface(
          modifier = Modifier.fillMaxWidth().testTag("storage_cache_idle_state"),
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
        ) {
          Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Outlined.FolderOpen,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
            )
            Text(
              text =
                "Prüft nach Antippen nur die eigenen App-Verzeichnisse (cacheDir, codeCacheDir, externalCacheDir, filesDir). Dritt-App-Caches werden aus Sicherheitsgründen nie verändert.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      } else if (analysisResult.errorMessage != null) {
        Surface(
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.errorContainer,
        ) {
          Text(
            text = analysisResult.errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.fillMaxWidth().padding(12.dp),
          )
        }
      } else {
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        ) {
          Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.secondaryContainer,
          ) {
            Text(
              text =
                "Löschbarer Cache: ${
                  OwnAppStorageCacheAnalyzer.formatByteSize(
                    analysisResult.totalReclaimableCacheBytes
                  )
                }",
              style = MonoTokenTextStyle,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
          Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
          ) {
            Text(
              text =
                "Große App-Dateien: ${
                  OwnAppStorageCacheAnalyzer.formatByteSize(analysisResult.totalLargeFilesBytes)
                }",
              style = MonoTokenTextStyle,
              color = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
        }

        if (!analysisResult.lastClearedItemLabel.isNullOrBlank()) {
          Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.fillMaxWidth().testTag("storage_cache_feedback_banner"),
          ) {
            Text(
              text = analysisResult.lastClearedItemLabel,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
          }
        }

        Column(
          modifier = Modifier.fillMaxWidth().testTag("storage_cache_items_list"),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          analysisResult.items.forEachIndexed { index, item ->
            if (index > 0) {
              HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
            StorageCacheItemRow(
              item = item,
              isClearing = clearingItemId == item.id,
              onClearClick = { if (!isScanning && clearingItemId == null) pendingCache = item },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun StorageCacheItemRow(
  item: StorageCacheItem,
  isClearing: Boolean,
  onClearClick: () -> Unit,
) {
  Row(
    modifier =
      Modifier.fillMaxWidth()
        .padding(vertical = 4.dp)
        .testTag("storage_cache_item_${item.id}"),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
      Text(
        text = item.displayName,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = "${item.category.label} · ${item.formattedSize()} · ${item.fileCount} Dateien",
        style = MonoTokenTextStyle,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = item.pathScopeLabel,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }

    if (item.isClearableCache) {
      FilledTonalButton(
        onClick = onClearClick,
        enabled = !isClearing && item.sizeBytes > 0L,
        modifier =
          Modifier.minimumInteractiveComponentSize()
            .testTag("clear_cache_button_${item.id}"),
      ) {
        Icon(
          imageVector = Icons.Filled.DeleteSweep,
          contentDescription = "Cache leeren für ${item.displayName}",
          modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text =
            when {
              isClearing -> "Leert …"
              item.sizeBytes == 0L -> "Leer"
              else -> "Cache leeren"
            },
          maxLines = 1,
        )
      }
    } else {
      Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
      ) {
        Text(
          text =
            if (item.category == StorageItemCategory.LARGE_APP_FILE) "Geschützt"
            else "Nur Lesen",
          style = MonoTokenTextStyle,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
        )
      }
    }
  }
}

private fun readAvailableRam(context: Context): String? = runCatching {
  val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
  val info = ActivityManager.MemoryInfo()
  manager.getMemoryInfo(info)
  OwnAppStorageCacheAnalyzer.formatByteSize(info.availMem)
}.getOrNull()
