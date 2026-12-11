package com.frederikberg.mailverdict.kit.accounts

import com.frederikberg.mailverdict.contract.FolderKind
import com.frederikberg.mailverdict.contract.FolderOrderItem
import com.frederikberg.mailverdict.contract.FolderPrefsUpdate
import com.frederikberg.mailverdict.kit.api.getFolderOrder
import com.frederikberg.mailverdict.kit.api.listAccounts
import com.frederikberg.mailverdict.kit.api.setFolderOrder
import com.frederikberg.mailverdict.kit.api.updateFolderPrefs
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import com.frederikberg.mailverdict.kit.net.writeOutcome
import com.frederikberg.mailverdict.kit.settings.movedBy
import com.frederikberg.mailverdict.kit.stores.mailboxes.MailboxesSupport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class FolderOrderState(
    val folders: List<FolderOrderItem> = emptyList(),
    val isLoading: Boolean = false,
    val hasLoaded: Boolean = false,
    val errorMessage: String? = null,
)

/**
 * One account's folders in the order the sidebar shows them, with the two switches each folder has: whether
 * it appears in the sidebar, and whether its new mail is classified and indexed for search by meaning.
 * Every change is shown at once, sent on its own, and put back when the server refuses it.
 */
class FolderOrderStore(
    private val api: ApiClient,
    private val accountId: String,
) {
    private val _state = MutableStateFlow(FolderOrderState())
    val state: StateFlow<FolderOrderState> = _state.asStateFlow()

    /** The sidebar falls back to a fixed sequence of mail roles while nothing was saved; this list shows the same sequence. */
    suspend fun load() {
        _state.update { it.copy(isLoading = !it.hasLoaded, errorMessage = null) }
        try {
            val saved = api.listAccounts().firstOrNull { it.id == accountId }?.folderOrder.orEmpty().isNotEmpty()
            val folders = api.getFolderOrder(accountId).folders
            val shown =
                if (saved) {
                    folders
                } else {
                    MailboxesSupport.leadOrdered(folders, FolderOrderItem::specialUse, FolderOrderItem::imapName)
                }
            _state.update { it.copy(folders = shown, isLoading = false, hasLoaded = true) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiError) {
            _state.update { it.copy(isLoading = false, errorMessage = e.userMessage) }
        }
    }

    /** Moves a folder one place up (-1) or down (1). */
    suspend fun move(
        folderId: String,
        direction: Int,
    ): WriteOutcome {
        val before = _state.value.folders
        val reordered = before.movedBy(before.indexOfFirst { it.folderId == folderId }, direction)
        if (reordered == before) return WriteOutcome.Done
        _state.update { it.copy(folders = reordered) }
        return revertOnFailure(before) { api.setFolderOrder(accountId, reordered.map { it.folderId }) }
    }

    suspend fun setVisible(
        folderId: String,
        visible: Boolean,
    ): WriteOutcome = change(folderId, { it.copy(isVisible = visible) }, FolderPrefsUpdate(isVisible = visible))

    suspend fun setAiEnabled(
        folderId: String,
        enabled: Boolean,
    ): WriteOutcome =
        change(folderId, { it.copy(pipelineEnabled = enabled) }, FolderPrefsUpdate(pipelineEnabled = enabled))

    private suspend fun change(
        folderId: String,
        shown: (FolderOrderItem) -> FolderOrderItem,
        prefs: FolderPrefsUpdate,
    ): WriteOutcome {
        val before = _state.value.folders
        _state.update { s -> s.copy(folders = s.folders.map { if (it.folderId == folderId) shown(it) else it }) }
        return revertOnFailure(before) { api.updateFolderPrefs(folderId, prefs) }
    }

    private suspend fun revertOnFailure(
        before: List<FolderOrderItem>,
        write: suspend () -> Unit,
    ): WriteOutcome {
        val outcome = writeOutcome { write() }
        if (outcome is WriteOutcome.Failed) _state.update { it.copy(folders = before) }
        return outcome
    }

    companion object {
        /** Roles whose folders never run the classifier or the search index, so the folder's own switch decides nothing there. */
        private val roleWithoutAi = setOf("sent", "drafts", "trash", "junk", "archive")

        /** Whether a folder carries its own AI switch. */
        fun hasAiSwitch(folder: FolderOrderItem): Boolean =
            folder.kind == FolderKind.Imap && folder.specialUse !in roleWithoutAi
    }
}
