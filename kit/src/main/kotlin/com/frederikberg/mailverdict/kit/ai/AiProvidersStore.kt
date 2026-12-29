package com.frederikberg.mailverdict.kit.ai

import com.frederikberg.mailverdict.contract.AiProvider
import com.frederikberg.mailverdict.contract.AiPurpose
import com.frederikberg.mailverdict.kit.api.answerAiProviders
import com.frederikberg.mailverdict.kit.api.listAiProviders
import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class AiProvidersState(
    /** The addresses in use; empty while unread and on a server without AI features. */
    val providers: List<AiProvider> = emptyList(),
    val isAnswering: Boolean = false,
    /** Why the last answer was not stored. */
    val problem: String? = null,
) {
    /** Those the person has not answered for yet, which the one question above the mail asks about. */
    val open: List<AiProvider> get() = providers.filter { it.agreed == null }

    /** Those the person said no to, or has not answered, for [purpose]. */
    fun withoutAgreement(purpose: AiPurpose): List<AiProvider> =
        providers.filter { purpose in it.purposes && it.agreed != true }
}

/** Which AI providers the person's mail may go to, one instance per connection. */
class AiProvidersStore(
    private val api: ApiClient,
) {
    private val _state = MutableStateFlow(AiProvidersState())
    val state: StateFlow<AiProvidersState> = _state.asStateFlow()

    /** On connecting, on every return to the front and whenever the server says something changed. */
    suspend fun load() {
        val providers =
            try {
                api.listAiProviders()
            } catch (_: ApiError) {
                return
            }
        _state.update { it.copy(providers = providers) }
    }

    /** True once the server took the answer for every one of [providers]. */
    suspend fun answer(
        providers: List<AiProvider>,
        agreed: Boolean,
    ): Boolean {
        if (_state.value.isAnswering || providers.isEmpty()) return false
        _state.update { it.copy(isAnswering = true, problem = null) }
        return try {
            val now = api.answerAiProviders(providers.associate { it.address to agreed })
            _state.update { it.copy(providers = now) }
            true
        } catch (_: ApiError) {
            _state.update { it.copy(problem = NOT_SAVED) }
            // The provider may have changed under the question: then the new one is asked.
            load()
            false
        } finally {
            _state.update { it.copy(isAnswering = false) }
        }
    }

    suspend fun follow(events: Flow<List<LiveEvent>>) =
        events.collect { batch ->
            val concerns =
                batch.any {
                    when (it.invalidation) {
                        is LiveInvalidation.AiProvidersChanged,
                        is LiveInvalidation.SettingsChanged,
                        is LiveInvalidation.AccountsChanged,
                        is LiveInvalidation.Resync,
                        -> true
                        else -> false
                    }
                }
            if (concerns) load()
        }

    companion object {
        const val NOT_SAVED = "Your answer could not be saved. Please try again."
    }
}
