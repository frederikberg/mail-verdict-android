package com.frederikberg.mailverdict.kit.compose

import com.frederikberg.mailverdict.contract.AccountResponse
import com.frederikberg.mailverdict.contract.IdentityResponse
import com.frederikberg.mailverdict.contract.OutboxCreateRequest
import com.frederikberg.mailverdict.contract.OutboxResponse
import com.frederikberg.mailverdict.contract.PendingSendResponse
import com.frederikberg.mailverdict.kit.alerts.mailServerProblem
import com.frederikberg.mailverdict.kit.api.OutboxCreateResult
import com.frederikberg.mailverdict.kit.api.OutboxUpload
import com.frederikberg.mailverdict.kit.format.MailFormat
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.ZoneId
import java.util.UUID

sealed interface ComposerPhase {
    data object Loading : ComposerPhase

    data object Editing : ComposerPhase

    /** A send is on its way; the form stays as it was underneath and comes back if it fails. */
    data object Sending : ComposerPhase

    /** The same for a draft on its way to the server. */
    data object Saving : ComposerPhase

    data class LoadFailed(
        val message: String,
    ) : ComposerPhase
}

sealed interface SubmitOutcome {
    data object Sent : SubmitOutcome

    data object DraftSaved : SubmitOutcome

    /** No working server answered a save, so the mail stays on this phone, listed on Mailboxes. */
    data object KeptOnPhone : SubmitOutcome

    /** Held inside the undo window: the undo-send capsule reports it, not a notice. */
    data class Pending(
        val send: PendingSendResponse,
    ) : SubmitOutcome

    data class Failed(
        val message: String,
    ) : SubmitOutcome

    /** Refused before anything was sent: no recipient, or text that is not an address. */
    data object Blocked : SubmitOutcome

    /** Nothing was sent: the person says first whether it is to go out all the same. */
    data class Confirm(
        val question: Question,
    ) : SubmitOutcome

    enum class Question {
        /** An earlier version went out: this one would be a second message. */
        SecondMessage,

        /** The mail server may have it already. */
        MayHaveArrived,

        /** Put away, sent or saved on another device meanwhile. */
        DealtWithElsewhere,
    }

    /** A second submit while one is in flight, or after one succeeded. */
    data object Ignored : SubmitOutcome
}

sealed interface LeaveOutcome {
    /** The composer may close; [notice] is what to tell the person, if anything. */
    data class Close(
        val notice: String?,
    ) : LeaveOutcome

    /** The server refused the draft: the composer stays open with the reason, and the person says what becomes of it. */
    data class Stay(
        val message: String,
    ) : LeaveOutcome
}

/** What the composer says about a mail kept on this phone. */
sealed interface KeptNotice {
    val origin: ComposeOrigin
    val savedAtMs: Long

    /** The text on screen was begun earlier and never sent. */
    data class Back(
        override val origin: ComposeOrigin,
        override val savedAtMs: Long,
    ) : KeptNotice

    /** Another answer to the same mail waits; waving it away leaves it on Mailboxes. */
    data class Offered(
        override val origin: ComposeOrigin,
        override val savedAtMs: Long,
        val id: String,
    ) : KeptNotice
}

data class ComposerState(
    val phase: ComposerPhase = ComposerPhase.Loading,
    val title: String = ComposerStore.NEW_TITLE,
    val recipients: Map<RecipientField, List<String>> = emptyMap(),
    /** "Not a valid email address: …" for text a field could not turn into a recipient. */
    val recipientNotes: Map<RecipientField, String> = emptyMap(),
    val showsCcBcc: Boolean = false,
    val fromOptions: List<FromAddress> = emptyList(),
    val selectedFrom: FromAddress? = null,
    val subject: String = "",
    val document: ComposeDocument = ComposeDocument.EMPTY,
    val quote: ComposeQuote? = null,
    /** The quoted original as text, for showing under the body. */
    val quotePreview: String = "",
    val attachments: List<ComposeAttachment> = emptyList(),
    /** Files a reopened composer should have carried and could not get back. */
    val unrestoredAttachments: List<String> = emptyList(),
    val submitError: String? = null,
    val sendHint: String? = null,
    val kept: KeptNotice? = null,
    /** The original's quote could not be read without a connection; it is added when the mail is sent. */
    val owesQuote: Boolean = false,
    /** The mail server may have this mail already. */
    val mayHaveArrived: Boolean = false,
    /** An earlier version of this mail went out without what is here now. */
    val earlierSent: Boolean = false,
    val isDirty: Boolean = false,
    /** Bumped when the store replaces subject and body wholesale; the subject field and the editor read the store again only then. */
    val textRevision: Int = 0,
    /** Bumped when the store changes a recipient field's typed text itself (a commit, a pick). */
    val recipientRevision: Int = 0,
) {
    fun recipients(field: RecipientField): List<String> = recipients[field].orEmpty()

    val showsFromPicker: Boolean get() = fromOptions.size > 1
}

/** A cancelled send given back to the composer that reopens it: files sorted into chips and images the body shows, and the ones that could not be fetched. */
class UndoRestoration(
    val row: PendingSendResponse,
    val attachments: List<ComposeAttachment>,
    val missing: List<String>,
    val inlineImages: List<ComposeInlineImage> = emptyList(),
)

/** The server's message a mail on the phone was taken up from. */
data class ServerLink(
    val outboxId: String?,
    val mayHaveArrived: Boolean,
    val earlierSent: Boolean = false,
)

/**
 * One composer, from the intent that opened it to the submit or discard that closes it. Subject,
 * the body's document and the typed text of each recipient field are written here on every change,
 * so a submit reads exactly what is on screen; the fields read them back only when a revision says
 * the store replaced them. The bytes of every image pasted into the body are held here by content id.
 */
class ComposerStore(
    val intent: ComposeIntent,
    private val backend: ComposerBackend,
    private val scope: CoroutineScope,
    private val recovery: ComposeRecovery? = null,
    private val restoration: UndoRestoration? = null,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val recoveryIntervalMs: Long = RECOVERY_INTERVAL_MS,
    /** False while the phone has no network at all: nothing is asked of the server and nothing waits for a timeout. */
    private val hasNetwork: () -> Boolean = { true },
    /** Whether another open composer writes the kept mail named, which is then not taken up a second time. */
    private val isOpenElsewhere: (id: String) -> Boolean = { false },
    private val restoredLink: ServerLink? = null,
    private val onHeld: (pendingSendId: String, link: ServerLink) -> Unit = { _, _ -> },
) {
    private val lock = Any()
    private val _state = MutableStateFlow(ComposerState())
    val state: StateFlow<ComposerState> = _state.asStateFlow()

    private var phase: ComposerPhase = ComposerPhase.Loading
    private var recipients = mutableMapOf<RecipientField, List<String>>()
    private var recipientText = mutableMapOf<RecipientField, String>()
    private var recipientNotes = mutableMapOf<RecipientField, String>()
    private var showsCcBcc = false
    private var fromOptions: List<FromAddress> = emptyList()
    private var selectedFromKey: String? = null
    private var subject = ""
    private var document = ComposeDocument.EMPTY
    private val inlineImages = LinkedHashMap<String, ComposeInlineImage>()
    private var quote: ComposeQuote? = null
    private var quotedText = ""
    private var attachments: List<ComposeAttachment> = emptyList()
    private var unrestored: List<String> = emptyList()
    private var inReplyTo: String? = null
    private var references: List<String>? = null
    private var replacesMessageId: String? = null
    private var outboxId: String? = null
    private var mayHaveArrived = false
    private var answerLost = false
    private var earlierSent = false

    /** A body reopened from HTML, kept so an unchanged body goes out as the HTML it came in as. */
    private var loadedBody: Pair<ComposeDocument, String>? = null
    private var submitError: String? = null
    private var sendHint: String? = null
    private var kept: KeptNotice? = null
    private var origin = intent.kind.origin()
    private val names = HashMap<String, String>()
    private var owedQuote: OwedQuote? = null
    private var fromRule: FromRule = FromRule.Any(emptyList())

    /** The addresses to send from are the last known ones, or none: read again before anything is sent. */
    private var owesAddresses = false
    private var holdsUnsavedRestore = false
    private var submitting = false
    private var completed = false
    private var textRevision = 0
    private var recipientRevision = 0
    private var baseline = Snapshot()
    private var lastRecoveryWrite: Snapshot? = null

    /** Which of the mails kept on the phone this composer writes. */
    @Volatile
    var keptId: String = intent.id
        private set
    private var hasKept = false

    // One for the mail's lifetime: the server answers a repeat with the row the first created.
    private var sendKey = UUID.randomUUID().toString()

    // One per content: a repeated save of the same text is one draft, and a save of a changed text is never answered
    // with the draft from before the change.
    private var draftKey = UUID.randomUUID().toString()
    private var lastDraft: Snapshot? = null

    private data class Snapshot(
        val recipients: Map<RecipientField, List<String>> = emptyMap(),
        val subject: String = "",
        val document: ComposeDocument = ComposeDocument.EMPTY,
        val attachmentIds: List<String> = emptyList(),
        val quote: ComposeQuote? = null,
        val recipientText: Map<RecipientField, String> = emptyMap(),
        val owedQuote: OwedQuote? = null,
    )

    /** Which addresses a mail may be sent from, and which one of them unless the person picks. */
    private sealed interface FromRule {
        data class Any(
            val preferring: List<String?>,
        ) : FromRule

        data class Account(
            val accountId: String,
            val addressedTo: List<String?>,
        ) : FromRule
    }

    /**
     * Reads what the intent names. The composer's own text on this phone goes first, then an answer begun earlier to
     * the same mail: what was written is simply there again. Safe to call again after a failure.
     */
    suspend fun load() {
        update { phase = ComposerPhase.Loading }
        val own = recovery?.read(keptId)
        if (own != null) return goOnWith(keptId, own, null)
        if (intent.kind == ComposeIntent.Kind.Unsent) {
            update { phase = ComposerPhase.LoadFailed(NOT_KEPT) }
            return
        }
        val earlier = keptAnswers().firstOrNull { it.origin == origin }
        val content = earlier?.let { recovery?.read(it.id) }
        if (earlier != null && content != null) {
            return goOnWith(earlier.id, content, KeptNotice.Back(earlier.origin, earlier.savedAtMs))
        }
        loadAnew()
    }

    /** Leaves the mail that came back where it is, listed on Mailboxes, and begins this one from its original. */
    suspend fun startAnew() {
        saveRecoverySnapshot()
        update {
            keptId = UUID.randomUUID().toString()
            hasKept = false
            lastRecoveryWrite = null
            sendKey = UUID.randomUUID().toString()
            origin = intent.kind.origin()
            holdsUnsavedRestore = false
            outboxId = null
            mayHaveArrived = false
            answerLost = false
            earlierSent = false
            kept = null
            recipients = mutableMapOf()
            recipientText = mutableMapOf()
            recipientNotes = mutableMapOf()
            subject = ""
            document = ComposeDocument.EMPTY
            quote = null
            quotedText = ""
            owedQuote = null
            attachments = emptyList()
            unrestored = emptyList()
            submitError = null
            sendHint = null
            phase = ComposerPhase.Loading
        }
        loadAnew()
    }

    private suspend fun loadAnew() {
        try {
            val book = readAddresses()
            apply(book.accounts, book.identities)
            val offered = keptAnswers().firstOrNull()
            update {
                resolveFrom(book)
                showsCcBcc = recipients(RecipientField.Cc).isNotEmpty() || recipients(RecipientField.Bcc).isNotEmpty()
                baseline = snapshot()
                kept = offered?.let { KeptNotice.Offered(it.origin, it.savedAtMs, it.id) }
                textRevision++
                recipientRevision++
                phase = ComposerPhase.Editing
            }
            // A cancelled send exists nowhere else from here on.
            saveRecoverySnapshot()
        } catch (e: ApiError) {
            update { phase = ComposerPhase.LoadFailed(e.userMessage) }
        } catch (e: ComposerError) {
            update { phase = ComposerPhase.LoadFailed(e.message.orEmpty()) }
        }
    }

    /** Other mails kept on this phone that answer the same mail as this one. */
    private fun keptAnswers(): List<UnsentMail> =
        recovery?.all().orEmpty().filter {
            it.id != keptId && it.origin.answersLike(origin) && !isOpenElsewhere(it.id)
        }

    /** For a mail that is on this phone already: failing to read the addresses never closes it. */
    private suspend fun goOnWith(
        id: String,
        content: RecoveryContent,
        notice: KeptNotice?,
    ) {
        update { adopt(id, content, notice) }
        val book =
            try {
                readAddresses()
            } catch (_: ApiError) {
                null
            }
        update {
            if (book == null) {
                owesAddresses = true
            } else if (book.accounts.isNotEmpty()) {
                resolveFrom(book)
            }
            phase = ComposerPhase.Editing
        }
    }

    /**
     * The server's list, or the last known one while it cannot be reached. With neither the mail can still be written:
     * what it is sent from is settled when it is sent.
     */
    private suspend fun readAddresses(): AddressBook {
        if (!hasNetwork()) return savedAddresses()
        return try {
            freshAddresses().also { owesAddresses = false }
        } catch (e: ApiError) {
            // Without its addresses a cancelled send opens all the same: this composer holds the only copy.
            if (!e.isServerUnreachable && intent.kind !is ComposeIntent.Kind.UndoRestore) throw e
            savedAddresses()
        }
    }

    private suspend fun savedAddresses(): AddressBook {
        owesAddresses = true
        return backend.savedAddresses() ?: AddressBook(emptyList(), emptyList())
    }

    private suspend fun freshAddresses(): AddressBook =
        coroutineScope {
            val accounts = async { backend.accounts() }
            val identities = async { backend.identities() }
            AddressBook(accounts.await(), identities.await()).also { backend.saveAddresses(it) }
        }

    /** Fills the From menu by [fromRule], keeping the address already chosen while it still exists. */
    private fun resolveFrom(book: AddressBook) {
        val every = IdentityRules.pickable(book.accounts, book.identities)
        val chosen = selectedFromKey
        when (val rule = fromRule) {
            is FromRule.Any -> {
                fromOptions = every
                selectedFromKey = IdentityRules.resolve(every, rule.preferring + book.accounts.firstOrNull()?.id)?.key
            }
            is FromRule.Account -> {
                val own = book.identities.filter { it.accountId == rule.accountId }
                fromOptions = every.filter { it.accountId == rule.accountId }
                selectedFromKey =
                    IdentityRules.matchIdentity(rule.addressedTo, own)
                        ?: IdentityRules.defaultAddress(fromOptions, rule.accountId)?.key
            }
        }
        if (chosen != null && fromOptions.any { it.key == chosen }) selectedFromKey = chosen
    }

    private suspend fun apply(
        accounts: List<AccountResponse>,
        identities: List<IdentityResponse>,
    ) {
        when (val kind = intent.kind) {
            is ComposeIntent.Kind.New -> update { fromRule = FromRule.Any(listOf(kind.accountId)) }
            is ComposeIntent.Kind.Mailto -> {
                val link = kind.link
                update {
                    fromRule = FromRule.Any(listOf(kind.accountId))
                    recipients[RecipientField.To] = link.to
                    recipients[RecipientField.Cc] = link.cc
                    recipients[RecipientField.Bcc] = link.bcc
                    subject = link.subject.orEmpty()
                    document = ComposeDocument.fromText(link.body.orEmpty())
                }
            }
            is ComposeIntent.Kind.Reply -> loadReply(kind.messageId, ReplyMode.Reply, accounts, identities)
            is ComposeIntent.Kind.ReplyAll -> loadReply(kind.messageId, ReplyMode.ReplyAll, accounts, identities)
            is ComposeIntent.Kind.Forward -> loadForward(kind.messageId)
            is ComposeIntent.Kind.Draft -> loadDraft(kind.messageId)
            is ComposeIntent.Kind.UndoRestore -> applyRestoration()
            ComposeIntent.Kind.Unsent -> throw ComposerError(NOT_KEPT)
        }
    }

    private suspend fun loadReply(
        messageId: String,
        mode: ReplyMode,
        accounts: List<AccountResponse>,
        identities: List<IdentityResponse>,
    ) {
        val message = backend.message(messageId)
        val quoteHtml =
            try {
                backend.quote(messageId)
            } catch (e: ApiError) {
                if (!e.isServerUnreachable) throw e
                null
            }
        val own = identities.filter { it.accountId == message.accountId }
        val ownAddresses = accounts.filter { it.id == message.accountId }.map { it.imapUser } + own.map { it.address }
        val draft = ComposeReply.reply(message, ownAddresses, mode, zone)
        update {
            recipients[RecipientField.To] = draft.to
            recipients[RecipientField.Cc] = draft.cc
            subject = draft.subject
            if (quoteHtml != null) {
                quote = ComposeQuote(quoteHtml, draft.attribution)
            } else {
                owedQuote = OwedQuote(messageId, draft.attribution)
            }
            quotedText = draft.quotedText
            inReplyTo = draft.inReplyTo
            references = draft.references
            noteNames(listOf(message.fromAddr, message.replyTo) + addressed(message))
            fromRule = FromRule.Account(message.accountId, addressed(message))
        }
    }

    /** The original's attachments come along; one that cannot be downloaded is named rather than silently missing. */
    private suspend fun loadForward(messageId: String) {
        val (message, quoteHtml) = messageAndQuote(messageId)
        val forward = ComposeReply.forward(message, zone)
        val (carried, missing) = download(message.id, message.attachments)
        update {
            subject = forward.subject
            quote = ComposeQuote(quoteHtml, forward.attribution)
            quotedText = forward.quotedText
            attachments = carried
            unrestored = missing
            fromRule = FromRule.Account(message.accountId, addressed(message))
        }
    }

    /**
     * A draft's body is read from the quote endpoint rather than `body_html`, whose copy is shaped for
     * display. Its quote is split back out into the card, and its files come along so saving it again
     * keeps them: an image the body shows goes back into the body as an inline image, every other file
     * becomes an attachment again.
     */
    private suspend fun loadDraft(messageId: String) {
        val (message, quoteHtml) = messageAndQuote(messageId, keepInlineImages = true)
        val (authored, splitQuote) = ComposeHtml.split(quoteHtml)
        val shown =
            ComposeHtmlParser
                .parse(authored)
                .document.referencedContentIds
                .toSet()
        val (inline, files) = message.attachments.partition { it.contentId != null && it.contentId in shown }
        val (carried, missingFiles) = download(message.id, files)
        val (images, missingImages) = downloadInline(message.id, inline)
        val missing = missingFiles + missingImages
        update {
            images.forEach { inlineImages[it.contentId] = it }
            loadBody(authored)
            quote = splitQuote
            quotedText = splitQuote?.let { ComposeReply.draftQuotedText(message.bodyText, it.attribution) }.orEmpty()
            recipients[RecipientField.To] = message.toAddrs?.addresses.orEmpty()
            recipients[RecipientField.Cc] = message.ccAddrs?.addresses.orEmpty()
            recipients[RecipientField.Bcc] = message.bccAddrs?.addresses.orEmpty()
            subject = message.subject.orEmpty()
            inReplyTo = message.inReplyTo
            references = message.references
            replacesMessageId = message.id
            attachments = carried
            unrestored = missing
            noteNames(addressed(message))
            fromRule = FromRule.Account(message.accountId, listOf(message.fromAddr))
        }
    }

    /** Everything the cancelled send staged comes back; it counts as unsaved from the start, since the staged row is gone. */
    private fun applyRestoration() {
        val restored = restoration ?: throw ComposerError("The cancelled message could not be found.")
        val row = restored.row
        val (authored, splitQuote) = ComposeHtml.split(row.bodyHtml.orEmpty())
        update {
            restored.inlineImages.forEach { inlineImages[it.contentId] = it }
            recipients[RecipientField.To] = row.to
            recipients[RecipientField.Cc] = row.cc.orEmpty()
            recipients[RecipientField.Bcc] = row.bcc.orEmpty()
            subject = row.subject.orEmpty()
            loadBody(authored)
            quote = splitQuote
            quotedText =
                splitQuote
                    ?.let {
                        ComposeReply.draftQuotedText(row.bodyText, it.attribution).ifEmpty {
                            ComposeReply.quotedPlainText(it)
                        }
                    }.orEmpty()
            attachments = restored.attachments
            unrestored = restored.missing
            inReplyTo = row.inReplyTo
            references = row.references
            replacesMessageId = row.replacesMessageId
            row.replacesMessageId?.let { origin = ComposeOrigin(ComposeOrigin.Kind.Draft, it) }
            fromRule = FromRule.Account(row.accountId, listOf(row.fromAddr))
            holdsUnsavedRestore = true
            restoredLink?.let {
                outboxId = it.outboxId
                mayHaveArrived = it.mayHaveArrived
                earlierSent = it.earlierSent
            }
        }
    }

    private suspend fun messageAndQuote(
        messageId: String,
        keepInlineImages: Boolean = false,
    ) = coroutineScope {
        val message = async { backend.message(messageId) }
        val quote = async { backend.quote(messageId, keepInlineImages) }
        message.await() to quote.await()
    }

    /** The bytes of the images a reopened draft's body shows, under the content ids the body names them by. */
    private suspend fun downloadInline(
        messageId: String,
        summaries: List<com.frederikberg.mailverdict.contract.AttachmentSummary>,
    ): Pair<List<ComposeInlineImage>, List<String>> {
        val images = mutableListOf<ComposeInlineImage>()
        val missing = mutableListOf<String>()
        for (summary in summaries) {
            val contentId = summary.contentId ?: continue
            val name = summary.filename ?: "image"
            try {
                val raw = backend.attachment(messageId, summary.id)
                images += ComposeInlineImage(contentId, name, summary.contentType ?: raw.contentType, raw.data)
            } catch (_: ApiError) {
                missing += name
            }
        }
        return images to missing
    }

    private suspend fun download(
        messageId: String,
        summaries: List<com.frederikberg.mailverdict.contract.AttachmentSummary>,
    ): Pair<List<ComposeAttachment>, List<String>> {
        val carried = mutableListOf<ComposeAttachment>()
        val missing = mutableListOf<String>()
        for (summary in summaries) {
            val name = summary.filename ?: "attachment"
            try {
                val raw = backend.attachment(messageId, summary.id)
                carried += ComposeAttachment(name, summary.contentType ?: raw.contentType, raw.data)
            } catch (_: ApiError) {
                missing += name
            }
        }
        return carried to missing
    }

    private fun addressed(message: com.frederikberg.mailverdict.contract.MessageDetail): List<String?> =
        message.toAddrs?.addresses.orEmpty() + message.ccAddrs?.addresses.orEmpty()

    /** Whom an address belongs to, wherever a header says so. */
    private fun noteNames(headers: List<String?>) {
        headers.filterNotNull().filter { '<' in it }.forEach { header ->
            val address = ComposeAddresses.email(header).lowercase()
            val name = MailFormat.senderName(header)
            if (address.isNotEmpty() && name.isNotEmpty()) names[address] = name
        }
    }

    /** An unchanged body goes out as the HTML it came in as, unless that HTML carried images the parse turned into attachments. */
    private fun loadBody(html: String) {
        val parsed = ComposeHtmlParser.parse(html)
        document = parsed.document
        parsed.images.forEach { inlineImages[it.contentId] = it }
        loadedBody = if (html.isBlank() || parsed.images.isNotEmpty()) null else parsed.document to html
    }

    // Editing

    fun setSubject(value: String) = update { subject = value }

    /** What the editor holds now; normalized, so a body edited back to what it was is not unsaved. */
    fun setDocument(value: ComposeDocument) = update { document = value.normalized() }

    fun inlineImage(contentId: String): ComposeInlineImage? = synchronized(lock) { inlineImages[contentId] }

    /** Keeps a pasted image's bytes and answers the reference the editor shows it by. */
    fun addInlineImage(
        data: ByteArray,
        filename: String,
        contentType: String?,
    ): ComposeImageRef {
        val image = ComposeInlineImage(ComposeContentId.make(), filename, contentType, data)
        synchronized(lock) { inlineImages[image.contentId] = image }
        return ComposeImageRef(image.contentId)
    }

    /** Images a pasted piece of HTML carried as `data:` URIs, under the content ids its document references. */
    fun registerInlineImages(images: List<ComposeInlineImage>) =
        synchronized(lock) { images.forEach { inlineImages[it.contentId] = it } }

    fun showCcBcc() = update { showsCcBcc = true }

    fun selectFrom(key: String) = update { if (fromOptions.any { it.key == key }) selectedFromKey = key }

    fun recipientText(field: RecipientField): String = synchronized(lock) { recipientText[field].orEmpty() }

    /** A comma or semicolon, typed or pasted, commits what came before it. */
    fun setRecipientText(
        field: RecipientField,
        text: String,
    ) {
        update { recipientText[field] = text }
        if (',' in text || ';' in text) commitRecipientText(field)
    }

    /** Turns the field's text into recipients; whatever is not an address stays in the field with a note. */
    fun commitRecipientText(field: RecipientField) =
        update {
            val text = recipientText[field].orEmpty()
            if (text.isBlank()) {
                if (text.isNotEmpty()) recipientRevision++
                recipientText[field] = ""
                recipientNotes.remove(field)
            } else {
                val result = ComposeRecipients.commit(text, recipients(field))
                recipients[field] = result.recipients
                recipientText[field] = result.invalid.joinToString(", ")
                ComposeRecipients.invalidNote(result.invalid)?.let { recipientNotes[field] = it }
                    ?: recipientNotes.remove(field)
                if (field == RecipientField.To && result.recipients.isNotEmpty()) sendHint = null
                recipientRevision++
            }
        }

    /** A suggestion picked replaces whatever was typed to find it. */
    fun addRecipient(
        field: RecipientField,
        address: String,
        name: String? = null,
    ) = update {
        if (!name.isNullOrBlank()) names[address.lowercase()] = name
        val existing = recipients(field)
        if (existing.none { it.equals(address, ignoreCase = true) }) recipients[field] = existing + address
        recipientText[field] = ""
        recipientNotes.remove(field)
        if (field == RecipientField.To) sendHint = null
        recipientRevision++
    }

    fun removeRecipient(
        field: RecipientField,
        address: String,
    ) = update { recipients[field] = recipients(field).filter { it != address } }

    /** The chip goes to another field; a Cc or Bcc target is shown if it was hidden. */
    fun moveRecipient(
        from: RecipientField,
        to: RecipientField,
        address: String,
    ) = update {
        if (from == to) return@update
        recipients[from] = recipients(from).filter { it != address }
        if (recipients(to).none { it.equals(address, ignoreCase = true) }) recipients[to] = recipients(to) + address
        if (to != RecipientField.To) showsCcBcc = true
        if (to == RecipientField.To) sendHint = null
        recipientRevision++
    }

    /**
     * The chip goes back to being text in the field, after whatever was typed there, which becomes
     * chips first.
     */
    fun editRecipient(
        field: RecipientField,
        address: String,
    ) {
        commitRecipientText(field)
        update {
            recipients[field] = recipients(field).filter { it != address }
            recipientText[field] =
                listOf(recipientText[field].orEmpty(), address).filter { it.isNotEmpty() }.joinToString(", ")
            recipientRevision++
        }
    }

    fun addAttachments(added: List<ComposeAttachment>) = update { attachments = attachments + added }

    fun removeAttachment(id: String) = update { attachments = attachments.filter { it.id != id } }

    fun removeQuote() =
        update {
            quote = null
            quotedText = ""
            owedQuote = null
        }

    // Submitting

    /**
     * Send or Save Draft. The guard is checked and set before the first suspension, so a second tap
     * reaching this before the first request returns does nothing.
     */
    suspend fun submit(
        draft: Boolean,
        /** The person was asked whether to send it all the same, and said yes. */
        confirmed: Boolean = false,
    ): SubmitOutcome {
        synchronized(lock) {
            if (submitting || completed || phase != ComposerPhase.Editing) return SubmitOutcome.Ignored
            RecipientField.entries.forEach(::commitLocked)
            if (!draft) {
                if (recipientNotes.isNotEmpty()) return blocked()
                if (recipients(RecipientField.To).isEmpty()) {
                    sendHint = "Add at least one recipient"
                    return blocked()
                }
                if (earlierSent && !confirmed) {
                    publishLocked()
                    return SubmitOutcome.Confirm(SubmitOutcome.Question.SecondMessage)
                }
                if (mayHaveArrived && !confirmed) {
                    publishLocked()
                    return SubmitOutcome.Confirm(SubmitOutcome.Question.MayHaveArrived)
                }
            }
            submitting = true
            submitError = null
            phase = if (draft) ComposerPhase.Saving else ComposerPhase.Sending
        }
        publish()
        // On the phone before it leaves, its key with it: the answer may never come.
        synchronized(lock) {
            if (!draft && hasNetwork()) answerLost = true
            lastRecoveryWrite = null
        }
        saveRecoverySnapshot()
        return try {
            if (!hasNetwork()) throw ApiError.Transport("The server cannot be reached.")
            if (!draft && !confirmed && dealtWithElsewhere()) {
                update {
                    answerLost = false
                    backToEditing(null)
                }
                return SubmitOutcome.Confirm(SubmitOutcome.Question.DealtWithElsewhere)
            }
            settleWhatIsOwed()
            val input =
                synchronized(lock) { submission(draft) } ?: run {
                    val message = "Add an account before writing a message."
                    update { backToEditing(message) }
                    return SubmitOutcome.Blocked
                }
            val (request, uploads) = ComposeSubmission.build(input)
            val result = post(request, uploads)
            when (val refused = result.unaccepted) {
                is Unaccepted.GivenUp -> return givenUp(refused.row, draft)
                Unaccepted.TakenBack -> return takenBack(draft)
                is Unaccepted.Changed -> return changedSince(refused.wentOut, draft)
                null -> Unit
            }
            val answering =
                synchronized(lock) {
                    ServerLink(outboxId, mayHaveArrived, earlierSent).takeIf { it.outboxId != null || it.earlierSent }
                }
            answering?.let { it.outboxId?.let { id -> recovery?.markAnswered(id) } }
            update { completed = true }
            forgetKept()
            when (result) {
                is OutboxCreateResult.Pending -> {
                    answering?.let { onHeld(result.send.id, it) }
                    SubmitOutcome.Pending(result.send)
                }

                is OutboxCreateResult.Sent -> {
                    if (draft) SubmitOutcome.DraftSaved else SubmitOutcome.Sent
                }
            }
        } catch (e: ApiError) {
            if (e.isTakenBack) return takenBack(draft)
            val unreachable = e.isServerUnreachable
            // The server answered and said no: it holds nothing.
            if (!unreachable) {
                synchronized(lock) {
                    answerLost = false
                    lastRecoveryWrite = null
                }
            }
            if (draft && unreachable && keepOnPhone()) return SubmitOutcome.KeptOnPhone
            val message =
                when {
                    draft -> "Not saved: ${e.userMessage}"
                    unreachable && recovery != null ->
                        "Not sent. ${e.userMessage} Your mail stays on this phone; send it again later."
                    else -> "Not sent: ${e.userMessage}"
                }
            update { backToEditing(message) }
            SubmitOutcome.Failed(message)
        }
    }

    /** Put away on another device, which may well have sent it. What this phone itself answered is not asked about. */
    private suspend fun dealtWithElsewhere(): Boolean {
        val id = synchronized(lock) { outboxId } ?: return false
        if (id in recovery?.answered().orEmpty()) return false
        return backend.stillGivenUp(id) == false
    }

    /** The server answers a draft that was sent since with a 404; the message goes out without replacing it. */
    private suspend fun post(
        request: OutboxCreateRequest,
        uploads: List<OutboxUpload>,
    ): OutboxCreateResult =
        try {
            backend.submit(request, uploads)
        } catch (e: ApiError) {
            if (e.statusCode != NOT_FOUND || request.replacesMessageId == null) throw e
            backend.submit(request.copy(replacesMessageId = null), uploads)
        }

    /**
     * The key was answered with a message the server has given up: this mail was never sent, or may have been. It is
     * asked about where the old one may have arrived.
     */
    private fun givenUp(
        row: OutboxResponse,
        draft: Boolean,
    ): SubmitOutcome {
        val message =
            if (row.headline != null) {
                MAY_HAVE_ARRIVED
            } else {
                val why = mailServerProblem(row.errorClass, row.error)?.trimEnd('.')
                (if (draft) "Not saved" else "Not sent") + why?.let { ": $it" }.orEmpty() + "."
            }
        return keepUnaccepted(message, draft) {
            outboxId = row.id
            mayHaveArrived = mayHaveArrived || row.headline != null
        }
    }

    private fun takenBack(draft: Boolean): SubmitOutcome = keepUnaccepted(TAKEN_BACK, draft) {}

    private fun changedSince(
        wentOut: Boolean,
        draft: Boolean,
    ): SubmitOutcome =
        if (draft) {
            keepUnaccepted(EARLIER_DRAFT, draft) {}
        } else {
            val became = if (wentOut) "was sent" else "is on its way"
            keepUnaccepted("An earlier version of this message $became, without your latest changes. $KEPT", draft) {
                earlierSent = true
            }
        }

    /**
     * The mail stays here, and the next request of the same [draft] kind is one of its own. The other kind keeps its
     * key: a send still unanswered must not become a second message because a save was refused.
     */
    private fun keepUnaccepted(
        message: String,
        draft: Boolean,
        note: () -> Unit,
    ): SubmitOutcome {
        update {
            note()
            answerLost = false
            if (draft) draftKey = UUID.randomUUID().toString() else sendKey = UUID.randomUUID().toString()
            holdsUnsavedRestore = true
            lastRecoveryWrite = null
            backToEditing(message)
        }
        saveRecoverySnapshot()
        return SubmitOutcome.Failed(message)
    }

    private fun backToEditing(message: String?) {
        submitting = false
        phase = ComposerPhase.Editing
        submitError = message
    }

    /** What could not be read without a connection and has to be right before the mail goes out. */
    private suspend fun settleWhatIsOwed() {
        if (owesAddresses) {
            val book = freshAddresses()
            update {
                resolveFrom(book)
                owesAddresses = false
            }
        }
        val owed = synchronized(lock) { owedQuote } ?: return
        val html = backend.quote(owed.messageId)
        update {
            quote = ComposeQuote(html, owed.attribution)
            owedQuote = null
        }
    }

    /** Null while there is no address to send from. */
    private fun submission(draft: Boolean): SubmissionInput? {
        val from = selectedFrom() ?: return null
        if (draft) {
            val content = snapshot()
            if (lastDraft != null && lastDraft != content) draftKey = UUID.randomUUID().toString()
            lastDraft = content
        }
        return SubmissionInput(
            accountId = from.accountId,
            kind = if (draft) "draft" else "send",
            to = recipients(RecipientField.To),
            cc = recipients(RecipientField.Cc),
            bcc = recipients(RecipientField.Bcc),
            subject = subject,
            document = document,
            authoredHtml = loadedBody?.takeIf { it.first == document }?.second,
            quote = quote,
            quotedText = quotedText,
            inReplyTo = inReplyTo,
            references = references,
            identityId = from.identityId,
            replacesMessageId = replacesMessageId,
            attachments = attachments,
            inlineImages = inlineImages.toMap(),
            idempotencyKey = if (draft) draftKey else sendKey,
        )
    }

    /**
     * Leaving keeps what was written: unsaved work is saved as a draft, or stays on this phone while the server cannot
     * be reached. An untouched composer just closes, and touches no other mail kept on the phone.
     */
    suspend fun leave(): LeaveOutcome {
        val dirty = synchronized(lock) { dirtyLocked() }
        if (!dirty) {
            saveRecoverySnapshot()
            update { completed = true }
            return LeaveOutcome.Close(null)
        }
        // A draft would lose what this mail has to remember: the server's message it is the text of, an earlier
        // version that went out, or the key of a send that may have arrived.
        if (synchronized(lock) { outboxId != null || earlierSent || answerLost }) {
            return if (keepOnPhone()) LeaveOutcome.Close(KEPT_ON_PHONE) else LeaveOutcome.Stay(NO_ROOM)
        }
        return when (val outcome = submit(draft = true)) {
            SubmitOutcome.DraftSaved, SubmitOutcome.Sent, is SubmitOutcome.Pending -> LeaveOutcome.Close(DRAFT_SAVED)
            SubmitOutcome.KeptOnPhone -> LeaveOutcome.Close(KEPT_ON_PHONE)
            is SubmitOutcome.Failed -> LeaveOutcome.Stay(outcome.message)
            SubmitOutcome.Blocked, is SubmitOutcome.Confirm -> {
                LeaveOutcome.Stay(_state.value.submitError ?: "Not saved")
            }
            SubmitOutcome.Ignored -> LeaveOutcome.Close(null)
        }
    }

    /** The person said to throw this mail away: the one way out that sends nothing and keeps nothing. */
    fun discard() {
        update { completed = true }
        forgetKept()
    }

    /** Closes with the text kept on this phone. False where it could not be written: the composer then holds the only copy. */
    fun keepOnPhone(): Boolean {
        val recovery = recovery ?: return false
        return try {
            recovery.write(keptId, synchronized(lock) { content() }, isKnown = true)
            update { completed = true }
            true
        } catch (_: IOException) {
            update { submitError = NO_ROOM }
            false
        }
    }

    // Recovery

    private var recoveryJob: Job? = null

    /** Writes the snapshot every [recoveryIntervalMs] while there is something unsaved, until [stop]. */
    fun startRecovery() {
        if (recovery == null || recoveryJob != null) return
        recoveryJob =
            scope.launch {
                while (isActive) {
                    delay(recoveryIntervalMs)
                    saveRecoverySnapshot()
                }
            }
    }

    fun stop() {
        recoveryJob?.cancel()
    }

    /**
     * Also called when the app goes to the background and when the composer leaves the screen for whatever reason. Writes
     * only what changed since the last write; a mail the person emptied again leaves nothing.
     */
    fun saveRecoverySnapshot() {
        val recovery = recovery ?: return
        val content =
            synchronized(lock) {
                if (completed || !isOpenForWriting()) return
                if (!dirtyLocked()) return forgetKept()
                val now = snapshot()
                if (now == lastRecoveryWrite) return
                lastRecoveryWrite = now
                hasKept = true
                content()
            }
        try {
            recovery.write(keptId, content)
        } catch (_: IOException) {
            // Tried again a second later.
            synchronized(lock) { lastRecoveryWrite = null }
        }
    }

    private fun forgetKept() {
        if (!hasKept) return
        recovery?.clear(keptId)
        hasKept = false
        lastRecoveryWrite = null
    }

    private fun content() =
        RecoveryContent(
            to = recipients(RecipientField.To),
            cc = recipients(RecipientField.Cc),
            bcc = recipients(RecipientField.Bcc),
            recipientText = snapshot().recipientText,
            names = names.toMap(),
            subject = subject,
            document = document,
            quote = quote,
            quotedText = quotedText,
            owedQuote = owedQuote,
            attachments = attachments,
            inlineImages = document.referencedContentIds.mapNotNull { inlineImages[it] },
            unrestored = unrestored,
            origin = origin,
            from = selectedFrom(),
            accountId = (fromRule as? FromRule.Account)?.accountId,
            inReplyTo = inReplyTo,
            references = references,
            replacesMessageId = replacesMessageId,
            sendKey = sendKey,
            outboxId = outboxId,
            mayHaveArrived = mayHaveArrived,
            answerLost = answerLost,
            earlierSent = earlierSent,
        )

    /** Goes on with the mail on offer. Whatever was typed here meanwhile stays on the phone as a mail of its own. */
    fun restoreOffered() {
        val offer = _state.value.kept as? KeptNotice.Offered ?: return
        val content = recovery?.read(offer.id)
        if (content == null) {
            dismissKept()
            return
        }
        saveRecoverySnapshot()
        update { adopt(offer.id, content, null) }
    }

    fun dismissKept() = update { kept = null }

    private fun adopt(
        id: String,
        content: RecoveryContent,
        notice: KeptNotice?,
    ) {
        keptId = id
        hasKept = true
        recipients[RecipientField.To] = content.to
        recipients[RecipientField.Cc] = content.cc
        recipients[RecipientField.Bcc] = content.bcc
        recipientText = content.recipientText.toMutableMap()
        recipientNotes = mutableMapOf()
        names += content.names
        subject = content.subject
        content.inlineImages.forEach { inlineImages[it.contentId] = it }
        document = content.document.normalized()
        loadedBody = null
        quote = content.quote
        quotedText = content.quotedText
        owedQuote = content.owedQuote
        attachments = content.attachments
        unrestored = content.unrestored
        origin = content.origin
        inReplyTo = content.inReplyTo
        references = content.references
        replacesMessageId = content.replacesMessageId
        content.sendKey?.let { sendKey = it }
        outboxId = content.outboxId
        mayHaveArrived = content.mayHaveArrived
        answerLost = content.answerLost
        earlierSent = content.earlierSent
        content.from?.let { from -> if (fromOptions.none { it.key == from.key }) fromOptions = listOf(from) }
        selectedFromKey = content.from?.key ?: selectedFromKey
        fromRule =
            content.accountId?.let { FromRule.Account(it, listOf(content.from?.address)) }
                ?: FromRule.Any(listOf(content.from?.accountId))
        showsCcBcc = showsCcBcc || content.cc.isNotEmpty() || content.bcc.isNotEmpty()
        holdsUnsavedRestore = true
        kept = notice
        lastRecoveryWrite = snapshot()
        textRevision++
        recipientRevision++
    }

    // State

    private fun recipients(field: RecipientField) = recipients[field].orEmpty()

    private fun selectedFrom(): FromAddress? =
        fromOptions.firstOrNull { it.key == selectedFromKey } ?: fromOptions.firstOrNull()

    private fun snapshot() =
        Snapshot(
            recipients.filterValues { it.isNotEmpty() },
            subject,
            document,
            attachments.map { it.id },
            quote,
            recipientText.mapValues { it.value.trim() }.filterValues { it.isNotEmpty() },
            owedQuote,
        )

    private fun isOpenForWriting() =
        phase == ComposerPhase.Editing || phase == ComposerPhase.Sending || phase == ComposerPhase.Saving

    private fun dirtyLocked(): Boolean {
        if (completed || !isOpenForWriting()) return false
        return holdsUnsavedRestore || snapshot() != baseline
    }

    private fun commitLocked(field: RecipientField) {
        val text = recipientText[field].orEmpty()
        if (text.isBlank()) return
        val result = ComposeRecipients.commit(text, recipients(field))
        recipients[field] = result.recipients
        recipientText[field] = result.invalid.joinToString(", ")
        ComposeRecipients.invalidNote(result.invalid)?.let { recipientNotes[field] = it }
            ?: recipientNotes.remove(field)
        recipientRevision++
    }

    private fun blocked(): SubmitOutcome {
        publishLocked()
        return SubmitOutcome.Blocked
    }

    private inline fun update(block: () -> Unit) {
        synchronized(lock) {
            block()
            publishLocked()
        }
    }

    private fun publish() = synchronized(lock) { publishLocked() }

    private fun publishLocked() {
        val trimmed = subject.trim()
        _state.value =
            ComposerState(
                phase = phase,
                title =
                    when {
                        origin.kind == ComposeOrigin.Kind.Draft -> DRAFT_TITLE
                        trimmed.isEmpty() -> NEW_TITLE
                        else -> trimmed
                    },
                recipients = recipients.toMap(),
                recipientNotes = recipientNotes.toMap(),
                showsCcBcc = showsCcBcc,
                fromOptions = fromOptions,
                selectedFrom = selectedFrom(),
                subject = subject,
                document = document,
                quote = quote,
                quotePreview =
                    if (quote ==
                        _state.value.quote
                    ) {
                        _state.value.quotePreview
                    } else {
                        quote?.html?.let(ComposeHtml::toText).orEmpty()
                    },
                attachments = attachments,
                unrestoredAttachments = unrestored,
                submitError = submitError,
                sendHint = sendHint,
                kept = kept,
                owesQuote = owedQuote != null,
                mayHaveArrived = mayHaveArrived,
                earlierSent = earlierSent,
                isDirty = dirtyLocked(),
                textRevision = textRevision,
                recipientRevision = recipientRevision,
            )
    }

    companion object {
        const val NEW_TITLE = "New message"
        const val DRAFT_TITLE = "Draft"
        const val DRAFT_SAVED = "Draft saved"
        const val MAY_HAVE_ARRIVED =
            "This message may have been sent already. Check with the recipient before sending it again."
        const val EARLIER_SENT =
            "An earlier version of this message went out without your latest changes. " +
                "Sending this one sends a second message."
        private const val KEPT = "Your text is kept."
        const val TAKEN_BACK = "Not sent: this message was taken back before it went out. $KEPT"
        const val EARLIER_DRAFT =
            "An earlier version was saved as a draft, without your latest changes. $KEPT Save it once more."
        private const val NOT_FOUND = 404
        const val KEPT_ON_PHONE = "Kept on this phone, on Mailboxes"
        private const val NOT_KEPT = "This message is no longer kept on this phone."
        private const val NO_ROOM = "This phone could not keep the message. Free some space and try again."
        const val RECOVERY_INTERVAL_MS = 1_000L
    }
}

private fun ComposeIntent.Kind.origin(): ComposeOrigin =
    when (this) {
        is ComposeIntent.Kind.Reply -> ComposeOrigin(ComposeOrigin.Kind.Reply, messageId)
        is ComposeIntent.Kind.ReplyAll -> ComposeOrigin(ComposeOrigin.Kind.ReplyAll, messageId)
        is ComposeIntent.Kind.Forward -> ComposeOrigin(ComposeOrigin.Kind.Forward, messageId)
        is ComposeIntent.Kind.Draft -> ComposeOrigin(ComposeOrigin.Kind.Draft, messageId)
        else -> ComposeOrigin()
    }

class ComposerError(
    message: String,
) : Exception(message)
