package com.example.devicecare

import android.content.Context
import java.io.File
import java.util.Locale

enum class StorageItemCategory(val label: String) {
  INTERNAL_CACHE("Interner Cache"),
  CODE_CACHE("Code-Cache"),
  EXTERNAL_CACHE("Externer Cache"),
  LARGE_APP_FILE("Große App-Datei"),
}

data class StorageCacheItem(
  val id: String,
  val displayName: String,
  val category: StorageItemCategory,
  val pathScopeLabel: String,
  val sizeBytes: Long,
  val fileCount: Int,
  val lastModifiedMillis: Long,
  val isClearableCache: Boolean,
  val targetPath: String,
) {
  fun formattedSize(): String = OwnAppStorageCacheAnalyzer.formatByteSize(sizeBytes)
}

data class StorageCacheAnalysisResult(
  val scannedAtMillis: Long,
  val items: List<StorageCacheItem>,
  val totalReclaimableCacheBytes: Long,
  val totalLargeFilesBytes: Long,
  val lastClearedItemLabel: String? = null,
  val errorMessage: String? = null,
)

data class StorageClearOutcome(
  val cleared: Boolean,
  val freedBytes: Long,
  val message: String,
)

/**
 * Analysiert ausschließlich die eigenen App-Sandbox-Verzeichnisse (cacheDir, codeCacheDir,
 * externalCacheDir und große eigene Dateien in filesDir unter Ausschluss von datastore/).
 * Keine Berechtigung zum Zugriff auf Dritt-App-Caches oder fremde Ordner (AGENTS.md / Play-konform).
 */
object OwnAppStorageCacheAnalyzer {
  private const val MAX_SCAN_DEPTH = 6
  private const val MAX_VISITED_FILES = 1_500
  const val DEFAULT_LARGE_FILE_THRESHOLD_BYTES = 256L * 1024L // 256 KiB

  fun analyze(
    context: Context,
    nowMillis: Long = System.currentTimeMillis(),
    largeFileThresholdBytes: Long = DEFAULT_LARGE_FILE_THRESHOLD_BYTES,
  ): StorageCacheAnalysisResult {
    return try {
      val items = mutableListOf<StorageCacheItem>()

      context.cacheDir?.let { dir ->
        items += inspectCacheRoot(
          id = "scope_internal_cache",
          displayName = "Interner App-Cache",
          category = StorageItemCategory.INTERNAL_CACHE,
          pathScopeLabel = "app/cache",
          rootDir = dir,
        )
        items += inspectLargeCacheEntries(
          prefix = "cache_entry",
          category = StorageItemCategory.INTERNAL_CACHE,
          pathScopeLabel = "app/cache",
          rootDir = dir,
          thresholdBytes = largeFileThresholdBytes,
        )
      }

      context.codeCacheDir?.let { dir ->
        items += inspectCacheRoot(
          id = "scope_code_cache",
          displayName = "Kompilierter Code-Cache",
          category = StorageItemCategory.CODE_CACHE,
          pathScopeLabel = "app/code_cache",
          rootDir = dir,
        )
      }

      context.externalCacheDir?.let { dir ->
        items += inspectCacheRoot(
          id = "scope_external_cache",
          displayName = "Externer Sandbox-Cache",
          category = StorageItemCategory.EXTERNAL_CACHE,
          pathScopeLabel = "app/external_cache",
          rootDir = dir,
        )
      }

      context.filesDir?.let { filesRoot ->
        items += inspectLargeOwnFiles(
          filesRoot = filesRoot,
          thresholdBytes = largeFileThresholdBytes,
        )
      }

      val distinctItems =
        items
          .distinctBy { it.id }
          .sortedWith(
            compareByDescending<StorageCacheItem> { it.isClearableCache }
              .thenByDescending { it.sizeBytes }
              .thenBy { it.displayName }
          )

      val reclaimableBytes =
        distinctItems
          .filter {
            it.id in setOf("scope_internal_cache", "scope_code_cache", "scope_external_cache")
          }
          .sumOf { it.sizeBytes }
      val largeFilesBytes =
        distinctItems
          .filter { it.category == StorageItemCategory.LARGE_APP_FILE }
          .sumOf { it.sizeBytes }

      StorageCacheAnalysisResult(
        scannedAtMillis = nowMillis,
        items = distinctItems,
        totalReclaimableCacheBytes = reclaimableBytes,
        totalLargeFilesBytes = largeFilesBytes,
      )
    } catch (_: RuntimeException) {
      StorageCacheAnalysisResult(
        scannedAtMillis = nowMillis,
        items = emptyList(),
        totalReclaimableCacheBytes = 0L,
        totalLargeFilesBytes = 0L,
        errorMessage = "Eigener App-Speicher konnte lokal nicht analysiert werden.",
      )
    }
  }

  /**
   * Löscht ausschließlich verifizierte Cache-Einträge innerhalb der eigenen Sandbox-Cache-Ordner.
   * Pfadtraversale oder Nicht-Cache-Pfade werden fail-closed blockiert.
   */
  fun clearCacheItem(context: Context, item: StorageCacheItem): StorageClearOutcome {
    if (!item.isClearableCache) {
      return StorageClearOutcome(
        cleared = false,
        freedBytes = 0L,
        message = "${item.displayName} ist kein löschbarer App-Cache und bleibt geschützt.",
      )
    }
    val allowedRoots = allowedCacheRoots(context)
    val targetFile = File(item.targetPath)
    if (!isWithinAllowedCacheRoots(targetFile, allowedRoots)) {
      return StorageClearOutcome(
        cleared = false,
        freedBytes = 0L,
        message = "Sicherheitsprüfung blockiert: Pfad liegt außerhalb des eigenen App-Caches.",
      )
    }
    if (!targetFile.exists()) {
      return StorageClearOutcome(
        cleared = true,
        freedBytes = 0L,
        message = "${item.displayName} war bereits leer.",
      )
    }

    val canonicalTarget = targetFile.canonicalFile
    val isCacheRootItself = allowedRoots.any { it == canonicalTarget }
    if (canonicalTarget != File(targetFile.parentFile?.canonicalFile, targetFile.name)) {
      return StorageClearOutcome(false, 0L, "Symbolischer Link blockiert.")
    }
    val (deletedAll, freed) = deleteBounded(canonicalTarget, isCacheRootItself)
    return if (deletedAll) {
      StorageClearOutcome(
        cleared = true,
        freedBytes = freed,
        message = "${item.displayName} geleert (${formatByteSize(freed)} gelöschte Dateigröße).",
      )
    } else {
      StorageClearOutcome(
        cleared = false,
        freedBytes = freed,
        message = "${item.displayName} nicht vollständig geleert (${formatByteSize(freed)} gelöschte Dateigröße).",
      )
    }
  }

  internal fun allowedCacheRoots(context: Context): List<File> =
    listOfNotNull(context.cacheDir, context.codeCacheDir, context.externalCacheDir)
      .mapNotNull { runCatching { it.canonicalFile }.getOrNull() }

  internal fun isWithinAllowedCacheRoots(target: File, allowedRoots: List<File>): Boolean {
    val canonicalTarget = runCatching { target.canonicalFile }.getOrNull() ?: return false
    val targetPath = canonicalTarget.path
    return allowedRoots.any { root ->
      val rootPath = root.path
      targetPath == rootPath || targetPath.startsWith("$rootPath${File.separator}")
    }
  }

  private fun inspectCacheRoot(
    id: String,
    displayName: String,
    category: StorageItemCategory,
    pathScopeLabel: String,
    rootDir: File,
  ): StorageCacheItem {
    val stats = measureDirectory(rootDir)
    return StorageCacheItem(
      id = id,
      displayName = displayName,
      category = category,
      pathScopeLabel = pathScopeLabel,
      sizeBytes = stats.bytes,
      fileCount = stats.fileCount,
      lastModifiedMillis = rootDir.lastModified(),
      isClearableCache = true,
      targetPath = rootDir.absolutePath,
    )
  }

  private fun inspectLargeCacheEntries(
    prefix: String,
    category: StorageItemCategory,
    pathScopeLabel: String,
    rootDir: File,
    thresholdBytes: Long,
  ): List<StorageCacheItem> {
    if (!rootDir.exists() || !rootDir.isDirectory) return emptyList()
    return rootDir.listFiles().orEmpty()
      .mapNotNull { child ->
        if (child.canonicalFile != File(rootDir.canonicalFile, child.name)) return@mapNotNull null
        val stats = measureDirectory(child)
        if (stats.bytes < thresholdBytes) return@mapNotNull null
        StorageCacheItem(
          id = "${prefix}_${child.name.hashCode()}",
          displayName = child.name,
          category = category,
          pathScopeLabel = "$pathScopeLabel/${child.name}",
          sizeBytes = stats.bytes,
          fileCount = stats.fileCount,
          lastModifiedMillis = child.lastModified(),
          isClearableCache = true,
          targetPath = child.absolutePath,
        )
      }
      .take(10)
  }

  private fun inspectLargeOwnFiles(
    filesRoot: File,
    thresholdBytes: Long,
  ): List<StorageCacheItem> {
    if (!filesRoot.exists() || !filesRoot.isDirectory) return emptyList()
    val collected = mutableListOf<StorageCacheItem>()
    var visited = 0

    fun walk(dir: File, depth: Int) {
      if (depth > MAX_SCAN_DEPTH || visited >= MAX_VISITED_FILES) return
      val children = dir.listFiles().orEmpty()
      for (child in children) {
        if (visited >= MAX_VISITED_FILES) break
        visited += 1
        if (child.canonicalFile != File(dir.canonicalFile, child.name)) continue
        // Protect Preferences DataStore and system-internal app databases
        if (child.isDirectory && (child.name == "datastore" || child.name == "app_webview")) {
          continue
        }
        if (child.isDirectory) {
          walk(child, depth + 1)
        } else {
          val len = child.length().coerceAtLeast(0L)
          if (len >= thresholdBytes) {
            val rel = runCatching { child.relativeTo(filesRoot).path }.getOrDefault(child.name)
            collected +=
              StorageCacheItem(
                id = "large_file_${rel.hashCode()}",
                displayName = child.name,
                category = StorageItemCategory.LARGE_APP_FILE,
                pathScopeLabel = "app/files/$rel",
                sizeBytes = len,
                fileCount = 1,
                lastModifiedMillis = child.lastModified(),
                isClearableCache = false,
                targetPath = child.absolutePath,
              )
          }
        }
      }
    }

    walk(filesRoot, 0)
    return collected.sortedByDescending { it.sizeBytes }.take(12)
  }

  private data class DirStats(val bytes: Long, val fileCount: Int)

  private fun measureDirectory(file: File): DirStats {
    if (!file.exists()) return DirStats(0L, 0)
    if (file.isFile) return DirStats(file.length().coerceAtLeast(0L), 1)
    var totalBytes = 0L
    var totalFiles = 0
    var visited = 0

    fun recurse(current: File, depth: Int) {
      if (depth > MAX_SCAN_DEPTH || visited >= MAX_VISITED_FILES) return
      for (child in current.listFiles().orEmpty()) {
        if (visited >= MAX_VISITED_FILES) break
        visited += 1
        if (child.canonicalFile != File(current.canonicalFile, child.name)) continue
        if (child.isFile) {
          totalBytes += child.length().coerceAtLeast(0L)
          totalFiles += 1
        } else if (child.isDirectory) {
          recurse(child, depth + 1)
        }
      }
    }

    recurse(file, 0)
    return DirStats(totalBytes, totalFiles)
  }

  private fun deleteBounded(target: File, keepRoot: Boolean): Pair<Boolean, Long> {
    var visited = 0
    var bytes = 0L
    fun walk(file: File, depth: Int, keep: Boolean): Boolean {
      if (++visited > MAX_VISITED_FILES || depth > MAX_SCAN_DEPTH) return false
      if (file.canonicalFile != file.absoluteFile) return false
      if (!file.exists()) return true
      if (file.isFile) {
        if (keep) return false
        val length = file.length().coerceAtLeast(0L)
        if (!file.delete()) return false
        bytes += length
        return true
      }
      if (!file.isDirectory) return false
      val children = file.listFiles() ?: return false
      var complete = true
      for (child in children) {
        if (visited >= MAX_VISITED_FILES) { complete = false; break }
        if (!walk(child, depth + 1, false)) complete = false
      }
      return if (keep) complete else complete && file.delete()
    }
    return walk(target, 0, keepRoot) to bytes
  }

  fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
      bytes >= gb -> String.format(Locale.GERMAN, "%.2f GiB", bytes / gb)
      bytes >= mb -> String.format(Locale.GERMAN, "%.1f MiB", bytes / mb)
      bytes >= kb -> String.format(Locale.GERMAN, "%.0f KiB", bytes / kb)
      else -> "$bytes B"
    }
  }
}
