package com.example.devicecare

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.ui.components.StorageCacheAnalysisCard
import com.example.ui.theme.FormwerkTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OwnAppStorageCacheAnalyzerTest {

  @get:Rule val rule = createComposeRule()

  @Test
  fun analyzeFindsOwnAppCacheAndLargeFilesAndClearsOnlySandboxCaches() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val cacheJunkDir = File(context.cacheDir, "temp_thumbnails").apply { mkdirs() }
    val cacheFile = File(cacheJunkDir, "preview.bin").apply { writeBytes(ByteArray(320 * 1024) { 7 }) }
    val largeUserDir = File(context.filesDir, "exports").apply { mkdirs() }
    val largeUserFile = File(largeUserDir, "report_backup.bin").apply {
      writeBytes(ByteArray(300 * 1024) { 3 })
    }
    val protectedDatastoreDir = File(context.filesDir, "datastore").apply { mkdirs() }
    val datastoreFile = File(protectedDatastoreDir, "prefs.preferences_pb").apply {
      writeBytes(ByteArray(300 * 1024) { 1 })
    }

    try {
      val result = OwnAppStorageCacheAnalyzer.analyze(context)
      assertTrue(result.errorMessage == null)
      assertTrue(result.totalReclaimableCacheBytes >= 320L * 1024L)
      assertTrue(result.totalLargeFilesBytes >= 300L * 1024L)

      val internalCacheItem = result.items.firstOrNull { it.id == "scope_internal_cache" }
      assertTrue(internalCacheItem != null && internalCacheItem.isClearableCache)

      val largeFileItem = result.items.firstOrNull { it.displayName == "report_backup.bin" }
      assertTrue(largeFileItem != null && !largeFileItem.isClearableCache)

      // DataStore preferences directory must never be exposed or touched
      assertFalse(result.items.any { it.displayName == "prefs.preferences_pb" })

      // Negative check: non-cache LARGE_APP_FILE cannot be cleared
      val blockedLargeFile = OwnAppStorageCacheAnalyzer.clearCacheItem(context, largeFileItem!!)
      assertFalse(blockedLargeFile.cleared)
      assertTrue(largeUserFile.exists())

      // Negative check: path traversal outside cache roots is rejected fail-closed
      val traversalItem =
        internalCacheItem!!.copy(
          id = "malicious_traversal",
          targetPath = File(context.cacheDir, "../files/exports/report_backup.bin").path,
        )
      val blockedTraversal = OwnAppStorageCacheAnalyzer.clearCacheItem(context, traversalItem)
      assertFalse(blockedTraversal.cleared)
      assertTrue(largeUserFile.exists())

      // Positive check: valid own-app cache item is cleared and sandbox dir stays intact
      val clearedOutcome = OwnAppStorageCacheAnalyzer.clearCacheItem(context, internalCacheItem)
      assertTrue(clearedOutcome.cleared)
      assertTrue(clearedOutcome.freedBytes >= 320L * 1024L)
      assertFalse(cacheFile.exists())
      assertTrue(context.cacheDir.exists())
    } finally {
      cacheJunkDir.deleteRecursively()
      largeUserDir.deleteRecursively()
      protectedDatastoreDir.deleteRecursively()
    }
  }

  @Test
  fun symlinkOutsideCacheIsNotTraversed() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val target = File(context.filesDir, "cleaner_protected.bin").apply { writeText("keep") }
    val dir = File(context.cacheDir, "cleaner_link_test").apply { mkdirs() }
    val link = File(dir, "outside")
    try {
      java.nio.file.Files.createSymbolicLink(link.toPath(), target.toPath())
      val root = OwnAppStorageCacheAnalyzer.analyze(context).items.first { it.id == "scope_internal_cache" }
      val result = OwnAppStorageCacheAnalyzer.clearCacheItem(context, root.copy(targetPath = dir.path))
      assertFalse(result.cleared)
      assertTrue(target.exists())
      assertEquals("keep", target.readText())
    } finally {
      link.delete()
      dir.delete()
      target.delete()
    }
  }

  @Test
  fun storageCacheAnalysisCardRendersItemsWithClearCacheButtons() {
    val cacheItem =
      StorageCacheItem(
        id = "scope_internal_cache",
        displayName = "Interner App-Cache",
        category = StorageItemCategory.INTERNAL_CACHE,
        pathScopeLabel = "app/cache",
        sizeBytes = 512L * 1024L,
        fileCount = 4,
        lastModifiedMillis = 1_700_000_000_000L,
        isClearableCache = true,
        targetPath = "/data/user/0/com.example/cache",
      )
    val emptyCacheItem =
      StorageCacheItem(
        id = "scope_code_cache",
        displayName = "Kompilierter Code-Cache",
        category = StorageItemCategory.CODE_CACHE,
        pathScopeLabel = "app/code_cache",
        sizeBytes = 0L,
        fileCount = 0,
        lastModifiedMillis = 1_700_000_000_000L,
        isClearableCache = true,
        targetPath = "/data/user/0/com.example/code_cache",
      )

    var clearedId: String? = null
    rule.setContent {
      FormwerkTheme {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
          StorageCacheAnalysisCard(
            analysisResult =
              StorageCacheAnalysisResult(
                scannedAtMillis = 1_700_000_000_000L,
                items = listOf(cacheItem, emptyCacheItem),
                totalReclaimableCacheBytes = 512L * 1024L,
                totalLargeFilesBytes = 0L,
              ),
            isScanning = false,
            clearingItemId = null,
            onStartStorageScan = {},
            onClearCacheItem = { clearedId = it.id },
            onOpenSystemStorageSettings = {},
          )
        }
      }
    }
    rule.waitForIdle()

    rule.onNodeWithTag("storage_cache_items_list").assertExists()
    rule.onNodeWithText("Interner App-Cache").assertExists()
    rule.onNodeWithTag("clear_cache_button_scope_internal_cache")
      .performScrollTo()
      .assertIsEnabled()
      .performClick()
    assertEquals(null, clearedId)
    rule.onNodeWithText("Abbrechen").performClick()
    assertEquals(null, clearedId)
    rule.onNodeWithTag("clear_cache_button_scope_internal_cache").performClick()
    rule.onNodeWithText("Löschen").performClick()
    assertEquals("scope_internal_cache", clearedId)

    rule.onNodeWithTag("clear_cache_button_scope_code_cache")
      .performScrollTo()
      .assertIsNotEnabled()
  }
}
