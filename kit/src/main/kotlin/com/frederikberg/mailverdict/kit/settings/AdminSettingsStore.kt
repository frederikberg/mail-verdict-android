package com.frederikberg.mailverdict.kit.settings

import com.frederikberg.mailverdict.kit.api.getSettings
import com.frederikberg.mailverdict.kit.api.updateSettings
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import com.frederikberg.mailverdict.kit.net.writeOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class AdminSettingsState(
    val fields: List<AdminField> = emptyList(),
    val providers: Map<SettingsProvider, ProviderKeyStatus> = emptyMap(),
    val isLoading: Boolean = false,
    val hasLoaded: Boolean = false,
    val errorMessage: String? = null,
)

/**
 * One server-wide category as a generic form. Each field is written the moment it changes, shown at once
 * and put back when the server refuses it. A provider's API key is write-only: it is sent, never shown again,
 * and the screen learns only whether one is set and its last characters.
 */
class AdminSettingsStore(
    private val api: ApiClient,
    private val category: AdminSettingsCategory,
) {
    private val _state = MutableStateFlow(AdminSettingsState())
    val state: StateFlow<AdminSettingsState> = _state.asStateFlow()

    /** Writes go out one at a time, in the order they were made. */
    private val writes = Mutex()

    suspend fun load() {
        _state.update { it.copy(isLoading = !it.hasLoaded, errorMessage = null) }
        try {
            val values = api.getSettings(category.id)
            _state.update {
                it.copy(
                    fields = AdminSettingsForm.fields(category, values),
                    providers =
                        if (category == AdminSettingsCategory.Ai) AdminSettingsForm.providerStatus(values) else emptyMap(),
                    isLoading = false,
                    hasLoaded = true,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiError) {
            _state.update { it.copy(isLoading = false, errorMessage = e.userMessage) }
        }
    }

    /** Writes one field; a refusal puts the old value back. A [AdminValue.Structure] that is not JSON is refused before anything is sent. */
    suspend fun update(
        key: String,
        value: AdminValue,
    ): WriteOutcome {
        val json = value.toJson() ?: return WriteOutcome.Failed("That is not valid JSON.")
        return writes.withLock {
            val before = _state.value.fields
            _state.update { s -> s.copy(fields = s.fields.map { if (it.key == key) it.copy(value = value) else it }) }
            val outcome = writeOutcome { api.updateSettings(category.id, single(key, json)) }
            if (outcome is WriteOutcome.Failed) _state.update { it.copy(fields = before) }
            outcome
        }
    }

    /** Saves a provider's key, or clears it with an empty [secret], then reads the category back for its status. */
    suspend fun setProviderKey(
        provider: SettingsProvider,
        secret: String,
    ): WriteOutcome {
        val outcome =
            writes.withLock { writeOutcome { api.updateSettings(category.id, single(provider.keyField, JsonPrimitive(secret))) } }
        if (outcome.isDone) load()
        return outcome
    }

    private fun single(
        key: String,
        value: JsonElement,
    ) = buildJsonObject { put(key, value) }
}
