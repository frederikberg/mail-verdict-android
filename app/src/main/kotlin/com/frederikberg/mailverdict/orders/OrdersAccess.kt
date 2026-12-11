package com.frederikberg.mailverdict.orders

import android.content.Context
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.kit.cache.FileOrderOfflineCache
import com.frederikberg.mailverdict.kit.cache.NoOrderOfflineCache
import com.frederikberg.mailverdict.kit.cache.OrderOfflineCache
import com.frederikberg.mailverdict.kit.orders.OrderDetailStore
import com.frederikberg.mailverdict.kit.orders.OrderListStore
import com.frederikberg.mailverdict.kit.orders.OrderViewPersistence
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.maillist.serverDirectory
import java.io.File

/** The orders list of [connection], kept for as long as it lasts so coming back from an order finds it as it was. */
fun AppGraph.orderListStore(
    connection: Connection,
    context: Context,
): OrderListStore =
    connectionStores.get(connection, OrderListStore::class) { scope ->
        OrderListStore(
            connection.api,
            scope,
            orderCache(connection),
            AndroidOrderViewPersistence(context.applicationContext, fixtureMode),
        ).also { it.follow(connection.liveEventHub.events) }
    }

/** One order of [connection]; the code screen and the detail share it. */
fun AppGraph.orderDetailStore(
    connection: Connection,
    orderId: String,
): OrderDetailStore =
    connectionStores.get(connection, "order:$orderId") { scope ->
        OrderDetailStore(orderId, connection.api, scope, orderCache(connection)).also {
            it.follow(connection.liveEventHub.events)
        }
    }

/**
 * Beside the mail kept for the same server, so signing out removes it with the mail; none in a fixture
 * run, which keeps nothing.
 */
private fun AppGraph.orderCache(connection: Connection): OrderOfflineCache =
    if (fixtureMode) {
        NoOrderOfflineCache
    } else {
        FileOrderOfflineCache(File(File(mailCacheRoot, serverDirectory(connection.serverUrl)), "orders"))
    }

/** The chosen view across launches; a fixture run gets its own file. */
private class AndroidOrderViewPersistence(
    context: Context,
    fixtureMode: Boolean,
) : OrderViewPersistence {
    private val prefs =
        context.getSharedPreferences(
            if (fixtureMode) "orders-fixture" else "orders",
            Context.MODE_PRIVATE,
        )

    override fun load(): String? = prefs.getString(VIEW, null)

    override fun save(encoded: String) {
        prefs.edit().putString(VIEW, encoded).apply()
    }

    private companion object {
        const val VIEW = "view"
    }
}
