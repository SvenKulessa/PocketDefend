package com.example.ui.screens

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

private fun folder(context: Context) = File(context.cacheDir, "exports/firewall")

internal fun removeFirewallCopies(context: Context) {
  folder(context).listFiles()?.filter { it.isFile && it.name.startsWith("firewall-") }?.forEach {
    check(it.delete() || !it.exists())
  }
}

/** No public URL. A chooser recipient gets a read grant to a single immutable snapshot. */
internal fun trafficShareIntent(context: Context, csv: String): Intent {
  val dir = folder(context)
  check(dir.isDirectory || dir.mkdirs())
  removeFirewallCopies(context)
  val file = File.createTempFile("firewall-", ".csv", dir)
  file.writeText(csv, Charsets.UTF_8)
  val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
  return Intent(Intent.ACTION_SEND).apply {
    type = "text/csv"
    putExtra(Intent.EXTRA_STREAM, uri)
    clipData = ClipData.newUri(context.contentResolver, "Firewall", uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
  }
}
