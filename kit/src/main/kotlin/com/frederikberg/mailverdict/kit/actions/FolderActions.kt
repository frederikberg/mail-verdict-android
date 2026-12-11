package com.frederikberg.mailverdict.kit.actions

import com.frederikberg.mailverdict.contract.BulkActionKind
import com.frederikberg.mailverdict.contract.BulkActionRequest
import com.frederikberg.mailverdict.contract.BulkActionResponse
import com.frederikberg.mailverdict.contract.BulkActionScope
import com.frederikberg.mailverdict.contract.BulkScopeFilter
import com.frederikberg.mailverdict.contract.FolderCreateRequest
import com.frederikberg.mailverdict.contract.FolderResponse
import com.frederikberg.mailverdict.contract.SelectionSnapshotResponse
import com.frederikberg.mailverdict.kit.api.createFolder
import com.frederikberg.mailverdict.kit.api.deleteFolder
import com.frederikberg.mailverdict.kit.api.mintSelection
import com.frederikberg.mailverdict.kit.api.performBulkAction
import com.frederikberg.mailverdict.kit.net.ApiClient

/**
 * What acts on a whole folder rather than on rows: Mark All as Read, Empty Folder, New Folder and
 * Delete Folder. Each is sent as it is taken, never queued: a count the person confirmed must be the
 * set the server then acts on, so a replay after a restart could destroy something else.
 */
class FolderActions(
    private val api: ApiClient,
) {
    /** Marks everything in the folder as of now; the server resolves the set. */
    suspend fun markAllAsRead(
        accountId: String,
        folderId: String,
    ): BulkActionResponse {
        val snapshot = api.mintSelection(accountId, folderId, BulkScopeFilter.All)
        return api.performBulkAction(
            accountId,
            BulkActionRequest(
                BulkActionKind.MarkRead,
                scope = BulkActionScope(folderId, snapshot.snapshotAt, BulkScopeFilter.All),
            ),
        )
    }

    /** The count Empty Folder asks about, taken before asking so the count confirmed and the set deleted are one snapshot. */
    suspend fun countForEmptying(
        accountId: String,
        folderId: String,
    ): SelectionSnapshotResponse = api.mintSelection(accountId, folderId, BulkScopeFilter.All)

    /** Permanently deletes what [snapshot] counted. */
    suspend fun emptyFolder(
        accountId: String,
        folderId: String,
        snapshot: SelectionSnapshotResponse,
    ): BulkActionResponse =
        api.performBulkAction(
            accountId,
            BulkActionRequest(
                BulkActionKind.Expunge,
                scope = BulkActionScope(folderId, snapshot.snapshotAt, BulkScopeFilter.All),
                confirmMessageCount = snapshot.count,
                confirm = true,
            ),
        )

    suspend fun createFolder(
        accountId: String,
        name: String,
        parentId: String?,
    ): FolderResponse = api.createFolder(accountId, FolderCreateRequest(name.trim(), parentId))

    suspend fun deleteFolder(
        folderId: String,
        messageCount: Int,
    ) = api.deleteFolder(folderId, messageCount)

    companion object {
        /** A folder the server created itself (INBOX, Sent, …) cannot be deleted, and the glacier is not a mail-server folder. */
        fun canDelete(
            specialUse: String?,
            isGlacier: Boolean,
        ): Boolean = specialUse == null && !isGlacier

        /** The glacier's count comes from an endpoint that does not resolve it, so emptying it is not offered. */
        fun canEmpty(isGlacier: Boolean): Boolean = !isGlacier

        /** A bulk action that came back unsuccessful carries its reasons; join them for one message. */
        fun failure(response: BulkActionResponse): String? =
            if (response.success) null else response.errors.joinToString("; ").ifBlank { null }
    }
}
