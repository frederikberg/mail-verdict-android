package com.frederikberg.mailverdict.kit.shell

import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class InvitationBadgeTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun tearDown() = runBlocking { scope.coroutineContext.job.cancelAndJoin() }

    @Test
    fun theServersNumberIsTakenAsToldAndAnEventChangeAsksAgain() =
        runBlocking {
            val reads = AtomicInteger()
            val badge = InvitationBadge({ 10 + reads.incrementAndGet() }, scope)
            val events = MutableSharedFlow<List<LiveEvent>>(extraBufferCapacity = 4)
            badge.follow(events)
            withTimeout(5_000) { events.subscriptionCount.first { it > 0 } }
            badge.start()
            withTimeout(5_000) { badge.count.first { it == 11 } }

            events.emit(listOf(LiveEvent(LiveInvalidation.CalendarInvitationsChanged(3), 0)))
            withTimeout(5_000) { badge.count.first { it == 3 } }
            assertEquals("a number the server sent is not read again", 1, reads.get())

            events.emit(
                listOf(LiveEvent(LiveInvalidation.CalendarObjectChanged("e", "c", "update", null, null, false), 0)),
            )
            withTimeout(5_000) { badge.count.first { it == 12 } }
            Unit
        }
}
