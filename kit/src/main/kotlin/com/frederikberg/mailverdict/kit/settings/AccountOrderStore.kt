package com.frederikberg.mailverdict.kit.settings

import com.frederikberg.mailverdict.contract.AccountResponse
import com.frederikberg.mailverdict.kit.api.getAccountOrder
import com.frederikberg.mailverdict.kit.api.listAccounts
import com.frederikberg.mailverdict.kit.api.setAccountOrder
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import com.frederikberg.mailverdict.kit.net.writeOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class AccountOrderState(
    val accounts: List<AccountResponse> = emptyList(),
    val isLoading: Boolean = false,
    val hasLoaded: Boolean = false,
    val errorMessage: String? = null,
)

/** The order every account list shows its accounts in: one setting for the whole instance, saved with each move. */
class AccountOrderStore(
    private val api: ApiClient,
) {
    private val _state = MutableStateFlow(AccountOrderState())
    val state: StateFlow<AccountOrderState> = _state.asStateFlow()

    suspend fun load() {
        _state.update { it.copy(isLoading = !it.hasLoaded, errorMessage = null) }
        try {
            val accounts = applying(api.getAccountOrder().order, api.listAccounts())
            _state.update { it.copy(accounts = accounts, isLoading = false, hasLoaded = true) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiError) {
            _state.update { it.copy(isLoading = false, errorMessage = e.userMessage) }
        }
    }

    /** Moves an account one place up (-1) or down (1). Shown at once; a refusal reads the saved order back. */
    suspend fun move(
        accountId: String,
        direction: Int,
    ): WriteOutcome {
        val current = _state.value.accounts
        val reordered = current.movedBy(current.indexOfFirst { it.id == accountId }, direction)
        if (reordered == current) return WriteOutcome.Done
        _state.update { it.copy(accounts = reordered) }
        val outcome = writeOutcome { api.setAccountOrder(reordered.map { it.id }) }
        if (outcome is WriteOutcome.Failed) load()
        return outcome
    }

    companion object {
        /** The accounts [order] names, in that order, then any it does not know (an account added since) as the server listed them. */
        fun applying(
            order: List<String>,
            accounts: List<AccountResponse>,
        ): List<AccountResponse> {
            val byId = accounts.associateBy { it.id }
            val named = order.mapNotNull { byId[it] }
            val namedIds = named.mapTo(HashSet()) { it.id }
            return named + accounts.filter { it.id !in namedIds }
        }
    }
}
