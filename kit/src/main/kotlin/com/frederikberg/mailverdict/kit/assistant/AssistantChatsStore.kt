package com.frederikberg.mailverdict.kit.assistant

import com.frederikberg.mailverdict.contract.AssistantState
import com.frederikberg.mailverdict.contract.ChatCreateRequest
import com.frederikberg.mailverdict.contract.ChatDetail
import com.frederikberg.mailverdict.contract.ChatSummary
import com.frederikberg.mailverdict.kit.api.createAssistantChat
import com.frederikberg.mailverdict.kit.api.getAssistantState
import com.frederikberg.mailverdict.kit.api.listAssistantChats
import com.frederikberg.mailverdict.kit.format.MailFormat
import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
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
import java.time.Instant

/** The person's chats and what the server says about the assistant for them. */
data class AssistantChatsState(
    val assistant: AssistantState? = null,
    /** Newest activity first. */
    val chats: List<ChatSummary> = emptyList(),
    val nextCursor: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasLoaded: Boolean = false,
    val errorMessage: String? = null,
) {
    /** How many chats wait for the person, as the server counts them. */
    val waitingChats: Int get() = assistant?.waitingChats ?: 0
}

/**
 * The chat list, kept current from `assistant.chat` and `assistant.chat_deleted`. The waiting count is
 * the server's: it is read again whenever a chat row changes rather than worked out from the rows held,
 * which may be only the first page.
 */
class AssistantChatsStore(
    private val api: ApiClient,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(AssistantChatsState())
    val state: StateFlow<AssistantChatsState> = _state.asStateFlow()

    suspend fun load() {
        _state.update { it.copy(isLoading = !it.hasLoaded, errorMessage = null) }
        try {
            val (assistant, page) =
                coroutineScope {
                    val assistant = async { api.getAssistantState() }
                    val page = async { api.listAssistantChats() }
                    assistant.await() to page.await()
                }
            _state.update {
                it.copy(
                    assistant = assistant,
                    chats = page.chats,
                    nextCursor = page.nextCursor,
                    isLoading = false,
                    hasLoaded = true,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiError) {
            _state.update { it.copy(isLoading = false, errorMessage = AssistantRefusal.message(e)) }
        }
    }

    /** Reads only the assistant's state: availability, allowance and the waiting count. */
    suspend fun refreshState() {
        try {
            val assistant = api.getAssistantState()
            _state.update { it.copy(assistant = assistant) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: ApiError) {
            // The badge keeps its last value; the list screen reports a failed read itself.
        }
    }

    suspend fun loadMore() {
        val cursor = _state.value.nextCursor ?: return
        if (_state.value.isLoadingMore) return
        _state.update { it.copy(isLoadingMore = true) }
        try {
            val page = api.listAssistantChats(cursor = cursor)
            _state.update { state ->
                val known = state.chats.map { it.id }.toSet()
                state.copy(
                    chats = state.chats + page.chats.filterNot { it.id in known },
                    nextCursor = page.nextCursor,
                    isLoadingMore = false,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiError) {
            _state.update { it.copy(isLoadingMore = false, errorMessage = AssistantRefusal.message(e)) }
        }
    }

    /**
     * Opens a chat for adding an account: the starter, the person's note as [ChatCreateRequest.text]
     * and the secrets typed into key fields travel in this one request. The new chat joins the list at once.
     */
    suspend fun open(request: ChatCreateRequest): Result<ChatDetail> =
        try {
            val chat = api.createAssistantChat(request)
            _state.update { it.copy(chats = upsert(it.chats, chat.summary())) }
            Result.success(chat)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiError) {
            Result.failure(IllegalStateException(AssistantRefusal.setupMessage(e), e))
        }

    fun follow(events: Flow<List<LiveEvent>>) {
        scope.launch {
            events.collect { batch ->
                apply(AssistantBatch.of(batch))
                // The acknowledged provider is a setting: another device's OK turns the notice off here too.
                val settings =
                    batch.any {
                        val invalidation = it.invalidation
                        invalidation is LiveInvalidation.SettingsChanged &&
                            invalidation.category in setOf(null, "assistant")
                    }
                if (settings && _state.value.hasLoaded) refreshState()
            }
        }
    }

    internal suspend fun apply(batch: AssistantBatch) {
        var rowsChanged = false
        var stale = batch.resync
        for (event in batch.events) {
            when (event) {
                is AssistantEvent.Chat -> {
                    rowsChanged = true
                    _state.update { it.copy(chats = upsert(it.chats, event.payload.chat)) }
                }
                is AssistantEvent.ChatDeleted -> {
                    rowsChanged = true
                    _state.update { state ->
                        state.copy(chats = state.chats.filterNot { it.id == event.payload.chatId })
                    }
                }
                AssistantEvent.Unreadable -> stale = true
                else -> Unit
            }
        }
        when {
            stale && _state.value.hasLoaded -> load()
            // The list was never opened, but the badge is still shown.
            stale || rowsChanged -> refreshState()
        }
    }

    companion object {
        /** Puts [row] where its activity places it, unless a newer copy of it is already held. */
        fun upsert(
            chats: List<ChatSummary>,
            row: ChatSummary,
        ): List<ChatSummary> {
            val held = chats.firstOrNull { it.id == row.id }
            if (held != null && held.version > row.version) return chats
            return (chats.filterNot { it.id == row.id } + row).sortedByDescending {
                MailFormat.parseInstant(it.updatedAt)
                    ?: Instant.EPOCH
            }
        }
    }
}

/** The chat as its list row. */
internal fun ChatDetail.summary(): ChatSummary =
    ChatSummary(id, title, titleIsAuto, preview, starterKind, status, waitingItemId, version, createdAt, updatedAt)
