package com.frederikberg.mailverdict.share

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.IntentCompat
import com.frederikberg.mailverdict.kit.share.ShareFile
import com.frederikberg.mailverdict.kit.share.ShareItem
import com.frederikberg.mailverdict.kit.share.ShareLimits
import com.frederikberg.mailverdict.kit.share.SharedFiles
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit

/**
 * Turns what a share intent hands over into files in [directory].
 *
 * The read grant on a shared item lasts only as long as the screen it was given to, and the item can
 * sit on a slow source such as a cloud drive, so everything is copied out up front. The sending half
 * then needs nothing but the network, also after the screen is gone.
 */
class SharedItemReader(
    private val context: Context,
    private val directory: File,
) {
    private val resolver: ContentResolver = context.contentResolver

    /** Runs off the main thread. */
    fun read(intent: Intent): SharedFiles {
        removeLeftovers()
        directory.mkdirs()
        val uris = streamsOf(intent)
        if (uris.isEmpty()) {
            val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.takeIf { it.isNotBlank() }
            return text?.let { SharedFiles(listOf(textItem(it)), null) }
                ?: SharedFiles(emptyList(), SharedFiles.refusal(listOf("What was shared"), emptyList()))
        }
        val items = mutableListOf<ShareItem>()
        val unreadable = mutableListOf<String>()
        val oversize = mutableListOf<String>()
        uris.forEachIndexed { index, uri ->
            try {
                when (val copied = copy(uri, File(directory, index.toString()), intent.type)) {
                    is Copied.File -> items += copied.item
                    is Copied.TooLarge -> oversize += copied.name
                }
            } catch (_: Exception) {
                // A provider can fail in any way (refused grant, missing file, its own exception); the rest still come.
                unreadable += uri.lastPathSegment ?: "A shared item"
            }
        }
        return SharedFiles(items, SharedFiles.refusal(unreadable, oversize))
    }

    private sealed interface Copied {
        class File(
            val item: ShareItem,
        ) : Copied

        class TooLarge(
            val name: String,
        ) : Copied
    }

    private fun streamsOf(intent: Intent): List<Uri> =
        when (intent.action) {
            Intent.ACTION_SEND ->
                listOfNotNull(
                    IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java),
                )
            Intent.ACTION_SEND_MULTIPLE ->
                IntentCompat
                    .getParcelableArrayListExtra(
                        intent,
                        Intent.EXTRA_STREAM,
                        Uri::class.java,
                    ).orEmpty()
                    .filterNotNull()
            else -> emptyList()
        }

    private fun copy(
        uri: Uri,
        folder: File,
        intentType: String?,
    ): Copied {
        // Only another app's content is read: a file path, or a provider of this app's own, would let the
        // sender have this app upload its private files.
        if (uri.scheme != ContentResolver.SCHEME_CONTENT || isOwnProvider(uri)) throw SecurityException("refused")
        var name: String? = null
        var declaredSize: Long? = null
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst()) {
                name = it.getString(0)
                if (!it.isNull(1)) declaredSize = it.getLong(1)
            }
        }
        val type =
            resolver.getType(uri)
                ?: intentType?.takeIf { '*' !in it }
                ?: name?.let {
                    MimeTypeMap.getSingleton().getMimeTypeFromExtension(
                        it.substringAfterLast('.', "").lowercase(),
                    )
                }
                ?: "application/octet-stream"
        val filename = filename(name ?: uri.lastPathSegment, type)
        val isImage = type.startsWith("image/")
        // An image is measured after fitting, which is what actually gets sent.
        val limit = if (isImage) null else ShareLimits.MAX_FILE_BYTES
        if (limit != null && (declaredSize ?: 0L) > limit) return Copied.TooLarge(filename)
        folder.mkdirs()
        val target = File(folder, filename)
        val copied =
            (resolver.openInputStream(uri) ?: throw IOException("no stream")).use { input ->
                target.outputStream().use { output -> copyAtMost(input, output, limit) }
            }
        if (limit != null && copied > limit) {
            target.delete()
            return Copied.TooLarge(filename)
        }
        val item =
            ShareItem(filename, copied) { policy ->
                val plain = ShareFile(filename, type, target.readBytes())
                if (isImage) ShareImageFit.apply(target, filename, type, policy) ?: plain else plain
            }
        return Copied.File(item)
    }

    /** Copies up to one byte past [limit], which is enough to know the file is too large. */
    private fun copyAtMost(
        input: InputStream,
        output: java.io.OutputStream,
        limit: Long?,
    ): Long {
        val buffer = ByteArray(BUFFER_BYTES)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) return total
            output.write(buffer, 0, read)
            total += read
            if (limit != null && total > limit) return total
        }
    }

    private fun isOwnProvider(uri: Uri): Boolean {
        val authority = uri.authority ?: return true
        return context.packageManager.resolveContentProvider(authority, 0)?.packageName == context.packageName
    }

    /** A web link arrives as a small text file, as selected text does. */
    private fun textItem(text: String): ShareItem {
        val trimmed = text.trim()
        val isLink = LINK.matches(trimmed)
        val name = if (isLink) "link.txt" else "shared-text.txt"
        val data = (if (isLink) trimmed else text).toByteArray()
        return ShareItem(name, data.size.toLong()) { ShareFile(name, "text/plain", data) }
    }

    /** Earlier shares' copies; one still sending is young enough to be left alone. */
    private fun removeLeftovers() {
        val cutoff = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(1)
        directory.parentFile?.listFiles()?.filter { it != directory && it.lastModified() < cutoff }?.forEach {
            it.deleteRecursively()
        }
    }

    companion object {
        private const val BUFFER_BYTES = 64 * 1024
        private val LINK = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)

        /**
         * The provider's name without path separators, with an extension when it has none and the type
         * names one, since the extension is what decides how the file is typed and served.
         */
        internal fun filename(
            name: String?,
            type: String,
        ): String {
            val safe = name?.replace('/', '-')?.trim()?.takeIf { it.isNotEmpty() && it != "." && it != ".." } ?: "file"
            if ('.' in safe) return safe
            val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(type) ?: return safe
            return "$safe.$extension"
        }

        /** Where one share's copies live; each share has its own folder under the app's cache. */
        fun directoryFor(
            context: Context,
            shareId: String,
        ) = File(File(context.cacheDir, "shared"), shareId)
    }
}
