package com.frederikberg.mailverdict.kit.compose

import com.frederikberg.mailverdict.contract.AccountResponse
import com.frederikberg.mailverdict.contract.ContactSearchHitOut
import com.frederikberg.mailverdict.contract.IdentityResponse
import com.frederikberg.mailverdict.contract.MessageDetail
import com.frederikberg.mailverdict.contract.OutboxCreateRequest
import com.frederikberg.mailverdict.contract.PendingSendResponse
import com.frederikberg.mailverdict.contract.UnsentMessageResponse
import com.frederikberg.mailverdict.kit.api.OutboxCreateResult
import com.frederikberg.mailverdict.kit.api.OutboxUpload
import com.frederikberg.mailverdict.kit.api.cancelPendingSend
import com.frederikberg.mailverdict.kit.api.createOutbox
import com.frederikberg.mailverdict.kit.api.getAttachment
import com.frederikberg.mailverdict.kit.api.getMessage
import com.frederikberg.mailverdict.kit.api.getPendingSendAttachment
import com.frederikberg.mailverdict.kit.api.getQuote
import com.frederikberg.mailverdict.kit.api.getUnsentAttachment
import com.frederikberg.mailverdict.kit.api.getUnsentMessage
import com.frederikberg.mailverdict.kit.api.listAccounts
import com.frederikberg.mailverdict.kit.api.listIdentities
import com.frederikberg.mailverdict.kit.api.listNotifications
import com.frederikberg.mailverdict.kit.api.listPendingSends
import com.frederikberg.mailverdict.kit.api.searchContacts
import com.frederikberg.mailverdict.kit.cache.NoOfflineCache
import com.frederikberg.mailverdict.kit.cache.OfflineCache
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.net.RawBody

/** Everything the composer reaches outside itself; the app's is the API, a test's canned answers. */
interface ComposerBackend {
    suspend fun accounts(): List<AccountResponse>

    suspend fun identities(): List<IdentityResponse>

    /** The sending addresses as last read, for writing without a connection. */
    suspend fun savedAddresses(): AddressBook? = null

    suspend fun saveAddresses(book: AddressBook) = Unit

    suspend fun message(id: String): MessageDetail

    /**
     * The message's body as safe-to-send HTML: a quote, or a draft reopened. Its `cid:` images are dropped
     * unless [keepInlineImages], which keeps the ones naming the message's own attachments.
     */
    suspend fun quote(
        id: String,
        keepInlineImages: Boolean = false,
    ): String

    suspend fun attachment(
        messageId: String,
        attachmentId: String,
    ): RawBody

    suspend fun submit(
        request: OutboxCreateRequest,
        uploads: List<OutboxUpload>,
    ): OutboxCreateResult

    suspend fun searchContacts(query: String): List<ContactSearchHitOut>

    suspend fun unsent(outboxId: String): UnsentMessageResponse

    suspend fun unsentAttachment(
        outboxId: String,
        attachmentId: String,
    ): RawBody

    /** Whether the server still waits for something to be done about its message; null where it cannot say. */
    suspend fun stillGivenUp(outboxId: String): Boolean?
}

/** The undo window's side of the outbox. */
interface UndoSendBackend {
    suspend fun pending(): List<PendingSendResponse>

    suspend fun cancel(pendingSendId: String)

    suspend fun pendingAttachment(
        pendingSendId: String,
        attachmentId: String,
    ): RawBody
}

/** [cache] stands in while the server cannot be reached: for the mail being answered and the addresses to send from. */
class ApiComposerBackend(
    private val api: ApiClient,
    private val cache: OfflineCache = NoOfflineCache,
) : ComposerBackend,
    UndoSendBackend {
    override suspend fun accounts() = api.listAccounts()

    override suspend fun identities() = api.listIdentities()

    override suspend fun savedAddresses() = cache.addresses()

    override suspend fun saveAddresses(book: AddressBook) = cache.saveAddresses(book)

    override suspend fun message(id: String) =
        try {
            api.getMessage(id)
        } catch (e: ApiError) {
            if (!e.isServerUnreachable) throw e
            cache.message(id) ?: throw e
        }

    override suspend fun quote(
        id: String,
        keepInlineImages: Boolean,
    ) = api.getQuote(id, keepInlineImages).html

    override suspend fun attachment(
        messageId: String,
        attachmentId: String,
    ) = api.getAttachment(messageId, attachmentId)

    override suspend fun submit(
        request: OutboxCreateRequest,
        uploads: List<OutboxUpload>,
    ) = api.createOutbox(request, uploads)

    override suspend fun searchContacts(query: String) = api.searchContacts(query)

    override suspend fun unsent(outboxId: String) = api.getUnsentMessage(outboxId)

    override suspend fun unsentAttachment(
        outboxId: String,
        attachmentId: String,
    ) = api.getUnsentAttachment(outboxId, attachmentId)

    override suspend fun stillGivenUp(outboxId: String) =
        try {
            api.listNotifications(unacknowledgedOnly = true, limit = NOTIFICATIONS).any { it.outboxId == outboxId }
        } catch (_: ApiError) {
            null
        }

    override suspend fun pending() = api.listPendingSends()

    override suspend fun cancel(pendingSendId: String) = api.cancelPendingSend(pendingSendId)

    override suspend fun pendingAttachment(
        pendingSendId: String,
        attachmentId: String,
    ) = api.getPendingSendAttachment(pendingSendId, attachmentId)

    private companion object {
        /** The server's ceiling for one list. */
        const val NOTIFICATIONS = 500
    }
}
