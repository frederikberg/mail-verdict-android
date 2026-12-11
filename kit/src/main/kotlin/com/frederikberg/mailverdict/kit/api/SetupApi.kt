package com.frederikberg.mailverdict.kit.api

import com.frederikberg.mailverdict.contract.AccessKeyResponse
import com.frederikberg.mailverdict.contract.AccountOrderResponse
import com.frederikberg.mailverdict.contract.AccountOrderUpdate
import com.frederikberg.mailverdict.contract.FolderOrderResponse
import com.frederikberg.mailverdict.contract.FolderOrderUpdate
import com.frederikberg.mailverdict.contract.FolderPrefsUpdate
import com.frederikberg.mailverdict.contract.FolderResponse
import com.frederikberg.mailverdict.contract.ImageExceptionResponse
import com.frederikberg.mailverdict.contract.UnifiedFolderOrderResponse
import com.frederikberg.mailverdict.contract.UnifiedFolderOrderUpdate
import com.frederikberg.mailverdict.contract.UnifiedViewCreate
import com.frederikberg.mailverdict.contract.UnifiedViewResponse
import com.frederikberg.mailverdict.contract.UnifiedViewUpdate
import com.frederikberg.mailverdict.kit.net.ApiClient
import kotlinx.serialization.builtins.ListSerializer

suspend fun ApiClient.createUnifiedView(request: UnifiedViewCreate): UnifiedViewResponse =
    send(
        UnifiedViewResponse.serializer(),
        "/unified/views",
        method = "POST",
        body = encode(UnifiedViewCreate.serializer(), request),
    )

suspend fun ApiClient.updateUnifiedView(
    viewId: String,
    request: UnifiedViewUpdate,
): UnifiedViewResponse =
    send(
        UnifiedViewResponse.serializer(),
        "/unified/views/$viewId",
        method = "PATCH",
        body = encode(UnifiedViewUpdate.serializer(), request),
    )

/** Removes the view only; its folders and their messages stay where they are. */
suspend fun ApiClient.deleteUnifiedView(viewId: String) = sendNoContent("/unified/views/$viewId", "DELETE")

/** Saves the sidebar order of the unified views, addressed by view name. */
suspend fun ApiClient.setUnifiedFolderOrder(names: List<String>): UnifiedFolderOrderResponse =
    send(
        UnifiedFolderOrderResponse.serializer(),
        "/unified/folder-order",
        method = "PUT",
        body = encode(UnifiedFolderOrderUpdate.serializer(), UnifiedFolderOrderUpdate(names)),
    )

/** Changes only the preferences named in [request] on one folder and answers the folder as it reads afterwards. */
suspend fun ApiClient.updateFolderPrefs(
    folderId: String,
    request: FolderPrefsUpdate,
): FolderResponse =
    send(
        FolderResponse.serializer(),
        "/folders/$folderId/prefs",
        method = "PATCH",
        body = encode(FolderPrefsUpdate.serializer(), request),
    )

suspend fun ApiClient.setFolderOrder(
    accountId: String,
    folderIds: List<String>,
): FolderOrderResponse =
    send(
        FolderOrderResponse.serializer(),
        "/accounts/$accountId/folder-order",
        method = "PUT",
        body = encode(FolderOrderUpdate.serializer(), FolderOrderUpdate(folderIds)),
    )

suspend fun ApiClient.getAccountOrder(): AccountOrderResponse =
    send(AccountOrderResponse.serializer(), "/account-order")

suspend fun ApiClient.setAccountOrder(accountIds: List<String>): AccountOrderResponse =
    send(
        AccountOrderResponse.serializer(),
        "/account-order",
        method = "PUT",
        body = encode(AccountOrderUpdate.serializer(), AccountOrderUpdate(accountIds)),
    )

suspend fun ApiClient.listImageExceptions(accountId: String): List<ImageExceptionResponse> =
    send(ListSerializer(ImageExceptionResponse.serializer()), "/accounts/$accountId/image-exceptions")

suspend fun ApiClient.deleteImageException(
    accountId: String,
    exceptionId: String,
) = sendNoContent("/accounts/$accountId/image-exceptions/$exceptionId", "DELETE")

/** The access keys that act as the caller. */
suspend fun ApiClient.listOwnAccessKeys(): List<AccessKeyResponse> =
    send(ListSerializer(AccessKeyResponse.serializer()), "/me/access-keys")
