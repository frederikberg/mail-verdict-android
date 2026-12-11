package com.frederikberg.mailverdict.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Writes [data] into the cache the file provider serves, at `attachments/<folder>/<filename>`, and hands it
 * to whichever app opens [contentType], or to the chooser when none claims it.
 */
suspend fun openDownloadedFile(
    context: Context,
    cacheRoot: File,
    folder: String,
    filename: String,
    contentType: String?,
    data: ByteArray,
) {
    val file =
        withContext(Dispatchers.IO) {
            File(cacheRoot, "attachments/$folder/${safeFileName(filename)}").also {
                it.parentFile?.mkdirs()
                it.writeBytes(data)
            }
        }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val intent =
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, contentType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent.createChooser(intent, filename).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

private fun safeFileName(name: String): String =
    name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").take(120).ifBlank { "document" }
