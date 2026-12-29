package com.frederikberg.mailverdict.kit.api

import com.frederikberg.mailverdict.contract.OrderCatchUpRequest
import com.frederikberg.mailverdict.contract.OrderCatchUpResponse
import com.frederikberg.mailverdict.contract.OrderCodeOut
import com.frederikberg.mailverdict.contract.OrderDetachRequest
import com.frederikberg.mailverdict.contract.OrderDetail
import com.frederikberg.mailverdict.contract.OrderFileStatus
import com.frederikberg.mailverdict.contract.OrderListRequest
import com.frederikberg.mailverdict.contract.OrderListResponse
import com.frederikberg.mailverdict.contract.OrderUpdateRequest
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.net.FormFile
import com.frederikberg.mailverdict.kit.net.MultipartForm
import com.frederikberg.mailverdict.kit.net.RawBody
import com.frederikberg.mailverdict.kit.net.sendForm

/**
 * One page of orders. [state] is `all` or `open`; [kind] is `all`, `ticket`, `order` or `other`;
 * [sort] is `activity` (newest mail or file first) or `event` (the timeline's day, latest first);
 * [before] is the previous page's `next_cursor`; a blank [query] is not sent.
 */
suspend fun ApiClient.listOrders(
    state: String = "all",
    favorites: Boolean = false,
    kind: String = "all",
    sort: String = "activity",
    query: String? = null,
    before: String? = null,
    limit: Int = 50,
): OrderListResponse =
    send(
        OrderListResponse.serializer(),
        "/orders/list",
        method = "POST",
        body =
            encode(
                OrderListRequest.serializer(),
                OrderListRequest(
                    state,
                    favorites.takeIf {
                        it
                    },
                    kind,
                    sort,
                    query?.takeIf { it.isNotBlank() },
                    before,
                    limit,
                ),
            ),
        isRead = true,
    )

suspend fun ApiClient.getOrder(orderId: String): OrderDetail = send(OrderDetail.serializer(), "/orders/$orderId")

/** Changes whichever flags [request] names and answers the order as it now stands. */
suspend fun ApiClient.updateOrder(
    orderId: String,
    request: OrderUpdateRequest,
): OrderDetail =
    send(
        OrderDetail.serializer(),
        "/orders/$orderId",
        method = "PATCH",
        body = encode(OrderUpdateRequest.serializer(), request),
    )

suspend fun ApiClient.deleteOrder(orderId: String) = sendNoContent("/orders/$orderId", "DELETE")

/** Queues a new summary; the order's `text_stale` says when it is on its way. */
suspend fun ApiClient.rewriteOrder(orderId: String) = sendNoContent("/orders/$orderId/rewrite", "POST")

/**
 * Removes one mail ([mailKey] is the mail's own key in the order, never its message id). The answer
 * carries the order as it stands, or null when the order was emptied and deleted; callers read the
 * order again instead, which also tells them whether it still exists.
 */
suspend fun ApiClient.detachOrderMail(
    orderId: String,
    mailKey: String,
    moveTo: String? = null,
) = sendNoContent(
    "/orders/$orderId/mails/$mailKey/detach",
    "POST",
    body = encode(OrderDetachRequest.serializer(), OrderDetachRequest(moveTo)),
)

/** Reads recent mail of one account for orders it missed; [OrderCatchUpRequest.dryRun] only counts. */
suspend fun ApiClient.catchUpOrders(request: OrderCatchUpRequest): OrderCatchUpResponse =
    send(
        OrderCatchUpResponse.serializer(),
        "/orders/catch-up",
        method = "POST",
        body = encode(OrderCatchUpRequest.serializer(), request),
    )

/**
 * Adds a file by hand, to [orderId] or wherever the server places it. The server answers at once with
 * a `pending` status; [getOrderFileStatus] says where it went. A 413 means the file is too large.
 */
suspend fun ApiClient.uploadOrderFile(
    data: ByteArray,
    filename: String,
    contentType: String?,
    orderId: String? = null,
): OrderFileStatus =
    sendForm(
        OrderFileStatus.serializer(),
        "/orders/files",
        MultipartForm.build(
            fields = listOfNotNull(orderId?.let { "order_id" to it }),
            files = listOf(FormFile("file", filename, contentType, data)),
        ),
    )

suspend fun ApiClient.getOrderFileStatus(fileId: String): OrderFileStatus =
    send(OrderFileStatus.serializer(), "/orders/files/$fileId")

suspend fun ApiClient.deleteOrderFile(
    orderId: String,
    fileId: String,
) = sendNoContent("/orders/$orderId/files/$fileId", "DELETE")

/**
 * The bytes behind a document's `download_url` or a code's `image_url`: server paths carrying the
 * `/api` prefix. Anything else (another host, another prefix) is refused rather than fetched with the
 * credential.
 */
suspend fun ApiClient.getOrderResource(
    serverPath: String,
    query: List<Pair<String, String>> = emptyList(),
): RawBody {
    val path =
        orderResourcePath(serverPath.substringBefore('?'))
            ?: throw ApiError.Detail("This document is not available.", 404)
    val own =
        serverPath
            .substringAfter('?', "")
            .split('&')
            .filter { it.isNotEmpty() }
            .map { decode(it.substringBefore('=')) to decode(it.substringAfter('=', "")) }
    return sendRaw(path, own + query)
}

/** The PNG of a code, drawn large enough for a scanner: [scale] is pixels per module. */
suspend fun ApiClient.getOrderCodeImage(
    code: OrderCodeOut,
    scale: Int = 8,
): ByteArray = getOrderResource(code.imageUrl, query("scale" to scale)).data

/** A server path as the request factory takes it (without `/api`), or null for anything that is not one. */
internal fun orderResourcePath(serverPath: String): String? {
    if (!serverPath.startsWith(API_PREFIX) || serverPath.contains("..") || serverPath.contains("://")) return null
    return serverPath.removePrefix("/api").takeIf { it.length > 1 }
}

private fun decode(text: String): String = java.net.URLDecoder.decode(text, "UTF-8")

private const val API_PREFIX = "/api/"
