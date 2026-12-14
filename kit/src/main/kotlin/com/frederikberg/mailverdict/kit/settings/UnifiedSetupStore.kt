package com.frederikberg.mailverdict.kit.settings

import com.frederikberg.mailverdict.contract.AccountResponse
import com.frederikberg.mailverdict.contract.FolderPrefsUpdate
import com.frederikberg.mailverdict.contract.FolderResponse
import com.frederikberg.mailverdict.contract.UnifiedFolderResponse
import com.frederikberg.mailverdict.contract.UnifiedViewCreate
import com.frederikberg.mailverdict.contract.UnifiedViewUpdate
import com.frederikberg.mailverdict.kit.api.createUnifiedView
import com.frederikberg.mailverdict.kit.api.deleteUnifiedView
import com.frederikberg.mailverdict.kit.api.listAccounts
import com.frederikberg.mailverdict.kit.api.listFolders
import com.frederikberg.mailverdict.kit.api.listUnifiedFolders
import com.frederikberg.mailverdict.kit.api.setUnifiedFolderOrder
import com.frederikberg.mailverdict.kit.api.updateFolderPrefs
import com.frederikberg.mailverdict.kit.api.updateUnifiedView
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import com.frederikberg.mailverdict.kit.net.writeOutcome
import com.frederikberg.mailverdict.kit.stores.mailboxes.MailboxesSupport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

data class UnifiedSetupState(
    val views: List<UnifiedFolderResponse> = emptyList(),
    val accounts: List<AccountResponse> = emptyList(),
    val folders: Map<String, List<FolderResponse>> = emptyMap(),
    val isLoading: Boolean = false,
    val hasLoaded: Boolean = false,
    val errorMessage: String? = null,
) {
    /** An account's folders in the sequence the sidebar falls back to: the mail roles first, then by name. */
    fun orderedFolders(accountId: String): List<FolderResponse> =
        MailboxesSupport.leadOrdered(
            folders[accountId].orEmpty(),
            FolderResponse::specialUse,
            FolderResponse::imapName,
        )
}

/**
 * The unified views' setup: the views themselves (name, emoji, sidebar order) and which folders, from any
 * account, each one shows. A folder can belong to several views; every change to its membership replaces
 * the whole set, which is what the server takes. Each write reads everything again afterwards, so what is
 * shown is what the server holds.
 */
class UnifiedSetupStore(
    private val api: ApiClient,
) {
    private val _state = MutableStateFlow(UnifiedSetupState())
    val state: StateFlow<UnifiedSetupState> = _state.asStateFlow()

    /** One write at a time: a write's read-back finishes before the next one starts from what it read. */
    private val writes = Mutex()

    /** Keeps what is on screen when the read fails, and says so. */
    suspend fun load() {
        _state.update { it.copy(isLoading = !it.hasLoaded, errorMessage = null) }
        try {
            val read =
                coroutineScope {
                    val views = async { api.listUnifiedFolders() }
                    val accounts = api.listAccounts()
                    val folders = accounts.map { account -> async { account.id to api.listFolders(account.id) } }
                    Triple(views.await(), accounts, folders.awaitAll().toMap())
                }
            _state.update {
                it.copy(
                    views = read.first,
                    accounts = read.second,
                    folders = read.third,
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

    suspend fun createView(
        name: String,
        emoji: String? = null,
    ): WriteOutcome = write { api.createUnifiedView(UnifiedViewCreate(name.trim(), emoji)) }

    suspend fun renameView(
        viewId: String,
        name: String,
    ): WriteOutcome = write { api.updateUnifiedView(viewId, UnifiedViewUpdate(name = name.trim())) }

    /** Sets the emoji, or removes it with null. */
    suspend fun setViewEmoji(
        viewId: String,
        emoji: String?,
    ): WriteOutcome =
        write { api.updateUnifiedView(viewId, UnifiedViewUpdate(emoji = emoji?.let(::JsonPrimitive) ?: JsonNull)) }

    /** Removes the view only; its folders and every message in them stay where they are. */
    suspend fun deleteView(viewId: String): WriteOutcome = write { api.deleteUnifiedView(viewId) }

    /** Puts a view at position [to] of the sidebar; shown at once, read back from the server on a refusal. */
    suspend fun moveView(
        viewId: String,
        to: Int,
    ): WriteOutcome =
        writes.withLock {
            val current = _state.value.views
            val reordered = current.movedTo(current.indexOfFirst { it.id == viewId }, to)
            if (reordered == current) return@withLock WriteOutcome.Done
            _state.update { it.copy(views = reordered) }
            val outcome = writeOutcome { api.setUnifiedFolderOrder(reordered.map { it.unifiedName }) }
            if (outcome is WriteOutcome.Failed) load()
            outcome
        }

    /**
     * Adds a folder to a view, or takes it out when it is in it. The folder's set is read inside the
     * lock, after any earlier write has been read back, so two quick taps never save from the same stale set.
     */
    suspend fun toggleFolderView(
        folderId: String,
        viewId: String,
    ): WriteOutcome =
        writes.withLock {
            val current =
                _state.value.folders.values
                    .flatten()
                    .firstOrNull { it.id == folderId }
                    ?.unifiedViewIds ?: return@withLock WriteOutcome.Done
            val ids = if (viewId in current) current - viewId else current + viewId
            writeLocked { api.updateFolderPrefs(folderId, FolderPrefsUpdate(unifiedViewIds = ids)) }
        }

    private suspend fun write(block: suspend () -> Unit): WriteOutcome = writes.withLock { writeLocked(block) }

    private suspend fun writeLocked(block: suspend () -> Unit): WriteOutcome {
        val outcome = writeOutcome { block() }
        if (outcome.isDone) load()
        return outcome
    }
}
