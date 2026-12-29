package com.frederikberg.mailverdict.kit.orders

import com.frederikberg.mailverdict.contract.OrderDetail
import com.frederikberg.mailverdict.contract.OrderDocumentOut
import com.frederikberg.mailverdict.contract.OrderFactOut
import com.frederikberg.mailverdict.contract.OrderKind
import com.frederikberg.mailverdict.contract.OrderMailOut
import com.frederikberg.mailverdict.contract.OrderUpdateRequest
import com.frederikberg.mailverdict.kit.api.deleteOrder
import com.frederikberg.mailverdict.kit.api.deleteOrderFile
import com.frederikberg.mailverdict.kit.api.detachOrderMail
import com.frederikberg.mailverdict.kit.api.getOrder
import com.frederikberg.mailverdict.kit.api.getOrderCodeImage
import com.frederikberg.mailverdict.kit.api.getOrderResource
import com.frederikberg.mailverdict.kit.api.rewriteOrder
import com.frederikberg.mailverdict.kit.api.updateOrder
import com.frederikberg.mailverdict.kit.cache.OrderOfflineCache
import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.net.RawBody
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

/** A file being added, shown in the documents until it is part of the order or has failed. */
data class OrderUploadRow(
    val id: String,
    val filename: String,
    val phase: Phase,
) {
    sealed interface Phase {
        data object Uploading : Phase

        /** Sent; the server is reading it. */
        data object Reading : Phase

        data class Failed(
            val message: String,
        ) : Phase
    }
}

data class OrderDetailState(
    val order: OrderDetail? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    /** The order is gone: a 404, a live deletion, or this store deleting or emptying it. */
    val wasDeleted: Boolean = false,
    /** When the order on screen was saved, if it came from the offline copy rather than the server. */
    val savedAtMs: Long? = null,
    val uploads: List<OrderUploadRow> = emptyList(),
)

/**
 * One order: summary, key facts, documents, mails, and the corrections a person makes there. Every
 * read leaves an offline copy (the detail and its codes) that stands in when the server cannot be
 * reached, and a refresh that fails leaves the order on screen as it is: a ticket on show at a gate must
 * not turn into an error page because the network blinked.
 */
class OrderDetailStore(
    val orderId: String,
    private val api: ApiClient,
    private val scope: CoroutineScope,
    private val cache: OrderOfflineCache,
    private val upload: OrderUpload = OrderUpload(api),
) {
    private val _state = MutableStateFlow(OrderDetailState())
    val state: StateFlow<OrderDetailState> = _state.asStateFlow()

    suspend fun load() {
        _state.update { it.copy(isLoading = it.order == null, errorMessage = null) }
        try {
            adopt(api.getOrder(orderId))
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiError) {
            when {
                e.statusCode == NOT_FOUND -> _state.update { it.copy(wasDeleted = true, isLoading = false) }
                _state.value.order != null -> _state.update { it.copy(isLoading = false) }
                else -> {
                    val saved = if (e.isServerUnreachable) cache.order(orderId) else null
                    _state.update {
                        if (saved != null) {
                            it.copy(order = saved.detail, savedAtMs = saved.savedAtMs, isLoading = false)
                        } else {
                            it.copy(errorMessage = e.userMessage, isLoading = false)
                        }
                    }
                }
            }
        }
    }

    /** The PNG of a code: the saved copy when there is one, otherwise drawn by the server and saved. */
    suspend fun codeImage(fact: OrderFactOut): ByteArray? {
        val code = fact.code ?: return null
        cache.code(fact.id)?.let { return it }
        val png =
            try {
                api.getOrderCodeImage(code)
            } catch (e: CancellationException) {
                throw e
            } catch (_: ApiError) {
                return null
            }
        cache.saveCode(fact.id, png)
        return png
    }

    /** The bytes of a document: a mail attachment or a file added by hand. Throws when it cannot be had. */
    suspend fun download(document: OrderDocumentOut): RawBody {
        val path = document.downloadUrl ?: throw ApiError.Detail("This document is no longer available.", NOT_FOUND)
        return api.getOrderResource(path)
    }

    /** Overrides the kind; the model's rewrites leave a person's choice alone from then on. */
    suspend fun setKind(kind: OrderKind) {
        if (_state.value.order == null) return
        adopt(api.updateOrder(orderId, OrderUpdateRequest(kind = kind)))
    }

    /** Runs [action] on this order and answers what to tell the person, or null. Throws the server's refusal. */
    suspend fun perform(action: OrderAction): String? {
        val order = _state.value.order ?: return null
        OrderActionSet.toggle(action, order.flags)?.let { toggle ->
            adopt(api.updateOrder(orderId, toggle.update))
            return toggle.message
        }
        return when (action) {
            OrderAction.Rewrite -> {
                api.rewriteOrder(orderId)
                OrderActionSet.REWRITE_MESSAGE
            }
            OrderAction.Delete -> {
                delete()
                OrderActionSet.DELETED_MESSAGE
            }
            else -> null
        }
    }

    suspend fun delete() {
        api.deleteOrder(orderId)
        _state.update { it.copy(wasDeleted = true) }
    }

    /** Removes a mail from the order for good. Removing the last one deletes the order, which the read after says. */
    suspend fun detachMail(mail: OrderMailOut) {
        api.detachOrderMail(orderId, mail.key)
        load()
    }

    /** Deletes a file added by hand, with its document and codes; deleting the last thing deletes the order. */
    suspend fun deleteFile(document: OrderDocumentOut) {
        val fileId = document.fileId ?: return
        api.deleteOrderFile(orderId, fileId)
        load()
    }

    /** Adds [file] to this order; it shows as being read until it is part of the order, then the order is read again. */
    fun addFile(file: OrderUploadFile) {
        val row = OrderUploadRow(UUID.randomUUID().toString(), file.filename, OrderUploadRow.Phase.Uploading)
        _state.update { it.copy(uploads = it.uploads + row) }

        fun set(phase: OrderUploadRow.Phase) =
            _state.update { s ->
                s.copy(
                    uploads =
                        s.uploads.map {
                            if (it.id ==
                                row.id
                            ) {
                                it.copy(phase = phase)
                            } else {
                                it
                            }
                        },
                )
            }
        scope.launch {
            val outcome = upload.upload(file, orderId) { set(OrderUploadRow.Phase.Reading) }
            when (outcome) {
                is OrderUploadOutcome.Attached -> {
                    dismissUpload(row.id)
                    load()
                }
                is OrderUploadOutcome.Failed -> set(OrderUploadRow.Phase.Failed(outcome.message))
                is OrderUploadOutcome.StillReading ->
                    set(OrderUploadRow.Phase.Failed("Taking longer than usual. It appears here once it has been read."))
            }
        }
    }

    fun dismissUpload(id: String) = _state.update { s -> s.copy(uploads = s.uploads.filterNot { it.id == id }) }

    /** A change to this order re-reads it; its deletion elsewhere ends the screen. */
    fun follow(events: Flow<List<LiveEvent>>) {
        scope.launch {
            events.collect { batch ->
                val mine =
                    batch.map { it.invalidation }.filter {
                        it is LiveInvalidation.Resync ||
                            (it is LiveInvalidation.OrderChanged && (it.orderId == null || it.orderId == orderId))
                    }
                when {
                    mine.isEmpty() -> Unit
                    mine.any {
                        it is LiveInvalidation.OrderChanged && it.orderId == orderId && it.change == "deleted"
                    } ->
                        _state.update { it.copy(wasDeleted = true) }
                    else -> load()
                }
            }
        }
    }

    private fun adopt(detail: OrderDetail) {
        _state.update { it.copy(order = detail, savedAtMs = null, isLoading = false, errorMessage = null) }
        scope.launch { OrderOfflineCopy.save(detail, api, cache) }
    }

    private companion object {
        const val NOT_FOUND = 404
    }
}
