@file:OptIn(ExperimentalCoroutinesApi::class)

package com.frederikberg.mailverdict.kit.live

import com.frederikberg.mailverdict.kit.unlock.DeviceAccessEvent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class CatchingUpWatchTest {
    private val since = Instant.parse("2026-12-29T02:02:00Z")
    private val mail = listOf(LiveEvent(LiveInvalidation.MailNew("a", "f", "m"), 0))

    private fun TestScope.watch() = CatchingUpWatch(backgroundScope) { since }

    private fun TestScope.after(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    @Test
    fun aServerUnlockedInAMomentShowsNoLineBeforeIt() =
        runTest {
            val watch = watch()
            watch.follow(DeviceAccessEvent.Locked)
            after(1_400)
            assertNull(watch.shown.value)
            after(200)
            assertEquals(Reachability.CatchingUp(since, locked = true), watch.shown.value)
        }

    @Test
    fun theLineStaysWhileMailArrivesAndThenGoes() =
        runTest {
            val watch = watch()
            watch.follow(DeviceAccessEvent.Locked)
            after(2_000)
            watch.follow(DeviceAccessEvent.Unlocked)
            assertEquals(Reachability.CatchingUp(since, locked = false), watch.shown.value)
            repeat(3) {
                after(7_000)
                watch.follow(mail)
            }
            after(7_900)
            assertTrue(watch.shown.value != null)
            after(200)
            assertNull(watch.shown.value)
        }

    /** The unlocking overtook the question: the history answers it. */
    @Test
    fun sinceWhenIsStillSaidWhenTheUnlockingCameFirst() =
        runTest {
            val watch = CatchingUpWatch(backgroundScope) { unlocked -> since.takeIf { unlocked } }
            watch.follow(DeviceAccessEvent.Locked)
            after(100)
            watch.follow(DeviceAccessEvent.Unlocked)
            runCurrent()
            assertEquals(Reachability.CatchingUp(since, locked = false), watch.shown.value)
        }

    @Test
    fun withoutAnyMailTheLineEndsByItself() =
        runTest {
            val watch = watch()
            watch.follow(DeviceAccessEvent.Locked)
            after(2_000)
            watch.follow(DeviceAccessEvent.Unlocked)
            after(39_000)
            assertTrue(watch.shown.value != null)
            after(1_100)
            assertNull(watch.shown.value)
        }

    @Test
    fun theLineIsTheSameWordsEverywhereAndOnlyALockedServerRefusesChanges() {
        val now = Instant.parse("2026-12-29T09:00:00Z")
        val locked = Reachability.CatchingUp(null, locked = true)
        assertEquals("Mail is still arriving", locked.catchingUpText(now))
        assertTrue(!locked.acceptsChanges && Reachability.CatchingUp(null, locked = false).acceptsChanges)
        assertEquals(
            Reachability.CatchingUp(null, true),
            Reachability.of(pathAvailable = true, ConnectionState.Reconnecting, locked),
        )
        assertEquals(Reachability.Offline, Reachability.of(pathAvailable = false, ConnectionState.Reconnecting, locked))
    }
}
