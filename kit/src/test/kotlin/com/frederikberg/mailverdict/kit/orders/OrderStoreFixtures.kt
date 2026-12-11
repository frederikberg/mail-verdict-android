package com.frederikberg.mailverdict.kit.orders

import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.OrderCodeOut
import com.frederikberg.mailverdict.contract.OrderDetail
import com.frederikberg.mailverdict.contract.OrderFactKind
import com.frederikberg.mailverdict.contract.OrderFactOut
import com.frederikberg.mailverdict.contract.OrderKind
import com.frederikberg.mailverdict.contract.OrderListItem
import com.frederikberg.mailverdict.contract.OrderListResponse
import com.frederikberg.mailverdict.contract.OrderMailOut
import com.frederikberg.mailverdict.kit.TestServer
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ReadRetryPolicy
import com.frederikberg.mailverdict.kit.net.RequestFactory
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import okhttp3.OkHttpClient

/** Orders as the server would send them, and a client for a server or for no server at all. */
internal object OrderStoreFixtures {
    fun api(baseUrl: String) =
        ApiClient(
            RequestFactory(baseUrl, "Test phone") { AuthMode.None },
            OkHttpClient(),
            readRetry = ReadRetryPolicy(delaysMs = emptyList()),
        )

    /** A port nothing listens on: every request fails without an answer, as with no reception. */
    fun unreachable() = api("http://127.0.0.1:9")

    fun item(
        id: String,
        kind: OrderKind = OrderKind.Order,
        day: String? = null,
        favorite: Boolean = false,
        updatedAt: String = "2026-05-01T00:00:00+00:00",
    ) = OrderListItem(
        id = id,
        merchant = "Merchant $id",
        subject = "Subject $id",
        status = "shipped",
        title = "t",
        isOpen = true,
        icon = if (kind == OrderKind.Ticket) "train" else "package",
        summaryPreview = "preview",
        mailCount = 1,
        updatedAt = updatedAt,
        isFavorite = favorite,
        kind = kind,
        eventStart = day,
        timelineDate = day,
    )

    fun codeFact(
        orderId: String,
        factId: String,
    ) = OrderFactOut(
        id = factId,
        kind = OrderFactKind.Code,
        label = "Ticket code",
        value = "",
        code = OrderCodeOut("QR", "PAYLOAD", "/api/orders/$orderId/codes/$factId.png", 1),
    )

    fun detail(
        id: String,
        kind: OrderKind = OrderKind.Order,
        favorite: Boolean = false,
        facts: List<OrderFactOut> = emptyList(),
        mails: List<OrderMailOut> = emptyList(),
    ) = OrderDetail(
        id = id,
        merchant = "Merchant $id",
        subject = "Subject $id",
        status = "shipped",
        title = "t",
        isOpen = true,
        icon = "package",
        summaryPreview = "preview",
        mailCount = mails.size,
        updatedAt = "2026-05-01T00:00:00+00:00",
        isFavorite = favorite,
        kind = kind,
        summary = "summary",
        facts = facts,
        mails = mails,
    )

    fun mail(key: String) =
        OrderMailOut(
            key = key,
            accountId = "acc",
            messageId = "m-$key",
            subject = "Your order",
            fromAddr = "shop@example.com",
            receivedAt = "2026-05-01T08:00:00+00:00",
            attachedBy = "ai",
        )

    fun page(
        items: List<OrderListItem>,
        hasMore: Boolean = false,
        cursor: String? = null,
    ): MockResponse =
        TestServer.json(
            ContractJson.encodeToString(OrderListResponse.serializer(), OrderListResponse(items, hasMore, cursor)),
        )

    fun json(detail: OrderDetail): MockResponse =
        TestServer.json(
            ContractJson.encodeToString(OrderDetail.serializer(), detail),
        )

    fun png(): MockResponse =
        MockResponse
            .Builder()
            .code(200)
            .addHeader("Content-Type", "image/png")
            .body("PNG")
            .build()

    /** Waits for something a store does in the background. */
    fun <T> eventually(
        timeoutMs: Long = 5_000,
        probe: suspend () -> T?,
    ): T =
        runBlocking {
            withTimeout(timeoutMs) {
                var value = probe()
                while (value == null) {
                    delay(10)
                    value = probe()
                }
                value
            }
        }
}
