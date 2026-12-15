package com.frederikberg.mailverdict.kit.assistant

import com.frederikberg.mailverdict.contract.AssistantNotes
import com.frederikberg.mailverdict.kit.api.deleteAssistantKey
import com.frederikberg.mailverdict.kit.api.getAssistantNotes
import com.frederikberg.mailverdict.kit.api.getSettings
import com.frederikberg.mailverdict.kit.api.putAssistantKey
import com.frederikberg.mailverdict.kit.api.updateAssistantNotes
import com.frederikberg.mailverdict.kit.api.updateSettings
import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The person's own assistant settings and notes, as the server holds them. */
data class AssistantSettingsState(
    /** The `assistant` settings category; only the person's own keys matter here. */
    val values: JsonObject? = null,
    val notes: AssistantNotes? = null,
    val errorMessage: String? = null,
) {
    /** Every change waits for a yes, not only the kinds that always do. Off until read. */
    val askBeforeChanges: Boolean get() = flag(AssistantSettingsStore.ASK_BEFORE_CHANGES)

    /** Each item offers the calls, the model and the tokens behind it. */
    val showTechnicalDetails: Boolean get() = flag(AssistantSettingsStore.SHOW_TECHNICAL_DETAILS)

    private fun flag(key: String): Boolean = (values?.get(key) as? JsonPrimitive)?.booleanOrNull == true
}

/**
 * "Ask before changes", "Show technical details" and the acknowledged provider are ordinary settings of the
 * `assistant` category, one value per person on every device: a switch shows its new value at once, is
 * put back if the server refuses, and follows `settings.changed` from other devices. The notes are the
 * plain text the assistant keeps about the person, in two parts (what they wrote, what the assistant
 * noted on its own), followed by `assistant.notes`.
 */
class AssistantSettingsStore(
    private val api: ApiClient,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(AssistantSettingsState())
    val state: StateFlow<AssistantSettingsState> = _state.asStateFlow()

    private val writes = Mutex()

    suspend fun load() {
        try {
            val values = api.getSettings(CATEGORY)
            _state.update { it.copy(values = values, errorMessage = null) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiError) {
            _state.update { it.copy(errorMessage = AssistantRefusal.message(e)) }
        }
    }

    suspend fun loadNotes() {
        try {
            val notes = api.getAssistantNotes()
            _state.update { it.copy(notes = notes) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiError) {
            _state.update { it.copy(errorMessage = AssistantRefusal.message(e)) }
        }
    }

    /** Writes one switch; it shows at once and a refusal puts the old value back. */
    suspend fun set(
        key: String,
        value: Boolean,
    ): WriteOutcome =
        writes.withLock {
            val before = _state.value.values
            _state.update {
                it.copy(values = JsonObject((before ?: JsonObject(emptyMap())) + (key to JsonPrimitive(value))))
            }
            val outcome =
                AssistantRefusal.outcome {
                    val answer = api.updateSettings(CATEGORY, buildJsonObject { put(key, value) })
                    _state.update { it.copy(values = answer) }
                }
            if (outcome is WriteOutcome.Failed) _state.update { it.copy(values = before) }
            outcome
        }

    /**
     * Records that the person has read where their words and mail go, naming the provider the notice showed.
     * The server then answers `provider_notice_pending` false until the provider is another one.
     */
    suspend fun acknowledgeProvider(provider: String): WriteOutcome =
        writes.withLock {
            AssistantRefusal.outcome {
                val answer =
                    api.updateSettings(
                        CATEGORY,
                        buildJsonObject { put(PROVIDER_NOTICE_ACKNOWLEDGED_PROVIDER, provider) },
                    )
                _state.update { it.copy(values = answer) }
            }
        }

    /** Saves the part of the notes that is not null: the person's own, what the assistant noted, or both. */
    suspend fun saveNotes(
        body: String?,
        assistantBody: String? = null,
    ): WriteOutcome =
        AssistantRefusal.outcome {
            val notes = api.updateAssistantNotes(body, assistantBody)
            _state.update { it.copy(notes = notes) }
        }

    /**
     * Stores the person's own Anthropic key. The server asks Anthropic first and keeps nothing a provider
     * refuses, so a refusal leaves the earlier key in place. The key is held nowhere here; the status it
     * leaves is read from the assistant's state.
     */
    suspend fun saveOwnKey(key: String): WriteOutcome =
        AssistantRefusal.outcome(AssistantRefusal::keyMessage) { api.putAssistantKey(key.trim()) }

    /** Removes the own key: chats go back to the server's key and the monthly allowance. */
    suspend fun removeOwnKey(): WriteOutcome = AssistantRefusal.outcome { api.deleteAssistantKey() }

    fun follow(events: Flow<List<LiveEvent>>) {
        scope.launch {
            events.collect { batch ->
                val settings =
                    batch.any {
                        val invalidation = it.invalidation
                        invalidation is LiveInvalidation.Resync ||
                            (
                                invalidation is LiveInvalidation.SettingsChanged &&
                                    invalidation.category in setOf(null, CATEGORY)
                            )
                    }
                val notes =
                    AssistantBatch.of(batch).let { b ->
                        b.resync || b.events.any { it is AssistantEvent.Notes }
                    }
                if (settings && _state.value.values != null && !writes.isLocked) load()
                if (notes && _state.value.notes != null) loadNotes()
            }
        }
    }

    companion object {
        const val CATEGORY = "assistant"
        const val ASK_BEFORE_CHANGES = "ask_before_changes"
        const val SHOW_TECHNICAL_DETAILS = "show_technical_details"
        const val PROVIDER_NOTICE_ACKNOWLEDGED_PROVIDER = "provider_notice_acknowledged_provider"
    }
}
