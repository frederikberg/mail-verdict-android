package com.frederikberg.mailverdict.alerts

import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.kit.alerts.AlertsStore
import com.frederikberg.mailverdict.kit.session.Connection

/** The alert list and the bell's count of [connection], kept for as long as it lasts and handed to the shell. */
fun AppGraph.alertsStore(connection: Connection): AlertsStore =
    connectionStores.get(connection, AlertsStore::class) { scope ->
        AlertsStore(connection.api, scope, { push.subscriptionId }, push::refresh)
            .also {
                it.follow(connection.liveEventHub.events)
                // The Mail tab's dot is the bell's count, kept by the shell for the next start.
                shell.followBell(it.badge, scope)
            }
    }
