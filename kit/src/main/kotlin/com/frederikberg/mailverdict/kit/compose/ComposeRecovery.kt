package com.frederikberg.mailverdict.kit.compose

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/**
 * What an unsent mail kept on the phone holds: every authored field with its files, and what it needs to be sent
 * without asking the server where it came from. The system ends a background app without warning, so whatever is not
 * here would be gone for good.
 */
data class RecoveryContent(
    val to: List<String>,
    val cc: List<String> = emptyList(),
    val bcc: List<String> = emptyList(),
    /** Typed into a recipient field and not yet a recipient. */
    val recipientText: Map<RecipientField, String> = emptyMap(),
    /** Display names of recipients, by lower-case address. */
    val names: Map<String, String> = emptyMap(),
    val subject: String,
    val document: ComposeDocument,
    val quote: ComposeQuote? = null,
    val quotedText: String = "",
    /** The original whose quote could not be read yet and is added when the mail is sent. */
    val owedQuote: OwedQuote? = null,
    val attachments: List<ComposeAttachment> = emptyList(),
    /** The images [document] shows. */
    val inlineImages: List<ComposeInlineImage> = emptyList(),
    /** Files the mail should carry and could not get. */
    val unrestored: List<String> = emptyList(),
    val origin: ComposeOrigin = ComposeOrigin(),
    val from: FromAddress? = null,
    /** The one account a reply, forward or draft may be sent from; null for a fresh message. */
    val accountId: String? = null,
    val inReplyTo: String? = null,
    val references: List<String>? = null,
    val replacesMessageId: String? = null,
    /** Kept across a restart: a send whose answer was lost must not become a second message. */
    val sendKey: String? = null,
    /** The server's message this is the text of, once it was taken up from a notice. */
    val outboxId: String? = null,
    /** The mail server may have it: it is not sent again without asking. */
    val mayHaveArrived: Boolean = false,
    /** A send left the phone and no answer is known: the server may hold it. */
    val answerLost: Boolean = false,
    /** An earlier version went out: sending this one is a second message, and is asked about. */
    val earlierSent: Boolean = false,
)

/** What an unsent mail was begun from. */
@Serializable
data class ComposeOrigin(
    val kind: Kind = Kind.New,
    val messageId: String? = null,
) {
    enum class Kind { New, Reply, ReplyAll, Forward, Draft }

    /** Begun from the same mail in a like way: a reply and a reply to all answer the same mail. */
    fun answersLike(other: ComposeOrigin): Boolean =
        messageId != null && messageId == other.messageId && family == other.family

    private val family: Kind get() = if (kind == Kind.ReplyAll) Kind.Reply else kind
}

/** A quote to be read from [messageId] before the mail goes out. */
@Serializable
data class OwedQuote(
    val messageId: String,
    val attribution: String,
)

/** One mail that was begun on this phone and neither sent nor thrown away. */
data class UnsentMail(
    val id: String,
    val origin: ComposeOrigin,
    /** Whom it is to, by name where one is known. */
    val recipients: List<String>,
    val subject: String,
    /** The first words of the text. */
    val preview: String,
    val savedAtMs: Long,
    /** The person chose to keep it, or was told about it already: not worth another message. */
    val isKnown: Boolean,
    val accountId: String? = null,
    /** The addresses in To, lower case. */
    val toAddresses: Set<String> = emptySet(),
    val outboxId: String? = null,
    val mayHaveArrived: Boolean = false,
    val answerLost: Boolean = false,
) {
    /** "Reply to Jonas", "Message to Ann and 2 more". */
    val title: String
        get() {
            val whom =
                when (recipients.size) {
                    0 -> null
                    1 -> recipients.first()
                    else -> "${recipients.first()} and ${recipients.size - 1} more"
                }
            val (named, bare) =
                when (origin.kind) {
                    ComposeOrigin.Kind.New -> "Message" to "New message"
                    ComposeOrigin.Kind.Reply, ComposeOrigin.Kind.ReplyAll -> "Reply" to "Reply"
                    ComposeOrigin.Kind.Forward -> "Forward" to "Forwarded message"
                    ComposeOrigin.Kind.Draft -> "Draft" to "Draft"
                }
            return if (whom == null) bare else "$named to $whom"
        }

    /** The subject, or the first words where there is none. */
    val detail: String get() = subject.trim().ifEmpty { preview }
}

/** Where unsent mail survives the process, each under an id of its own, so one composer never touches another's text. */
interface ComposeRecovery {
    /** Null where there is none, and for an unreadable one alike. */
    fun read(id: String): RecoveryContent?

    /** Throws [IOException] when the phone could not keep it. */
    fun write(
        id: String,
        content: RecoveryContent,
        isKnown: Boolean = false,
    )

    fun clear(id: String)

    /** Every unsent mail, the newest first. */
    fun all(): List<UnsentMail>

    /** The person was told about it: it stays, and is not brought up by itself again. */
    fun markKnown(id: String)

    /** The server's message [id] turned out to be: its notice stands for no second mail. */
    fun link(
        id: String,
        outboxId: String,
        mayHaveArrived: Boolean,
    )

    /** The server's messages that were sent or saved from this phone, and are still to be put away there. */
    fun answered(): Set<String>

    fun markAnswered(outboxId: String)
}

/**
 * One directory per unsent mail: a JSON manifest and one file per attachment and inline image. The
 * body is kept as its HTML, which reads back into the same document. A file is written once and kept
 * while it stays in the mail, so the once-a-second rewrite while typing costs the manifest only.
 */
class FileComposeRecovery(
    private val root: File,
    private val nowMs: () -> Long = System::currentTimeMillis,
) : ComposeRecovery {
    @Serializable
    private data class Manifest(
        val id: String,
        val to: List<String>,
        val cc: List<String>,
        val bcc: List<String>,
        val recipientText: Map<RecipientField, String>,
        val names: Map<String, String>,
        val subject: String,
        val bodyHtml: String,
        val preview: String,
        val quote: ComposeQuote?,
        val quotedText: String,
        val owedQuote: OwedQuote?,
        val attachments: List<FileEntry>,
        val inlineImages: List<FileEntry>,
        val unrestored: List<String>,
        val origin: ComposeOrigin,
        val from: FromAddress?,
        val accountId: String?,
        val inReplyTo: String?,
        val references: List<String>?,
        val replacesMessageId: String?,
        val sendKey: String?,
        val savedAtMs: Long,
        val isKnown: Boolean,
        val outboxId: String? = null,
        val mayHaveArrived: Boolean = false,
        val answerLost: Boolean = false,
        val earlierSent: Boolean = false,
    )

    @Serializable
    private data class FileEntry(
        val id: String,
        val filename: String,
        val contentType: String?,
        val contentId: String? = null,
    )

    private val json = Json { ignoreUnknownKeys = true }

    @Synchronized
    override fun read(id: String): RecoveryContent? {
        val folder = folder(id)
        val manifest = manifest(folder) ?: return null
        val missing = mutableListOf<String>()

        /** A file that has gone missing is named rather than failing the whole mail. */
        fun bytes(
            name: String,
            entry: FileEntry,
        ): ByteArray? =
            runCatching { File(folder, name).readBytes() }.getOrNull().also {
                if (it ==
                    null
                ) {
                    missing += entry.filename
                }
            }
        val attachments =
            manifest.attachments.mapNotNull { entry ->
                bytes("attachment-${entry.id}", entry)?.let {
                    ComposeAttachment(entry.filename, entry.contentType, it, entry.id)
                }
            }
        val images =
            manifest.inlineImages.mapNotNull { entry ->
                val contentId = entry.contentId ?: return@mapNotNull null
                bytes("image-${entry.id}", entry)?.let {
                    ComposeInlineImage(contentId, entry.filename, entry.contentType, it)
                }
            }
        return RecoveryContent(
            to = manifest.to,
            cc = manifest.cc,
            bcc = manifest.bcc,
            recipientText = manifest.recipientText,
            names = manifest.names,
            subject = manifest.subject,
            document = ComposeHtmlParser.parse(manifest.bodyHtml).document,
            quote = manifest.quote,
            quotedText = manifest.quotedText,
            owedQuote = manifest.owedQuote,
            attachments = attachments,
            inlineImages = images,
            unrestored = manifest.unrestored + missing,
            origin = manifest.origin,
            from = manifest.from,
            accountId = manifest.accountId,
            inReplyTo = manifest.inReplyTo,
            references = manifest.references,
            replacesMessageId = manifest.replacesMessageId,
            sendKey = manifest.sendKey,
            outboxId = manifest.outboxId,
            mayHaveArrived = manifest.mayHaveArrived,
            answerLost = manifest.answerLost,
            earlierSent = manifest.earlierSent,
        )
    }

    @Synchronized
    override fun write(
        id: String,
        content: RecoveryContent,
        isKnown: Boolean,
    ) {
        val folder = folder(id)
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("cannot create $folder")
        val wanted = mutableSetOf(MANIFEST)

        fun keep(
            name: String,
            data: ByteArray,
        ) {
            wanted += name
            val file = File(folder, name)
            // Through another name, so a write cut short is never taken for the file.
            if (!file.exists()) replace(file, data)
        }
        content.attachments.forEach { keep("attachment-${it.id}", it.data) }
        val imageEntries =
            content.inlineImages.map {
                val name = fileId(it.contentId)
                keep("image-$name", it.data)
                FileEntry(name, it.filename, it.contentType, it.contentId)
            }
        // The manifest after its files, so a mail read at any moment names only files that exist.
        save(
            folder,
            Manifest(
                id = id,
                to = content.to,
                cc = content.cc,
                bcc = content.bcc,
                recipientText = content.recipientText,
                names = content.names,
                subject = content.subject,
                bodyHtml = ComposeHtmlSerializer.html(content.document),
                preview =
                    ComposeTextSerializer
                        .text(content.document)
                        .trim()
                        .replace(Regex("\\s+"), " ")
                        .take(PREVIEW_CHARS),
                quote = content.quote,
                quotedText = content.quotedText,
                owedQuote = content.owedQuote,
                attachments = content.attachments.map { FileEntry(it.id, it.filename, it.contentType) },
                inlineImages = imageEntries,
                unrestored = content.unrestored,
                origin = content.origin,
                from = content.from,
                accountId = content.accountId,
                inReplyTo = content.inReplyTo,
                references = content.references,
                replacesMessageId = content.replacesMessageId,
                sendKey = content.sendKey,
                savedAtMs = nowMs(),
                isKnown = isKnown,
                outboxId = content.outboxId,
                mayHaveArrived = content.mayHaveArrived,
                answerLost = content.answerLost,
                earlierSent = content.earlierSent,
            ),
        )
        folder.listFiles()?.filter { it.name !in wanted }?.forEach { it.delete() }
    }

    @Synchronized
    override fun clear(id: String) {
        folder(id).deleteRecursively()
    }

    @Synchronized
    override fun all(): List<UnsentMail> =
        root
            .listFiles()
            .orEmpty()
            .mapNotNull(::manifest)
            .sortedByDescending { it.savedAtMs }
            .map { mail ->
                val typed = mail.recipientText[RecipientField.To].orEmpty().trim()
                UnsentMail(
                    id = mail.id,
                    origin = mail.origin,
                    recipients =
                        mail.to.map { mail.names[it.lowercase()] ?: it } + listOfNotNull(typed.ifEmpty { null }),
                    subject = mail.subject,
                    preview = mail.preview,
                    savedAtMs = mail.savedAtMs,
                    isKnown = mail.isKnown,
                    accountId = mail.accountId ?: mail.from?.accountId,
                    toAddresses = mail.to.map { ComposeAddresses.email(it).lowercase() }.toSet(),
                    outboxId = mail.outboxId,
                    mayHaveArrived = mail.mayHaveArrived,
                    answerLost = mail.answerLost,
                )
            }

    @Synchronized
    override fun markKnown(id: String) {
        val folder = folder(id)
        val manifest = manifest(folder) ?: return
        if (!manifest.isKnown) runCatching { save(folder, manifest.copy(isKnown = true)) }
    }

    @Synchronized
    override fun link(
        id: String,
        outboxId: String,
        mayHaveArrived: Boolean,
    ) {
        val folder = folder(id)
        val manifest = manifest(folder) ?: return
        runCatching { save(folder, manifest.copy(outboxId = outboxId, mayHaveArrived = mayHaveArrived)) }
    }

    @Synchronized
    override fun answered(): Set<String> =
        runCatching { File(root, ANSWERED).readLines().filter { it.isNotEmpty() }.toSet() }.getOrDefault(emptySet())

    @Synchronized
    override fun markAnswered(outboxId: String) {
        val all = (answered() - outboxId).toList() + outboxId
        runCatching {
            root.mkdirs()
            replace(File(root, ANSWERED), all.takeLast(ANSWERED_KEPT).joinToString("\n").toByteArray())
        }
    }

    /** Takes over another store's mails, the folders as they are. */
    @Synchronized
    internal fun adoptAll(other: FileComposeRecovery) {
        root.mkdirs()
        other.all().forEach { mail ->
            runCatching { Files.move(other.folder(mail.id).toPath(), folder(mail.id).toPath()) }
        }
    }

    private fun manifest(folder: File): Manifest? =
        runCatching { json.decodeFromString(Manifest.serializer(), File(folder, MANIFEST).readText()) }.getOrNull()

    private fun save(
        folder: File,
        manifest: Manifest,
    ) = replace(File(folder, MANIFEST), json.encodeToString(Manifest.serializer(), manifest).toByteArray())

    private fun replace(
        target: File,
        data: ByteArray,
    ) {
        val temporary = File(target.parentFile, target.name + ".tmp")
        temporary.writeBytes(data)
        Files.move(
            temporary.toPath(),
            target.toPath(),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE,
        )
    }

    private fun folder(id: String): File = File(root, fileId(id))

    /** An id may come from pasted HTML or a navigation argument, so it never names a file itself. */
    private fun fileId(value: String): String =
        MessageDigest
            .getInstance("SHA-256")
            .digest(value.toByteArray())
            .take(12)
            .joinToString("") { "%02x".format(it) }

    private companion object {
        const val MANIFEST = "snapshot.json"
        const val PREVIEW_CHARS = 120
        const val ANSWERED = "answered"
        const val ANSWERED_KEPT = 200
    }
}
