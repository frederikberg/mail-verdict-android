package com.frederikberg.mailverdict.spamreview

import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.kit.spamreview.SpamReviewStore

/** The spam review queue of [connection], kept for as long as it lasts so the reader pages through the rows the screen shows. */
fun AppGraph.spamReviewStore(connection: Connection): SpamReviewStore =
    connectionStores.get(connection, SpamReviewStore::class) { scope ->
        SpamReviewStore(connection.api, scope).also { it.follow(connection.liveEventHub.events) }
    }
