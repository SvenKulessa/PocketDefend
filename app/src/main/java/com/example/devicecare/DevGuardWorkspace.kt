package com.example.devicecare

import android.content.ContentResolver
import android.net.Uri
import android.os.CancellationSignal
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class DevGuardReport(
    val entries: Int, val protectedEntries: Int, val directories: Int,
    val eligibleFiles: Int, val hashed: Int, val bytes: Int,
    val skipped: Int, val complete: Boolean, val aggregate: String?,
)

/** Flat local SAF inventory; no write, persistent grant, filename output or cloud provider. */
internal object DevGuardWorkspace {
    private const val AUTHORITY = "com.android.externalstorage.documents"
    private val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
        Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED)
    private data class Row(val id: String, val name: String, val mime: String, val size: Long, val modified: Long)
    private fun row(cursor: android.database.Cursor): Row = Row(
        cursor.getString(0) ?: "", cursor.getString(1) ?: "", cursor.getString(2) ?: "",
        if (cursor.isNull(3)) -1 else cursor.getLong(3),
        if (cursor.isNull(4)) -1 else cursor.getLong(4),
    )

    suspend fun scan(resolver: ContentResolver, tree: Uri, hashContents: Boolean): DevGuardReport {
        require(tree.scheme == "content" && tree.authority == AUTHORITY && DocumentsContract.isTreeUri(tree))
        val parent = DocumentsContract.getTreeDocumentId(tree)
        require(DevGuardPolicy.workspaceIdAllowed(parent))
        val context = currentCoroutineContext()
        val deadline = SystemClock.elapsedRealtime() + 15_000
        fun check() {
            context.ensureActive()
            check(SystemClock.elapsedRealtime() < deadline) { "TIME_LIMIT" }
        }
        val signal = CancellationSignal()
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
        val rows = mutableListOf<Row>()
        var complete = true
        var entries = 0
        var protectedEntries = 0
        var dirs = 0
        var eligible = 0
        var skipped = 0
        var bytes = 0
        val hashes = mutableListOf<ByteArray>()
        val seen = mutableSetOf<String>()
        check()
        requireNotNull(resolver.query(children, columns, null, null, null, signal)).use { cursor ->
            while (cursor.moveToNext()) {
                check()
                if (entries == DevGuardPolicy.MAX_ENTRIES) { complete = false; break }
                entries++
                val item = row(cursor)
                if (DevGuardPolicy.protectedName(item.name)) { protectedEntries++; continue }
                if (!DevGuardPolicy.directChild(parent, item.id, item.name) || !seen.add(item.id)) {
                    skipped++; complete = false; continue
                }
                if (item.mime == Document.MIME_TYPE_DIR) { dirs++; continue }
                if (!DevGuardPolicy.eligible(item.name) || item.size !in 0..DevGuardPolicy.MAX_FILE_BYTES.toLong()
                    || item.modified <= 0 || item.mime.isBlank()) { skipped++; continue }
                eligible++
                rows.add(item)
            }
        }
        if (hashContents) {
            for (item in rows.sortedBy { it.id }) {
                check()
                if (item.size > DevGuardPolicy.MAX_TOTAL_BYTES - bytes) { complete = false; break }
                val uri = DocumentsContract.buildDocumentUriUsingTree(tree, item.id)
                fun readMetadata(): Row {
                    check()
                    return requireNotNull(resolver.query(uri, columns, null, null, null, signal)).use {
                        require(it.moveToFirst())
                        row(it).also { _ -> require(!it.moveToNext()) }
                    }
                }
                require(readMetadata() == item)
                val digest = requireNotNull(resolver.openInputStream(uri)).use {
                    DevGuardPolicy.digest(it, item.size, DevGuardPolicy.MAX_TOTAL_BYTES - bytes, ::check)
                }
                require(readMetadata() == item)
                bytes += item.size.toInt()
                hashes.add(digest)
            }
        }
        check()
        val aggregate = if (complete && hashContents && hashes.isNotEmpty()) {
            val digest = MessageDigest.getInstance("SHA-256")
            hashes.forEach { digest.update(it) }
            DevGuardPolicy.hex(digest.digest())
        } else null
        return DevGuardReport(entries, protectedEntries, dirs, eligible, hashes.size, bytes, skipped, complete, aggregate)
    }
}
