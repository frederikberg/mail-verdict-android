package com.frederikberg.mailverdict.kit.reader

import com.frederikberg.mailverdict.contract.BodyAppearance
import com.frederikberg.mailverdict.contract.MessageDetail
import com.frederikberg.mailverdict.contract.ThreadResponse
import com.frederikberg.mailverdict.kit.actions.ActionContext
import com.frederikberg.mailverdict.kit.actions.ActionQueue
import com.frederikberg.mailverdict.kit.actions.IntentProjection
import com.frederikberg.mailverdict.kit.actions.IntentRequest
import com.frederikberg.mailverdict.kit.actions.TriageAction
import com.frederikberg.mailverdict.kit.actions.TriageRequests
import com.frederikberg.mailverdict.kit.actions.UiAction
import com.frederikberg.mailverdict.kit.api.getMessage
import com.frederikberg.mailverdict.kit.api.getThread
import com.frederikberg.mailverdict.kit.api.listFolders
import com.frederikberg.mailverdict.kit.api.sendSpamFeedback
import com.frederikberg.mailverdict.kit.cache.NoOfflineCache
import com.frederikberg.mailverdict.kit.cache.OfflineCache
import com.frederikberg.mailverdict.kit.calendar.InvitationBackend
import com.frederikberg.mailverdict.kit.calendar.InvitationStore
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Every call the reader makes that is not a queued mail action. */
interface ReaderBackend {
    suspend fun thread(messageId: String): ThreadResponse

    /** One message with its remote images included, for the per-message "show images". */
    suspend fun messageWithImages(messageId: String): MessageDetail

    /** Special-use role by folder id, so the reader knows Trash and Junk. */
    suspend fun folderRoles(accountId: String): Map<String, String?>

    /** Tells the spam filter it was right or wrong; the server files the message accordingly. */
    suspend fun sendFeedback(
        accountId: String,
        messageId: String,
        isSpam: Boolean,
    )
}

/** [appearance] is the form every body is asked for in, so a body read again with its images matches the rest. */
class ApiReaderBackend(
    private val api: ApiClient,
    private val appearance: BodyAppearance,
) : ReaderBackend {
    override suspend fun thread(messageId: String) = api.getThread(messageId, appearance = appearance)

    override suspend fun messageWithImages(messageId: String) =
        api.getMessage(messageId, loadImages = true, appearance = appearance)

    override suspend fun folderRoles(accountId: String) =
        api
            .listFolders(
                accountId,
            ).associate { it.id to it.specialUse }

    override suspend fun sendFeedback(
        accountId: String,
        messageId: String,
        isSpam: Boolean,
    ) {
        api.sendSpamFeedback(accountId, messageId, isSpam)
    }
}

/** What reading a page marks read. A mail nobody saw is never marked read: the opened one counts when its page settles, every other once it was on the screen. */
object ReaderReadPolicy {
    /**
     * The opened message is marked read when its page settles, except a draft (about to be edited, not
     * read) and the one message someone explicitly marked unread while looking at it: otherwise the
     * reader would undo that action the moment it lands.
     */
    fun shouldMarkRead(
        message: MessageDetail,
        explicitlyUnreadId: String?,
    ): Boolean = !message.isDraft && !message.isSeen && message.id != explicitlyUnreadId

    /**
     * What a page starts with unfolded beside the opened mail: the unread mails its row counts, which are the ones in
     * the row's own folders ([folderIds], empty where a row is a single mail). The newest [MAX_UNFOLDED] of them, since each unfolded body is a page of its own; an older
     * one stays folded and marked. [thread] is oldest first.
     */
    fun unreadToUnfold(
        thread: List<MessageDetail>,
        openedId: String,
        folderIds: Set<String>,
    ): Set<String> =
        thread
            .filter { it.folderId in folderIds && !it.isSeen && it.id != openedId && !it.isDraft }
            .takeLast(MAX_UNFOLDED)
            .mapTo(LinkedHashSet()) { it.id }

    const val MAX_UNFOLDED = 8
}

/**
 * One conversation in the reader: newest message first, the opened one and what is unread expanded, every other
 * collapsed to a fixed header.
 * A read the server cannot answer falls back to the conversation saved when it was last opened.
 *
 * Marking read and every action on a message go through the [actions] queue, and what the reader
 * shows is the server's messages with the queue's outstanding intents applied, so an action shows at
 * once and no read landing meanwhile can undo it.
 *
 * A store built for a page beside the one being read loads without marking anything read; [settle]
 * is what the pager calls once the person has actually landed on it.
 */
class ReaderStore(
    private val openedId: String,
    /** Folders the opened row counts its conversation in, whose unread mails unfold; empty where a row is one mail. */
    private val folderIds: Set<String>,
    private val backend: ReaderBackend,
    private val cache: OfflineCache = NoOfflineCache,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val actions: ActionQueue? = null,
    private val scope: CoroutineScope? = null,
    /** False for a page the pager has laid out beside the current one: nothing is marked read until [settle]. */
    settled: Boolean = true,
    /** Where a message carrying a calendar invitation reads its card from; none, no cards. */
    private val invitationBackend: InvitationBackend? = null,
) {
    private val _state = MutableStateFlow(ReaderState(openedId = openedId, expandedIds = setOf(openedId)))
    val state: StateFlow<ReaderState> = _state.asStateFlow()

    private val lock = Any()
    private var thread: List<MessageDetail> = emptyList()
    private var readAt = 0
    private var imagesLoaded: Set<String> = emptySet()
    private var explicitlyUnreadId: String? = null
    private var settled = settled
    private var loadedFromServer: ThreadResponse? = null

    /** Unfolded mails the person had in front of them; marked read once the page is settled and read from the server. */
    private val onScreen = LinkedHashSet<String>()
    private val known = HashSet<String>()

    private val _invitations = MutableStateFlow<Map<String, InvitationStore>>(emptyMap())

    /** One card per message of the conversation that carries a calendar invitation. */
    val invitations: StateFlow<Map<String, InvitationStore>> = _invitations.asStateFlow()

    init {
        val queue = actions
        if (queue != null && scope != null) scope.launch { queue.state.collect { rebuild() } }
    }

    suspend fun load() {
        _state.update { it.copy(phase = ReaderPhase.Loading, notice = null) }
        val sequence = actions?.state?.value?.sequence ?: 0
        try {
            val thread = backend.thread(openedId)
            install(thread, savedAtMs = null, readAt = sequence)
            runCatching { cache.saveConversation(openedId, thread) }
            loadFolderRoles(thread)
            val markNow =
                synchronized(lock) {
                    loadedFromServer = thread
                    this.settled
                }
            if (markNow) markRead(thread)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val saved = if (e.isServerUnreachable()) cache.conversation(openedId) else null
            if (saved != null) {
                install(saved.thread, saved.savedAtMs, readAt = 0)
            } else {
                _state.update { it.copy(phase = ReaderPhase.Failed(e.userMessage())) }
            }
        }
    }

    private fun install(
        response: ThreadResponse,
        savedAtMs: Long?,
        readAt: Int,
    ) {
        synchronized(lock) {
            thread = response.messages
            this.readAt = readAt
        }
        val arrived = synchronized(lock) { response.messages.filter { known.add(it.id) } }
        startInvitations(response)
        val primary = response.messages.firstOrNull { it.id == openedId } ?: response.messages.lastOrNull()
        _state.update {
            it.copy(
                phase = ReaderPhase.Loaded,
                subject = primary?.subject?.takeIf(String::isNotBlank) ?: "(no subject)",
                savedCopyAtMs = savedAtMs,
                expandedIds = it.expandedIds + ReaderReadPolicy.unreadToUnfold(arrived, openedId, folderIds),
                newIds = it.newIds + arrived.filter { m -> !m.isSeen && !m.isDraft }.map { m -> m.id },
            )
        }
        rebuild()
    }

    /** The messages as the person sees them: the server's, with the queue's outstanding intents applied. */
    private fun rebuild() {
        // Read inside the update: it runs again when something else was published meanwhile, and must not put
        // what it read before over that.
        _state.update { state ->
            val (messages, intents, sequence) =
                synchronized(lock) {
                    Triple(
                        thread,
                        actions
                            ?.state
                            ?.value
                            ?.intents
                            .orEmpty(),
                        readAt,
                    )
                }
            if (messages.isEmpty()) return@update state
            state.copy(
                messages =
                    messages.asReversed().map {
                        ReaderMessages.make(IntentProjection.message(it, intents, sequence), it.id in imagesLoaded)
                    },
            )
        }
    }

    /**
     * The person landed on this page: what reading it marks read is marked now, or as soon as the
     * conversation has loaded. A copy from the offline cache never marks anything.
     */
    fun settle() {
        val thread =
            synchronized(lock) {
                if (settled) return
                settled = true
                loadedFromServer
            }
        // The page was read before the person came to it: what they have read since, on the page before, is not new here.
        _state.update { state ->
            state.copy(newIds = state.messages.filter { it.isUnread && !it.isDraft }.mapTo(LinkedHashSet()) { it.id })
        }
        thread?.let(::markRead)
    }

    /** Reads every invitation card of the conversation again: the calendar side changed. */
    fun reloadInvitations() {
        val scope = scope ?: return
        _invitations.value.values.forEach { scope.launch { it.load() } }
    }

    private fun startInvitations(response: ThreadResponse) {
        val backend = invitationBackend ?: return
        val scope = scope ?: return
        val carrying = response.messages.filter { InvitationStore.carriesInvitation(it.attachments) }
        if (carrying.isEmpty()) return
        val added = mutableListOf<InvitationStore>()
        _invitations.update { current ->
            added.clear()
            current +
                carrying.filter { it.id !in current }.associate { message ->
                    message.id to InvitationStore(message.id, backend).also(added::add)
                }
        }
        added.forEach { scope.launch { it.load() } }
    }

    private suspend fun loadFolderRoles(response: ThreadResponse) {
        val accountId = response.messages.firstOrNull()?.accountId ?: return
        val roles = runCatching { backend.folderRoles(accountId) }.getOrNull() ?: return
        _state.update { it.copy(folderRoles = roles) }
    }

    private fun markRead(response: ThreadResponse) {
        val queue = actions ?: return
        val opened = response.messages.firstOrNull { it.id == openedId } ?: return
        if (ReaderReadPolicy.shouldMarkRead(opened, explicitlyUnreadId)) {
            queue.enqueue(IntentRequest(opened.accountId, TriageAction.MarkRead, listOf(opened.id)))
        }
        synchronized(lock) { onScreen.toList() }.forEach(::markSeen)
    }

    /** The person had the unfolded [messageId] in front of them. Counts once: marked unread afterwards, it stays unread. */
    fun wasOnScreen(messageId: String) {
        val counts =
            synchronized(lock) { onScreen.add(messageId) && settled && loadedFromServer != null }
        if (counts) markSeen(messageId)
    }

    private fun markSeen(messageId: String) {
        val queue = actions ?: return
        val message = synchronized(lock) { thread.firstOrNull { it.id == messageId } } ?: return
        if (message.id != openedId && ReaderReadPolicy.shouldMarkRead(message, explicitlyUnreadId)) {
            queue.enqueue(IntentRequest(message.accountId, TriageAction.MarkRead, listOf(message.id)))
        }
    }

    // Actions

    /** What the menu offers for [messageId]. */
    fun actionContext(messageId: String): ActionContext? {
        val message = _state.value.messages.firstOrNull { it.id == messageId } ?: return null
        val roles = _state.value.folderRoles
        return ActionContext(
            isRead = !message.isUnread,
            isStarred = message.isFlagged,
            isInTrash = roles[message.folderId] == "trash",
            isInJunk = roles[message.folderId] == "junk",
            isInGlacier = message.isGlacier,
            verdictIsSpam = message.isSpam,
            isDraft = message.isDraft,
            isInArchive = roles[message.folderId] == "archive",
            conversationMails = members(message.folderId).size.coerceAtLeast(1),
        )
    }

    /** The mails of the conversation in one folder, which is what an action on the conversation takes. */
    private fun members(folderId: String): List<MessageDetail> =
        synchronized(lock) { thread.filter { it.folderId == folderId && !it.isGlacier && !it.isDraft } }

    /** Every mail an action on the conversation of [messageId] takes along. */
    fun takenWith(messageId: String): Set<String> =
        folderOf(messageId)?.let { folder -> members(folder).mapTo(HashSet()) { it.id } }.orEmpty()

    /** The folder [messageId] is in, where a move does nothing. */
    fun folderOf(messageId: String): String? =
        _state.value.messages
            .firstOrNull { it.id == messageId }
            ?.folderId

    fun accountOf(messageId: String): String? =
        synchronized(
            lock,
        ) { thread.firstOrNull { it.id == messageId }?.accountId }

    /**
     * Hands [action] on [messageId], or on its whole conversation, to the queue, and says what it did with an Undo where
     * one applies. True when the message leaves its folder, so the reader has nothing left to show.
     */
    fun perform(
        action: UiAction,
        messageId: String,
        targetFolderId: String? = null,
        targetName: String? = null,
        toGlacier: Boolean = false,
    ): Boolean {
        val queue = actions ?: return false
        val detail = synchronized(lock) { thread.firstOrNull { it.id == messageId } } ?: return false
        val request =
            if (action.ofConversation) {
                TriageRequests.forConversation(detail, members(detail.folderId), action, targetFolderId)
            } else {
                TriageRequests.forMessage(detail, action, targetFolderId)
            } ?: return false
        // The one message someone marked unread while looking at it is not marked read again by the reader.
        if (action == UiAction.MarkUnread) explicitlyUnreadId = messageId
        if (action == UiAction.MarkRead) {
            if (explicitlyUnreadId == messageId) explicitlyUnreadId = null
            _state.update { it.copy(newIds = it.newIds - messageId) }
        }
        val id = queue.enqueue(request)
        val several = synchronized(lock) { thread.count { !it.isDraft } } > 1
        val subject =
            when {
                action.ofConversation -> "Conversation"
                several -> "This mail"
                else -> null
            }
        TriageRequests.undoNotice(request.action, targetName = targetName, subject = subject)?.let {
            if (toGlacier) queue.say(it) else queue.offerUndo(it, listOf(id))
        }
        return request.action.removesFromList
    }

    /**
     * Rules [messageId] spam or not. Spam files it in Junk and not spam takes it out of there, like Move to Junk and
     * back, Undo included; a ruling that moves nothing only says that it was made. [ruled] hears of a ruling taken, and
     * the answer is whether the message leaves its folder.
     */
    suspend fun rule(
        messageId: String,
        confirming: Boolean,
        ruled: () -> Unit,
    ): Boolean {
        val message = _state.value.messages.firstOrNull { it.id == messageId } ?: return false
        val spam = (message.isSpam ?: return false) == confirming
        val inJunk = _state.value.folderRoles[message.folderId] == "junk"
        if (spam != inJunk) {
            ruled()
            return perform(if (spam) UiAction.MoveToJunk else UiAction.NotJunk, messageId)
        }
        if (sendVerdictFeedback(messageId, spam)) ruled()
        return false
    }

    /** Returns whether the server took the ruling. */
    private suspend fun sendVerdictFeedback(
        messageId: String,
        isSpam: Boolean,
    ): Boolean {
        val accountId = accountOf(messageId) ?: return false
        return try {
            backend.sendFeedback(accountId, messageId, isSpam)
            _state.update { it.copy(notice = if (isSpam) "Marked as spam" else "Marked as not spam") }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(notice = "Could not send feedback: ${e.userMessage()}") }
            false
        }
    }

    fun toggleExpanded(messageId: String) {
        _state.update {
            it.copy(
                expandedIds =
                    if (messageId in
                        it.expandedIds
                    ) {
                        it.expandedIds - messageId
                    } else {
                        it.expandedIds + messageId
                    },
            )
        }
    }

    fun showFullBody(messageId: String) {
        _state.update { it.copy(fullBodyIds = it.fullBodyIds + messageId) }
    }

    /** Re-reads one message with its remote images included, for this message only. */
    suspend fun loadImages(messageId: String) {
        try {
            val detail = backend.messageWithImages(messageId)
            synchronized(lock) {
                imagesLoaded = imagesLoaded + messageId
                thread = thread.map { if (it.id == messageId) detail else it }
            }
            rebuild()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(notice = "Could not load images: ${e.userMessage()}") }
        }
    }

    /**
     * The open mail left its list without anybody's doing here. It stays, read anew where the server still has it, and
     * the person is told where it went; a mail that only got a newer row in the list went nowhere.
     */
    suspend fun leftItsList() {
        val before = folderOf(openedId)
        val sequence = actions?.state?.value?.sequence ?: 0
        val response =
            try {
                backend.thread(openedId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if ((e as? ApiError)?.statusCode == 404) reportNotice(MOVED_OR_DELETED)
                return
            }
        val now = response.messages.firstOrNull { it.id == openedId }?.folderId
        if (now == null) return reportNotice(MOVED_OR_DELETED)
        install(response, savedAtMs = null, readAt = sequence)
        if (before == null || now == before) return
        reportNotice(
            when (_state.value.folderRoles[now]) {
                "trash" -> "This mail was moved to Trash elsewhere"
                "archive" -> "This mail was moved to Archive elsewhere"
                "junk" -> "This mail was moved to Junk elsewhere"
                "inbox" -> "This mail was moved to Inbox elsewhere"
                else -> "This mail was moved to another folder elsewhere"
            },
        )
    }

    fun reportNotice(text: String) {
        _state.update { it.copy(notice = text) }
    }

    fun dismissNotice() {
        _state.update { it.copy(notice = null) }
    }

    private fun Throwable.userMessage(): String =
        (this as? ApiError)?.userMessage ?: message.orEmpty().ifBlank { "Something went wrong." }

    private fun Throwable.isServerUnreachable(): Boolean = this is ApiError && isServerUnreachable

    private companion object {
        const val MOVED_OR_DELETED = "This mail was moved or deleted elsewhere"
    }
}
