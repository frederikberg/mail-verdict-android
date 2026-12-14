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
import com.frederikberg.mailverdict.kit.settings.movedTo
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
            val saved =
                api
                    .listAccounts()
                    .firstOrNull { it.id == accountId }
                    ?.folderOrder
                    .orEmpty()
                    .isNotEmpty()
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

    /** Puts a folder at [toIndex]; the list is shown that way at once and saved as the folders' whole order. */
    suspend fun move(
        folderId: String,
        toIndex: Int,
    ): WriteOutcome {
        val before = _state.value.folders
        val reordered = before.movedTo(before.indexOfFirst { it.folderId == folderId }, toIndex)
        if (reordered == before) return WriteOutcome.Done
        _state.update { it.copy(folders = reordered) }
        val outcome = writeOutcome { api.setFolderOrder(accountId, reordered.map { it.folderId }) }
        if (outcome is WriteOutcome.Failed) {
            // Another change made while this one was in flight is not undone with it: read the server's order instead.
            if (_state.value.folders == reordered) _state.update { it.copy(folders = before) } else load()
        }
        return outcome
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

    /** Shows [shown] on the folder at once, sends [prefs], and puts only that folder back when the server refuses. */
    private suspend fun change(
        folderId: String,
        shown: (FolderOrderItem) -> FolderOrderItem,
        prefs: FolderPrefsUpdate,
    ): WriteOutcome {
        val before = _state.value.folders.firstOrNull { it.folderId == folderId } ?: return WriteOutcome.Done
        replace(shown(before))
        val outcome = writeOutcome { api.updateFolderPrefs(folderId, prefs) }
        if (outcome is WriteOutcome.Failed) replace(before)
        return outcome
    }

    private fun replace(folder: FolderOrderItem) =
        _state.update { s -> s.copy(folders = s.folders.map { if (it.folderId == folder.folderId) folder else it }) }

    companion object {
        /** Roles whose folders never run the classifier or the search index, as the server's pipeline scope has it, so the folder's own switch decides nothing there. */
        private val roleWithoutAi = setOf("sent", "drafts", "trash", "junk", "archive", "all")

        /** Whether a folder carries its own AI switch. */
        fun hasAiSwitch(folder: FolderOrderItem): Boolean =
            folder.kind == FolderKind.Imap && folder.specialUse !in roleWithoutAi
    }
}
