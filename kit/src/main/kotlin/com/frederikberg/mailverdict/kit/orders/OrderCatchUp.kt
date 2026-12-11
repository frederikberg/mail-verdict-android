package com.frederikberg.mailverdict.kit.orders

import com.frederikberg.mailverdict.contract.AccountResponse
import com.frederikberg.mailverdict.contract.OrderCatchUpRequest
import com.frederikberg.mailverdict.kit.api.catchUpOrders
import com.frederikberg.mailverdict.kit.net.ApiClient

/**
 * "Look through recent mail": counts first (the server's dry run, which queues nothing), then reads.
 * Mail already read for orders is never read twice, whatever the number of days.
 */
class OrderCatchUp(
    private val api: ApiClient,
) {
    /** How many mails of the last [days] days the model would read. */
    suspend fun preview(
        accountId: String,
        days: Int,
    ): Int = api.catchUpOrders(OrderCatchUpRequest(accountId, clamp(days), dryRun = true)).passed

    /** Queues them and answers how many were queued. */
    suspend fun start(
        accountId: String,
        days: Int,
    ): Int = api.catchUpOrders(OrderCatchUpRequest(accountId, clamp(days))).queued

    companion object {
        const val DEFAULT_DAYS = 90
        const val MAX_DAYS = 365

        fun clamp(days: Int): Int = days.coerceIn(1, MAX_DAYS)

        /** The accounts it can run on: those that collect orders. */
        fun eligible(accounts: List<AccountResponse>): List<AccountResponse> = accounts.filter { it.ordersEnabled }
    }
}
