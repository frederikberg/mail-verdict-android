package com.frederikberg.mailverdict.kit.accounts

import com.frederikberg.mailverdict.contract.ImageExceptionResponse
import com.frederikberg.mailverdict.kit.api.deleteImageException
import com.frederikberg.mailverdict.kit.api.listImageExceptions
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import com.frederikberg.mailverdict.kit.net.writeOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class ImageExceptionsState(
    val exceptions: List<ImageExceptionResponse> = emptyList(),
    val isLoading: Boolean = false,
    val hasLoaded: Boolean = false,
    val errorMessage: String? = null,
)

/** The senders and domains of one account whose remote images load without asking; they are added from the reader, removed here. */
class ImageExceptionsStore(
    private val api: ApiClient,
    private val accountId: String,
) {
    private val _state = MutableStateFlow(ImageExceptionsState())
    val state: StateFlow<ImageExceptionsState> = _state.asStateFlow()

    suspend fun load() {
        _state.update { it.copy(isLoading = !it.hasLoaded, errorMessage = null) }
        try {
            val exceptions = api.listImageExceptions(accountId)
            _state.update { it.copy(exceptions = exceptions, isLoading = false, hasLoaded = true) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiError) {
            _state.update { it.copy(isLoading = false, errorMessage = e.userMessage) }
        }
    }

    suspend fun delete(exception: ImageExceptionResponse): WriteOutcome {
        val outcome = writeOutcome { api.deleteImageException(accountId, exception.id) }
        if (outcome.isDone) _state.update { s -> s.copy(exceptions = s.exceptions.filterNot { it.id == exception.id }) }
        return outcome
    }
}
