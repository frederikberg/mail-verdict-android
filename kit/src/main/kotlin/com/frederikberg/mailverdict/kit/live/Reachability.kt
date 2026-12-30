package com.frederikberg.mailverdict.kit.live

import com.frederikberg.mailverdict.kit.format.MailFormat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/** Whether the server can be reached right now, as every screen shows it: the one answer the list and the reader both read, so they never disagree about being offline. */
sealed interface Reachability {
    data object Online : Reachability

    /** The device has no network path at all. */
    data object Offline : Reachability

    /** The device has a path, but the server's live stream has not come back within its grace period: the server, a VPN or the proxy in front of it is down. */
    data object ServerUnreachable : Reachability

    /**
     * The server restarted and is, or was until a moment ago, without this person's keys, [since] when it last worked
     * on their mail. While [locked] nothing can be written; afterwards everything works again and the mail that
     * waited is still arriving.
     */
    data class CatchingUp(
        val since: Instant?,
        val locked: Boolean,
    ) : Reachability

    /** Whether a change can go to the server now. */
    val acceptsChanges: Boolean get() = this == Online || (this is CatchingUp && !locked)

    /** "Mail since 03:02 is still arriving", the same line on every screen. */
    fun catchingUpText(now: Instant = Instant.now()): String? {
        if (this !is CatchingUp) return null
        if (since == null) return "Mail is still arriving"
        val zone = ZoneId.systemDefault()
        val yesterday = since.atZone(zone).toLocalDate() == now.atZone(zone).toLocalDate().minusDays(1)
        val moment = MailFormat.moment(since, now, zone)
        return "Mail since ${if (yesterday) "yesterday ${moment.substringAfter(", ")}" else moment} is still arriving"
    }

    companion object {
        /**
         * [stream] is [LiveEventHub.visibleConnectionState], already past its grace period. A locked server refuses the
         * stream too, so [catchingUp] is asked about first.
         */
        fun of(
            pathAvailable: Boolean,
            stream: ConnectionState,
            catchingUp: CatchingUp? = null,
        ): Reachability =
            when {
                !pathAvailable -> Offline
                catchingUp != null -> catchingUp
                stream == ConnectionState.Connected -> Online
                stream == ConnectionState.Reconnecting -> ServerUnreachable
                else -> Offline
            }
    }
}

/** What the platform tells the app about the device's network path. Implemented over `ConnectivityManager` in the app. */
interface Connectivity {
    val isOnline: Boolean

    /** Calls [listener] with the new state on every change; the registration lasts as long as the process. */
    fun observe(listener: (online: Boolean) -> Unit)
}

/**
 * The device's network path as state a view can observe. A path lost for less than [offlineGraceMs]
 * does not count: a handover between Wi-Fi and cellular reports a brief loss, and showing "offline"
 * for it would flash a banner for nothing. A path coming back counts at once.
 */
class NetworkStatus(
    private val scope: CoroutineScope,
    connectivity: Connectivity,
    private val offlineGraceMs: Long = DEFAULT_OFFLINE_GRACE_MS,
) {
    private val _pathAvailable = MutableStateFlow(connectivity.isOnline)
    val pathAvailable: StateFlow<Boolean> = _pathAvailable

    private var pendingLoss: Job? = null

    init {
        connectivity.observe(::pathChanged)
    }

    @Synchronized
    private fun pathChanged(online: Boolean) {
        pendingLoss?.cancel()
        pendingLoss = null
        if (online) {
            _pathAvailable.value = true
            return
        }
        pendingLoss =
            scope.launch {
                delay(offlineGraceMs)
                _pathAvailable.value = false
            }
    }

    companion object {
        const val DEFAULT_OFFLINE_GRACE_MS: Long = 2_000
    }
}
