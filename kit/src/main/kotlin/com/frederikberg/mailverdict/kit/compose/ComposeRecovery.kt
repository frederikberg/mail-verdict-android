package com.frederikberg.mailverdict.kit.compose

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

/** What a composer's recovery snapshot holds: every authored field, files included, since the system ends a background app without warning. */
class RecoveryContent(
    val to: List<String>,
    val cc: List<String>,
    val bcc: List<String>,
    val subject: String,
    val document: ComposeDocument,
    val quote: ComposeQuote?,
    val attachments: List<ComposeAttachment>,
    /** The images [document] shows. */
    val inlineImages: List<ComposeInlineImage> = emptyList(),
)

/** Where unsent work survives the process; null in a run that keeps nothing. */
interface ComposeRecovery {
    fun read(key: String): RecoveryContent?

    fun write(
        key: String,
        content: RecoveryContent,
    )

    fun clear(key: String)

    companion object {
        /** Which composer this is: a draft being edited, a reply, or a fresh message (one slot, since one composer is open at a time). */
        fun key(
            replacesMessageId: String?,
            inReplyTo: String?,
        ): String =
            when {
                replacesMessageId != null -> "draft:$replacesMessageId"
                !inReplyTo.isNullOrEmpty() -> "reply:$inReplyTo"
                else -> "new"
            }
    }
}

/**
 * One directory per composer key: a JSON manifest and one file per attachment and inline image. The
 * body is kept as its HTML, which reads back into the same document. A file is written once and kept
 * while it stays in the snapshot, so the once-a-second rewrite while typing costs the manifest only.
 */
class FileComposeRecovery(
    private val root: File,
) : ComposeRecovery {
    @Serializable
    private data class Manifest(
        val to: List<String>,
        val cc: List<String>,
        val bcc: List<String>,
        val subject: String,
        /** Plain text, read only when [bodyHtml] is missing. */
        val body: String = "",
        val bodyHtml: String? = null,
        val quote: ComposeQuote? = null,
        val attachments: List<FileEntry> = emptyList(),
        val inlineImages: List<FileEntry> = emptyList(),
    )

    @Serializable
    private data class FileEntry(
        val id: String,
        val filename: String,
        val contentType: String? = null,
        val contentId: String? = null,
    )

    private val json = Json { ignoreUnknownKeys = true }

    @Synchronized
    override fun read(key: String): RecoveryContent? {
        val folder = folder(key)
        val manifest =
            runCatching { json.decodeFromString(Manifest.serializer(), File(folder, MANIFEST).readText()) }
                .getOrNull() ?: return null
        val attachments =
            manifest.attachments.mapNotNull { entry ->
                val file = File(folder, "attachment-${entry.id}")
                if (file.exists()) {
                    ComposeAttachment(
                        entry.filename,
                        entry.contentType,
                        file.readBytes(),
                        entry.id,
                    )
                } else {
                    null
                }
            }
        val images =
            manifest.inlineImages.mapNotNull { entry ->
                val file = File(folder, "image-${entry.id}")
                val contentId = entry.contentId ?: return@mapNotNull null
                if (file.exists()) {
                    ComposeInlineImage(
                        contentId,
                        entry.filename,
                        entry.contentType,
                        file.readBytes(),
                    )
                } else {
                    null
                }
            }
        val document =
            manifest.bodyHtml?.let { ComposeHtmlParser.parse(it).document } ?: ComposeDocument.fromText(manifest.body)
        return RecoveryContent(
            manifest.to,
            manifest.cc,
            manifest.bcc,
            manifest.subject,
            document,
            manifest.quote,
            attachments,
            images,
        )
    }

    @Synchronized
    override fun write(
        key: String,
        content: RecoveryContent,
    ) {
        val folder = folder(key).apply { mkdirs() }
        val wanted = mutableSetOf(MANIFEST)
        content.attachments.forEach {
            val name = "attachment-${it.id}"
            wanted += name
            val file = File(folder, name)
            if (!file.exists()) file.writeBytes(it.data)
        }
        val imageEntries =
            content.inlineImages.map {
                val id = fileId(it.contentId)
                val name = "image-$id"
                wanted += name
                val file = File(folder, name)
                if (!file.exists()) file.writeBytes(it.data)
                FileEntry(id, it.filename, it.contentType, it.contentId)
            }
        val manifest =
            Manifest(
                content.to,
                content.cc,
                content.bcc,
                content.subject,
                bodyHtml = ComposeHtmlSerializer.html(content.document),
                quote = content.quote,
                attachments = content.attachments.map { FileEntry(it.id, it.filename, it.contentType) },
                inlineImages = imageEntries,
            )
        val temporary = File(folder, "$MANIFEST.tmp")
        temporary.writeText(json.encodeToString(Manifest.serializer(), manifest))
        temporary.renameTo(File(folder, MANIFEST))
        folder.listFiles()?.filter { it.name !in wanted }?.forEach { it.delete() }
    }

    @Synchronized
    override fun clear(key: String) {
        folder(key).deleteRecursively()
    }

    private fun folder(key: String): File = File(root, fileId(key))

    /** A content id comes from pasted HTML or the server, so it never names a file itself. */
    private fun fileId(value: String): String =
        MessageDigest
            .getInstance("SHA-256")
            .digest(value.toByteArray())
            .take(12)
            .joinToString("") { "%02x".format(it) }

    private companion object {
        const val MANIFEST = "snapshot.json"
    }
}
