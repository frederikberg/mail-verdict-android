package com.frederikberg.mailverdict.kit.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A lifted event near the bottom or top of the hours: they scroll only under a finger that rests in the edge zone,
 * never under one passing through it or aiming a drop there. Lengths in dp of a 600 dp grid, frames 16 ms apart.
 */
class CalendarAutoScrollTest {
    private fun scroll() = CalendarAutoScroll(zone = 32f, most = 6f, slop = 8f, dwellMs = 300)

    private val height = 600f

    /** The scroll of every frame of a finger at the y [path] gives for each frame, from 0 ms on. */
    private fun CalendarAutoScroll.frames(
        count: Int,
        path: (Int) -> Float,
    ): List<Float> = (0 until count).map { step(path(it), height, it * 16L) }

    @Test
    fun aFingerAimingThroughTheZoneMovesNothing() {
        // Across the whole zone in half a second, a dp a frame: never still for long enough.
        val steps = scroll().frames(31) { 568f + it }
        assertTrue("a moving finger scrolls nothing: $steps", steps.all { it == 0f })
    }

    @Test
    fun aShortRestBeforeTheDropMovesNothing() {
        // An aimed drop: moved into the zone, then held still for 0.15 s.
        val steps = scroll().frames(10) { if (it < 3) 560f + it * 12f else 590f }
        assertTrue(steps.all { it == 0f })
    }

    @Test
    fun aFingerRestingInTheZoneScrollsAfterTheDwellAndDeeperIsFaster() {
        val auto = scroll()
        // Resting at 590 with a tremble within the slop.
        val steps = auto.frames(30) { 590f + if (it % 2 == 0) 3f else -3f }
        val firstScroll = steps.indexOfFirst { it != 0f }
        assertEquals("the first frame 300 ms after the rest began", 19, firstScroll)
        assertTrue(steps.drop(firstScroll).all { it > 0f })
        val atEdge = scroll().frames(20) { 599f }.last()
        val atInner = scroll().frames(20) { 569f }.last()
        assertTrue("deeper is faster: $atEdge > $atInner", atEdge > atInner)
        assertTrue("never faster than the most", atEdge <= 6f)
        assertTrue("the top scrolls up", scroll().frames(20) { 2f }.last() < 0f)
    }

    @Test
    fun movingBeyondTheSlopStartsTheRestAgain() {
        val auto = scroll()
        val steps = auto.frames(30) { if (it < 15) 575f else 595f }
        // The move at frame 15 (240 ms in) begins a new rest, which ends 300 ms later, at frame 34: not in these 30.
        assertTrue(steps.all { it == 0f })
    }

    @Test
    fun onceScrollingTheHoursGoOnWhileTheFingerStaysInTheZoneAndStopOutsideIt() {
        val auto = scroll()
        auto.frames(20) { 590f }
        // Moving within the zone after the hours began to scroll keeps them going.
        assertTrue(auto.step(575f, height, 20 * 16L) > 0f)
        assertEquals("outside the zone nothing", 0f, auto.step(300f, height, 21 * 16L))
        assertEquals("back in the zone, a new rest first", 0f, auto.step(590f, height, 22 * 16L))
    }
}
