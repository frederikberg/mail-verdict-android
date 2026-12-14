package com.frederikberg.mailverdict.kit.assistant

import com.frederikberg.mailverdict.contract.AssistantItem
import com.frederikberg.mailverdict.contract.AssistantState
import com.frederikberg.mailverdict.contract.ChatCreateRequest
import com.frederikberg.mailverdict.contract.ChatDetail
import com.frederikberg.mailverdict.contract.ChatSecretState
import com.frederikberg.mailverdict.contract.ChatStarter
import com.frederikberg.mailverdict.contract.ChatStatus
import com.frederikberg.mailverdict.contract.ItemAnswerRequest
import com.frederikberg.mailverdict.contract.ItemDetails
import com.frederikberg.mailverdict.contract.ItemUndoRequest
import com.frederikberg.mailverdict.contract.MessageCreateRequest
import com.frederikberg.mailverdict.contract.SecretInput
import com.frederikberg.mailverdict.contract.SendPreviewItem
import com.frederikberg.mailverdict.kit.api.answerAssistantItem
import com.frederikberg.mailverdict.kit.api.cancelPendingSend
import com.frederikberg.mailverdict.kit.api.compactAssistantChat
import com.frederikberg.mailverdict.kit.api.createAssistantChat
import com.frederikberg.mailverdict.kit.api.deleteAssistantChat
import com.frederikberg.mailverdict.kit.api.deleteAssistantSecret
import com.frederikberg.mailverdict.kit.api.getAssistantAttachment
import com.frederikberg.mailverdict.kit.api.getAssistantChat
import com.frederikberg.mailverdict.kit.api.getAssistantItemDetails
import com.frederikberg.mailverdict.kit.api.listAssistantItems
import com.frederikberg.mailverdict.kit.api.renameAssistantChat
import com.frederikberg.mailverdict.kit.api.sendAssistantMessage
import com.frederikberg.mailverdict.kit.api.setAssistantSecret
import com.frederikberg.mailverdict.kit.api.stopAssistantChat
import com.frederikberg.mailverdict.kit.api.undoAssistantReceipt
import com.frederikberg.mailverdict.kit.api.uploadAssistantAttachment
import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.net.RawBody
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import com.frederikberg.mailverdict.kit.orders.OrderUploadFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.util.UUID

/** A file picked for the next message: its bytes until the server holds it, then also its [attachmentId]. */
class AssistantComposerFile(
    val filename: String,
    val contentType: String,
    val data: ByteArray,
    val attachmentId: String? = null,
    val id: String = UUID.randomUUID().toString(),
)

/** One chat as its screen reads it. */
data class AssistantChatState(
    /** Null until the chat exists: a new chat is opened by its first message. */
    val chat: ChatDetail? = null,
    val transcript: AssistantTranscript = AssistantTranscript(),
    /** The chat's change counter as last read or heard; a catch-up asks for what came after it. */
    val version: Int = 0,
    /** Whether older items exist above the oldest one held. */
    val hasOlder: Boolean = false,
    val isLoadingOlder: Boolean = false,
    val isLoading: Boolean = false,
    val hasLoaded: Boolean = false,
    val errorMessage: String? = null,
    /** Items with an answer or undo on its way, so their buttons wait for it. */
    val busyItems: Set<String> = emptySet(),
    val isSending: Boolean = false,
    /** Files picked for the next message, in the order picked; sent with it, kept when it is refused. */
    val files: List<AssistantComposerFile> = emptyList(),
    /** The chat was deleted, here or on another device. */
    val isDeleted: Boolean = false,
) {
    val items: List<AssistantItem> get() = transcript.items

    /** Whether the assistant is working, which is when Stop is offered instead of Send. */
    val isRunning: Boolean get() = chat?.status == ChatStatus.Running

    /** Whether something waits for an answer: a message sent now declines it. */
    val isWaiting: Boolean get() = chat?.status == ChatStatus.Waiting
}

/**
 * One chat with the assistant: its items, kept current from the live stream, and everything the person
 * can do in it. Nothing here composes what the server writes: items arrive whole and are only merged.
 *
 * A chat opened from a starter does not exist until its first message: [send] then creates it, with the
 * starter and any [initialSecrets], and the store carries on as that chat.
 */
class AssistantChatStore(
    private val api: ApiClient,
    private val scope: CoroutineScope,
    chatId: String?,
    private val starter: ChatStarter = ChatStarter(),
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    private val _state = MutableStateFlow(AssistantChatState(hasLoaded = chatId == null))
    val state: StateFlow<AssistantChatState> = _state.asStateFlow()

    @Volatile
    var chatId: String? = chatId
        private set

    /** Reads the chat and its newest page. Keeps what is on screen when the read fails, and says so. */
    suspend fun load() {
        val id = chatId ?: return
        _state.update { it.copy(isLoading = !it.hasLoaded, errorMessage = null) }
        try {
            val (chat, page) =
                coroutineScope {
                    val chat = async { api.getAssistantChat(id) }
                    val page = async { api.listAssistantItems(id, limit = PAGE) }
                    chat.await() to page.await()
                }
            _state.update {
                val transcript = it.transcript.merge(page.items)
                it.copy(
                    chat = chat,
                    transcript = transcript,
                    version = maxOf(it.version, page.version),
                    hasOlder = if (it.hasLoaded) it.hasOlder else page.hasMore,
                    isLoading = false,
                    hasLoaded = true,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiError) {
            if (e.statusCode == 404) {
                _state.update { it.copy(isLoading = false, isDeleted = true) }
            } else {
                _state.update { it.copy(isLoading = false, errorMessage = AssistantRefusal.message(e)) }
            }
        }
    }

    /** Pages back from the oldest item held. */
    suspend fun loadOlder() {
        val id = chatId ?: return
        val current = _state.value
        val before = current.transcript.oldestSeq ?: return
        if (!current.hasOlder || current.isLoadingOlder) return
        _state.update { it.copy(isLoadingOlder = true) }
        try {
            val page = api.listAssistantItems(id, beforeSeq = before, limit = PAGE)
            _state.update {
                it.copy(transcript = it.transcript.merge(page.items), hasOlder = page.hasMore, isLoadingOlder = false)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiError) {
            _state.update { it.copy(isLoadingOlder = false, errorMessage = AssistantRefusal.message(e)) }
        }
    }

    /** Asks for everything changed after the version held: after a resync, a reconnect or a refused answer. */
    suspend fun catchUp() {
        val id = chatId ?: return
        if (!_state.value.hasLoaded) return load()
        try {
            val (chat, page) =
                coroutineScope {
                    val chat = async { api.getAssistantChat(id) }
                    val page = async { api.listAssistantItems(id, sinceVersion = _state.value.version) }
                    chat.await() to page.await()
                }
            _state.update {
                it.copy(
                    chat = chat,
                    transcript = it.transcript.merge(page.items),
                    version = maxOf(it.version, page.version),
                    errorMessage = null,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiError) {
            if (e.statusCode == 404) _state.update { it.copy(isDeleted = true) }
        }
    }

    /**
     * Holds [file] for the next message, or answers why it cannot go with one: the kinds and the size
     * [limits] names (the assistant's state, null while unread), and [MAX_FILES] per message.
     */
    fun attach(
        file: OrderUploadFile,
        limits: AssistantState?,
    ): String? {
        val name = file.filename
        val refusal =
            when {
                _state.value.files.size >= MAX_FILES -> "At most $MAX_FILES files can go with one message."
                limits != null &&
                    limits.attachmentContentTypes.isNotEmpty() &&
                    file.contentType !in limits.attachmentContentTypes ->
                    "$name cannot be attached: only images and PDFs can."
                limits != null && file.data.size > limits.maxAttachmentBytes -> {
                    val megabytes = maxOf(1, Math.round(limits.maxAttachmentBytes / 1_000_000.0))
                    "$name is too large to attach (at most $megabytes MB)."
                }
                else -> null
            }
        if (refusal == null) {
            _state.update { it.copy(files = it.files + AssistantComposerFile(name, file.contentType, file.data)) }
        }
        return refusal
    }

    /** Takes a picked file off the next message. */
    fun removeFile(id: String) = _state.update { state -> state.copy(files = state.files.filterNot { it.id == id }) }

    /** The bytes of a file a message of this chat carries. */
    suspend fun attachment(attachmentId: String): RawBody {
        val id = chatId ?: throw ApiError.Http(404, "no chat")
        return api.getAssistantAttachment(id, attachmentId)
    }

    /**
     * Says [text], with the files picked for it. A new chat is created by it, with the starter and
     * [initialSecrets]. [clientId] is the same for every retry of one message, so a repeat after a lost
     * answer is not stored twice. The caller empties its field only on [WriteOutcome.Done]: a refused
     * message is not stored, and its files stay picked.
     *
     * Files are uploaded into the chat before the message names them, so a new chat with files is
     * created first without the text; the screen moves to it only once the message is in.
     */
    suspend fun send(
        text: String,
        clientId: String,
        initialSecrets: List<SecretInput> = emptyList(),
    ): WriteOutcome {
        _state.update { it.copy(isSending = true) }
        val timezone = zone().id
        val outcome =
            AssistantRefusal.outcome {
                val files = _state.value.files
                var id = chatId
                if (id == null && files.isNotEmpty()) {
                    id = api.createAssistantChat(ChatCreateRequest(starter = starter, timezone = timezone)).id
                    chatId = id
                }
                if (id == null) {
                    val chat =
                        api.createAssistantChat(
                            ChatCreateRequest(
                                starter = starter,
                                text = text,
                                secrets = initialSecrets,
                                timezone = timezone,
                                clientId = clientId,
                            ),
                        )
                    chatId = chat.id
                    _state.update { it.copy(chat = chat, hasLoaded = false) }
                    load()
                } else {
                    val attachmentIds = files.map { upload(id, it) }
                    val accepted =
                        api.sendAssistantMessage(
                            id,
                            MessageCreateRequest(text, attachmentIds, timezone = timezone, clientId = clientId),
                        )
                    _state.update { state ->
                        state.copy(
                            chat = state.chat?.withRow(accepted.chat),
                            transcript = state.transcript.merge(accepted.item),
                            version = maxOf(state.version, accepted.chat.version),
                            files = state.files.filterNot { file -> files.any { it.id == file.id } },
                        )
                    }
                    if (_state.value.chat == null) load()
                }
            }
        _state.update { it.copy(isSending = false) }
        return outcome
    }

    /** The file's id in the chat, uploading it first unless an earlier attempt already did. */
    private suspend fun upload(
        chatId: String,
        file: AssistantComposerFile,
    ): String {
        file.attachmentId?.let { return it }
        val info = api.uploadAssistantAttachment(chatId, file.filename, file.contentType, file.data)
        val attachmentId = info.id ?: throw ApiError.Decoding("the upload answered no attachment id")
        val held = AssistantComposerFile(file.filename, file.contentType, file.data, attachmentId, file.id)
        _state.update { state -> state.copy(files = state.files.map { if (it.id == file.id) held else it }) }
        return attachmentId
    }

    suspend fun stop(): WriteOutcome =
        AssistantRefusal.outcome {
            val id = chatId ?: return@outcome
            val row = api.stopAssistantChat(id)
            _state.update { it.copy(chat = it.chat?.withRow(row)) }
        }

    suspend fun compact(): WriteOutcome =
        AssistantRefusal.outcome {
            val id = chatId ?: return@outcome
            val row = api.compactAssistantChat(id)
            _state.update { it.copy(chat = it.chat?.withRow(row)) }
        }

    suspend fun rename(title: String): WriteOutcome =
        AssistantRefusal.outcome {
            val id = chatId ?: return@outcome
            val row = api.renameAssistantChat(id, title)
            _state.update { it.copy(chat = it.chat?.withRow(row)) }
        }

    suspend fun delete(): WriteOutcome =
        AssistantRefusal.outcome {
            val id = chatId ?: return@outcome
            api.deleteAssistantChat(id)
            _state.update { it.copy(isDeleted = true) }
        }

    /**
     * Presses a button of a waiting item. When another device answered first the item is read again, so
     * the card shows what was decided there.
     */
    suspend fun answer(
        itemId: String,
        decision: String,
        rowIds: List<String>? = null,
        fromIdentityId: String? = null,
    ): WriteOutcome =
        onItem(itemId) { id ->
            api.answerAssistantItem(id, itemId, ItemAnswerRequest(decision, rowIds, fromIdentityId))
        }

    /**
     * Takes back a mail the assistant sent, through the ordinary undo-send while its window is open. The
     * item turns `cancelled` on the server and is read again.
     */
    suspend fun undoSend(item: SendPreviewItem): WriteOutcome {
        val outboxId = item.outboxId ?: return WriteOutcome.Done
        val outcome =
            onItem(item.id) {
                api.cancelPendingSend(outboxId)
                null
            }
        if (outcome.isDone) catchUp()
        return outcome
    }

    /** Takes back [rowIds] of a receipt, or every row that can be when null. */
    suspend fun undo(
        itemId: String,
        rowIds: List<String>? = null,
    ): WriteOutcome = onItem(itemId) { id -> api.undoAssistantReceipt(id, itemId, ItemUndoRequest(rowIds)) }

    /** Stores a value typed into a key field. The value goes into this one request and is held nowhere. */
    suspend fun setSecret(
        name: String,
        value: String,
    ): WriteOutcome =
        AssistantRefusal.outcome {
            val id = chatId ?: return@outcome
            val secret = api.setAssistantSecret(id, name, value)
            _state.update { state ->
                val chat = state.chat ?: return@update state
                state.copy(chat = chat.copy(secrets = chat.secrets.filterNot { it.name == secret.name } + secret))
            }
        }

    /** Forgets a stored value: the secret then reads `removed`. An account already using it keeps its own copy. */
    suspend fun removeSecret(name: String): WriteOutcome =
        AssistantRefusal.outcome {
            val id = chatId ?: return@outcome
            api.deleteAssistantSecret(id, name)
            _state.update { state ->
                val chat = state.chat ?: return@update state
                state.copy(
                    chat =
                        chat.copy(
                            secrets =
                                chat.secrets.map {
                                    if (it.name == name) it.copy(state = ChatSecretState.Removed) else it
                                },
                        ),
                )
            }
        }

    /** The calls, model and tokens behind an item; null when they cannot be read. */
    suspend fun details(itemId: String): Result<ItemDetails> {
        val id = chatId ?: return Result.failure(IllegalStateException("no chat"))
        return try {
            Result.success(api.getAssistantItemDetails(id, itemId))
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiError) {
            Result.failure(IllegalStateException(AssistantRefusal.message(e), e))
        }
    }

    /** Applies the live stream to this chat: items replace older copies, the chat row its own fields. */
    fun follow(events: Flow<List<LiveEvent>>) {
        scope.launch {
            events.collect { batch -> apply(AssistantBatch.of(batch)) }
        }
    }

    internal suspend fun apply(batch: AssistantBatch) {
        val id = chatId ?: return
        var stale = batch.resync
        for (event in batch.events) {
            when (event) {
                is AssistantEvent.Item ->
                    if (event.payload.chatId == id) {
                        _state.update {
                            it.copy(
                                transcript = it.transcript.merge(event.payload.item),
                                version = maxOf(it.version, event.payload.item.version),
                            )
                        }
                    }
                is AssistantEvent.Chat ->
                    if (event.payload.chat.id == id) {
                        _state.update {
                            it.copy(
                                chat = it.chat?.withRow(event.payload.chat),
                                version = maxOf(it.version, event.payload.chat.version),
                            )
                        }
                    }
                is AssistantEvent.ChatDeleted ->
                    if (event.payload.chatId == id) _state.update { it.copy(isDeleted = true) }
                is AssistantEvent.Secrets ->
                    if (event.payload.chatId == id) {
                        _state.update { it.copy(chat = it.chat?.copy(secrets = event.payload.secrets)) }
                    }
                is AssistantEvent.Notes -> Unit
                AssistantEvent.Unreadable -> stale = true
            }
        }
        if (stale && _state.value.hasLoaded && !_state.value.isDeleted) catchUp()
    }

    /** Runs [call] for one item, its buttons waiting meanwhile; an item the call answers with replaces the one held. */
    private suspend fun onItem(
        itemId: String,
        call: suspend (chatId: String) -> AssistantItem?,
    ): WriteOutcome {
        val id = chatId ?: return WriteOutcome.Done
        _state.update { it.copy(busyItems = it.busyItems + itemId) }
        val outcome =
            AssistantRefusal.outcome {
                val item = call(id) ?: return@outcome
                _state.update {
                    it.copy(
                        transcript = it.transcript.merge(item),
                        version = maxOf(it.version, item.version),
                    )
                }
            }
        _state.update { it.copy(busyItems = it.busyItems - itemId) }
        if (outcome is WriteOutcome.Failed && outcome.isConflict) catchUp()
        return outcome
    }

    companion object {
        const val PAGE = 100

        /** Files one message may carry. */
        const val MAX_FILES = 10
    }
}

/** The chat with the fields its list row carries taken from [row]. */
private fun ChatDetail.withRow(row: com.frederikberg.mailverdict.contract.ChatSummary): ChatDetail =
    if (row.version < version) {
        this
    } else {
        copy(
            title = row.title,
            titleIsAuto = row.titleIsAuto,
            preview = row.preview,
            status = row.status,
            waitingItemId = row.waitingItemId,
            version = row.version,
            updatedAt = row.updatedAt,
        )
    }
