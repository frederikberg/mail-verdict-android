package com.frederikberg.mailverdict.kit.orders

import com.frederikberg.mailverdict.contract.OrderDetail
import com.frederikberg.mailverdict.contract.OrderKind
import com.frederikberg.mailverdict.contract.OrderListItem
import com.frederikberg.mailverdict.kit.api.getOrder
import com.frederikberg.mailverdict.kit.api.getOrderCodeImage
import com.frederikberg.mailverdict.kit.cache.OrderOfflineCache
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * The copy of an order a ticket needs where there is no reception: its detail and the PNG of every
 * code. Written whenever an order is read, and ahead of time for the tickets coming up, so a code shown
 * at a gate does not depend on the gate's network.
 */
object OrderOfflineCopy {
    /** How many upcoming tickets are kept ready without being opened first. */
    const val UPCOMING_LIMIT = 12

    /** Today's and later tickets, the nearest first. */
    fun upcoming(
        items: List<OrderListItem>,
        today: String,
    ): List<OrderListItem> =
        items
            .filter { it.kind == OrderKind.Ticket && (it.timelineDay ?: "") >= today }
            .sortedBy { it.timelineDay }
            .take(UPCOMING_LIMIT)

    /** Saves the detail first (useful without its images), then each code not saved yet. */
    suspend fun save(
        detail: OrderDetail,
        api: ApiClient,
        cache: OrderOfflineCache,
    ) {
        cache.saveOrder(detail)
        for (fact in detail.codeFacts) {
            val code = fact.code ?: continue
            if (cache.code(fact.id) != null) continue
            val png = attempt { api.getOrderCodeImage(code) } ?: continue
            cache.saveCode(fact.id, png)
        }
    }

    /** Makes sure each upcoming ticket of [items] has a current copy, reading only those that do not. */
    suspend fun prepare(
        items: List<OrderListItem>,
        today: String,
        api: ApiClient,
        cache: OrderOfflineCache,
    ) {
        for (item in upcoming(items, today)) {
            currentCoroutineContext().ensureActive()
            if (isCurrent(item, cache)) continue
            val detail = attempt { api.getOrder(item.id) } ?: continue
            save(detail, api, cache)
        }
    }

    /** The saved detail is the server's current version and every code of it is saved. */
    internal suspend fun isCurrent(
        item: OrderListItem,
        cache: OrderOfflineCache,
    ): Boolean {
        val saved = cache.order(item.id) ?: return false
        if (saved.detail.updatedAt != item.updatedAt) return false
        return saved.detail.codeFacts.all { cache.code(it.id) != null }
    }

    private suspend fun <T> attempt(block: suspend () -> T): T? =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: ApiError) {
            null
        }
}
