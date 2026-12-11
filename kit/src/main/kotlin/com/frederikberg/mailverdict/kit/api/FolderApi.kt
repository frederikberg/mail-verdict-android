package com.frederikberg.mailverdict.kit.api

import com.frederikberg.mailverdict.contract.BulkScopeFilter
import com.frederikberg.mailverdict.contract.FolderCreateRequest
import com.frederikberg.mailverdict.contract.FolderResponse
import com.frederikberg.mailverdict.contract.SelectionSnapshotResponse
import com.frederikberg.mailverdict.kit.net.ApiClient

/** The instant and the count of "everything in this folder", from one statement so the two cannot disagree. */
suspend fun ApiClient.mintSelection(
    accountId: String,
    folderId: String,
    filter: BulkScopeFilter,
): SelectionSnapshotResponse =
    send(
        SelectionSnapshotResponse.serializer(),
        "/accounts/$accountId/messages/selection",
        query = query("folder_id" to folderId, "filter" to filter.raw),
    )

suspend fun ApiClient.createFolder(
    accountId: String,
    request: FolderCreateRequest,
): FolderResponse =
    send(
        FolderResponse.serializer(),
        "/accounts/$accountId/folders",
        method = "POST",
        body = encode(FolderCreateRequest.serializer(), request),
    )

/** Destroys the folder and its messages on the mail server; the server refuses unless [confirmMessageCount] is the count it reports. */
suspend fun ApiClient.deleteFolder(
    folderId: String,
    confirmMessageCount: Int,
) = sendNoContent("/folders/$folderId", "DELETE", query("confirm_message_count" to confirmMessageCount))
