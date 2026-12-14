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
import kotlinx.serialization.json.JsonObject

data class AdminSettingsState(
    val fields: List<AdminField> = emptyList(),
    val providers: Map<SettingsProvider, ProviderKeyStatus> = emptyMap(),
    val isLoading: Boolean = false,
    val hasLoaded: Boolean = false,
    val errorMessage: String? = null,
)

/**
 * One server-wide category as a generic form. Each field is written the moment it changes, shown at once
 * and put back when the server refuses it; the server's answer to a write is the category as it now reads
 * and replaces what is shown. A provider's API key is write-only: it is sent, never shown again, and the
 * screen learns only whether one is set and its last characters.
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
            _state.update { show(it, values).copy(isLoading = false, hasLoaded = true) }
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
    ): WriteOutcome = write(mapOf(key to value))

    /**
     * Picks [provider] for the task whose provider field is [key]. Its reasoning effort goes in the same
     * write when the new provider does not accept the current one: the server checks the pair together.
     */
    suspend fun changeProvider(
        key: String,
        provider: String,
    ): WriteOutcome {
        val changes = linkedMapOf<String, AdminValue>(key to AdminValue.Text(provider))
        val effortKey = AdminProviders.effortKey(key)
        val effort = _state.value.fields.firstOrNull { it.key == effortKey }
        if (effort != null) {
            val current = (effort.value as? AdminValue.Text)?.text
            val adjusted = AdminProviders.effortAfterChange(current, provider)
            if (adjusted != null && adjusted != current) changes[effortKey] = AdminValue.Text(adjusted)
        }
        return write(changes)
    }

    /** Saves a provider's key, or clears it with an empty [secret]; the answer carries the key's new status. */
    suspend fun setProviderKey(
        provider: SettingsProvider,
        secret: String,
    ): WriteOutcome = write(mapOf(provider.keyField to AdminValue.Text(secret)), optimistic = false)

    private suspend fun write(
        changes: Map<String, AdminValue>,
        optimistic: Boolean = true,
    ): WriteOutcome {
        val body =
            changes.mapValues { (_, value) -> value.toJson() ?: return WriteOutcome.Failed("That is not valid JSON.") }
        return writes.withLock {
            val before = _state.value
            if (optimistic) {
                _state.update { s ->
                    s.copy(fields = s.fields.map { f -> changes[f.key]?.let { f.copy(value = it) } ?: f })
                }
            }
            val outcome =
                writeOutcome {
                    val answer = api.updateSettings(category.id, JsonObject(body))
                    _state.update { show(it, answer) }
                }
            if (outcome is WriteOutcome.Failed) _state.update { it.copy(fields = before.fields) }
            outcome
        }
    }

    private fun show(
        state: AdminSettingsState,
        values: JsonObject,
    ) = state.copy(
        fields = AdminSettingsForm.fields(category, values),
        providers = if (category == AdminSettingsCategory.Ai) AdminSettingsForm.providerStatus(values) else emptyMap(),
    )
}
