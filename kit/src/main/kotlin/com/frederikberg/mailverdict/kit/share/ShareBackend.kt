package com.frederikberg.mailverdict.kit.share

import com.frederikberg.mailverdict.contract.AccountResponse
import com.frederikberg.mailverdict.contract.OutboxCreateRequest
import com.frederikberg.mailverdict.kit.api.OutboxCreateResult
import com.frederikberg.mailverdict.kit.api.OutboxUpload
import com.frederikberg.mailverdict.kit.api.createOutbox
import com.frederikberg.mailverdict.kit.api.listAccounts
import com.frederikberg.mailverdict.kit.api.uploadOrderFile
import com.frederikberg.mailverdict.kit.net.ApiClient

/** What the share screen needs from the server. */
interface ShareBackend {
    suspend fun accounts(): List<AccountResponse>

    /** Hands the file to the orders pipeline; the server reads and places it afterwards. */
    suspend fun addToOrders(file: ShareFile)

    suspend fun saveDraft(
        request: OutboxCreateRequest,
        uploads: List<OutboxUpload>,
    ): OutboxCreateResult
}

class ApiShareBackend(
    private val api: ApiClient,
) : ShareBackend {
    override suspend fun accounts() = api.listAccounts()

    override suspend fun addToOrders(file: ShareFile) {
        api.uploadOrderFile(file.data, file.filename, file.contentType)
    }

    override suspend fun saveDraft(
        request: OutboxCreateRequest,
        uploads: List<OutboxUpload>,
    ) = api.createOutbox(request, uploads)
}
