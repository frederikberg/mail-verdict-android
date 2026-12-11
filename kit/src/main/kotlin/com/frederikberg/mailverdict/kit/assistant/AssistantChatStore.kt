package com.frederikberg.mailverdict.kit.assistant

import com.frederikberg.mailverdict.contract.AssistantItem
import com.frederikberg.mailverdict.contract.ChatCreateRequest
import com.frederikberg.mailverdict.contract.ChatDetail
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
import com.frederikberg.mailverdict.kit.api.getAssistantChat
import com.frederikberg.mailverdict.kit.api.getAssistantItemDetails
import com.frederikberg.mailverdict.kit.api.listAssistantItems
import com.frederikberg.mailverdict.kit.api.renameAssistantChat
import com.frederikberg.mailverdict.kit.api.sendAssistantMessage
import com.frederikberg.mailverdict.kit.api.setAssistantSecret
import com.frederikberg.mailverdict.kit.api.stopAssistantChat
import com.frederikberg.mailverdict.kit.api.undoAssistantReceipt
import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.net.WriteOutcome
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
     * Says [text]. A new chat is created by it, with the starter and [initialSecrets]. [clientId] is the
     * same for every retry of one message, so a repeat after a lost answer is not stored twice. The
     * caller empties its field only on [WriteOutcome.Done]: a refused message is not stored.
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
                val id = chatId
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
                    val accepted =
                        api.sendAssistantMessage(
                            id,
                            MessageCreateRequest(text, timezone = timezone, clientId = clientId),
                        )
                    _state.update {
                        it.copy(
                            chat = it.chat?.withRow(accepted.chat),
                            transcript = it.transcript.merge(accepted.item),
                            version = maxOf(it.version, accepted.chat.version),
                        )
                    }
                }
            }
        _state.update { it.copy(isSending = false) }
        return outcome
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
