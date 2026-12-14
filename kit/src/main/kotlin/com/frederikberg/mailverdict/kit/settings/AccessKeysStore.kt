package com.frederikberg.mailverdict.kit.settings

import com.frederikberg.mailverdict.contract.AccessKeyResponse
import com.frederikberg.mailverdict.kit.api.listCalendars
import com.frederikberg.mailverdict.kit.api.listOwnAccessKeys
import com.frederikberg.mailverdict.kit.api.revokeOwnSignIn
import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import com.frederikberg.mailverdict.kit.net.writeOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AccessKeysState(
    val keys: List<AccessKeyResponse> = emptyList(),
    /** Names of the person's calendars by id, for a key whose writes are confined to some of them. */
    val calendarNames: Map<String, String> = emptyMap(),
    val isLoading: Boolean = false,
    val hasLoaded: Boolean = false,
    val errorMessage: String? = null,
)

/**
 * The agents, scripts and other clients that sign in as this person and what each may do, and ending one.
 * Attaching a key and changing what it may do stay on the web, where an administrator attaches keys.
 */
class AccessKeysStore(
    private val api: ApiClient,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(AccessKeysState())
    val state: StateFlow<AccessKeysState> = _state.asStateFlow()

    suspend fun load() {
        _state.update { it.copy(isLoading = !it.hasLoaded, errorMessage = null) }
        try {
            val keys = api.listOwnAccessKeys()
            _state.update { it.copy(keys = keys, isLoading = false, hasLoaded = true) }
            if (keys.any { it.calendarWriteIds != null }) {
                // A name that cannot be had leaves the limit counted instead of named.
                val calendars =
                    try {
                        api.listCalendars()
                    } catch (e: ApiError) {
                        emptyList()
                    }
                _state.update { s -> s.copy(calendarNames = calendars.associate { it.id to it.displayName }) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiError) {
            _state.update { it.copy(isLoading = false, errorMessage = e.userMessage) }
        }
    }

    /** Ends the key's sign-in, so every token it holds or mints from then on is refused. */
    suspend fun signOut(key: AccessKeyResponse): WriteOutcome {
        val signInId = key.signInId ?: return WriteOutcome.Failed("This access key has not signed in yet.")
        val outcome = writeOutcome { api.revokeOwnSignIn(signInId) }
        if (outcome.isDone) load()
        return outcome
    }

    /** `access_key.changed` and a resync re-read the keys. */
    fun follow(events: Flow<List<LiveEvent>>) {
        scope.launch {
            events.collect { batch ->
                val stale =
                    batch.any {
                        it.invalidation is LiveInvalidation.AccessKeysChanged ||
                            it.invalidation is LiveInvalidation.Resync
                    }
                if (stale && _state.value.hasLoaded) load()
            }
        }
    }
}
