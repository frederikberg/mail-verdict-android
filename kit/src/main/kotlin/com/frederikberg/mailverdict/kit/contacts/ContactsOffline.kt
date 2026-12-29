package com.frederikberg.mailverdict.kit.contacts

import com.frederikberg.mailverdict.kit.live.OfflineNotice
import com.frederikberg.mailverdict.kit.live.Reachability

/**
 * The capsule over the contacts list: what is wrong and how old the list on screen is, in the words the
 * failed-refresh line uses for the same fact ("Offline · list from 14:02"). [listFrom] is when the list was
 * last read whole, as the phone's clock writes it; it is named only when the list on screen is that old
 * ([unreachable]: the last refresh did not reach the server). Null while the list is live.
 */
object ContactsOffline {
    fun notice(
        reachability: Reachability,
        unreachable: Boolean,
        listFrom: String?,
    ): OfflineNotice? {
        reachability.catchingUpText()?.let { return OfflineNotice(it) }
        val state =
            when {
                reachability == Reachability.Offline -> "Offline"
                reachability == Reachability.ServerUnreachable || unreachable -> "Server unreachable"
                else -> return null
            }
        val from = listFrom?.takeIf { unreachable }?.let { "list from $it" }
        return OfflineNotice(listOfNotNull(state, from).joinToString(" · "))
    }
}
