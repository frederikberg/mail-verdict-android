package com.frederikberg.mailverdict.kit.live

import com.frederikberg.mailverdict.kit.unlock.DeviceAccessEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * Whether the server is catching up after it lost this person's keys, for the one line that says so.
 *
 * It begins when the server says it is locked, and shows only once that has lasted [Timing.showsAfterMs]: this phone
 * unlocks it within a moment, and a line that came and went in that moment would only unsettle. After the
 * unlocking it stays while the mail that waited arrives, because until then the newest mail in a list is as old
 * as the restart: it ends when nothing has arrived for [Timing.quietForMs].
 */
class CatchingUpWatch(
    private val scope: CoroutineScope,
    private val timing: Timing = Timing(),
    /**
     * Since when. Asked at once, since the server's state says it only while it is locked and this phone is unlocking it, and
     * once more after the unlocking (`unlocked` true) when that came first.
     */
    private val lockedSince: suspend (unlocked: Boolean) -> Instant?,
) {
    data class Timing(
        val showsAfterMs: Long = 1_500,
        val quietForMs: Long = 8_000,
        /** Without any mail at all the line ends this long after the unlocking. */
        val firstMailWithinMs: Long = 40_000,
    )

    private enum class Phase { Idle, Locked, Arriving }

    private val _shown = MutableStateFlow<Reachability.CatchingUp?>(null)

    /** What a screen shows; null for nothing. */
    val shown: StateFlow<Reachability.CatchingUp?> = _shown.asStateFlow()

    private var phase = Phase.Idle
    private var since: Instant? = null
    private var timer: Job? = null

    fun follow(event: DeviceAccessEvent) {
        when (event) {
            DeviceAccessEvent.Locked -> if (serverIsLocked()) scope.launch { noticed(lockedSince(false)) }
            DeviceAccessEvent.Unlocked -> if (serverIsUnlocked()) scope.launch { noticed(lockedSince(true)) }
            DeviceAccessEvent.Refused, DeviceAccessEvent.NotCounted -> Unit
        }
    }

    /** Mail or a synced folder reached the phone: the line lasts a little longer, then goes. */
    @Synchronized
    fun follow(batch: List<LiveEvent>) {
        if (phase != Phase.Arriving) return
        val arrived =
            batch.any {
                it.invalidation is LiveInvalidation.MailNew ||
                    it.invalidation is LiveInvalidation.FolderSynced
            }
        if (arrived) after(timing.quietForMs) { end() }
    }

    /** True when this is news. */
    @Synchronized
    private fun serverIsLocked(): Boolean {
        if (phase == Phase.Locked) return false
        phase = Phase.Locked
        // Still on screen from a moment ago: nothing to wait for.
        if (_shown.value != null) publish() else after(timing.showsAfterMs) { publish() }
        return true
    }

    @Synchronized
    private fun noticed(at: Instant?) {
        if (at == null || since != null || phase == Phase.Idle) return
        since = at
        if (_shown.value != null) publish()
    }

    /** True when it is not known yet since when. */
    @Synchronized
    private fun serverIsUnlocked(): Boolean {
        if (phase != Phase.Locked) return false
        phase = Phase.Arriving
        publish()
        after(timing.firstMailWithinMs) { end() }
        return since == null
    }

    private fun publish() {
        _shown.value = Reachability.CatchingUp(since, locked = phase == Phase.Locked)
    }

    private fun end() {
        phase = Phase.Idle
        since = null
        _shown.value = null
    }

    private fun after(
        delayMs: Long,
        then: () -> Unit,
    ) {
        timer?.cancel()
        timer =
            scope.launch {
                delay(delayMs)
                synchronized(this@CatchingUpWatch) { if (coroutineContext[Job]?.isActive == true) then() }
            }
    }
}
