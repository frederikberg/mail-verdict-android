package com.frederikberg.mailverdict.kit.calendar

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Where the hours stand after a move, in the cases a phone meets: room enough, a drop low in a tall window, and a
 * short window (a phone on its side) where the event and the room at the bottom do not fit together.
 */
class CalendarDropScrollTest {
    // Hours of 48 units; the window shows 600, the bottom 150 are kept clear, the hours scroll up to 600.
    private fun after(
        offset: Float,
        top: Float,
        bottom: Float,
        height: Float = 600f,
        keepClear: Float = 150f,
    ) = CalendarDropScroll.offsetAfter(offset, top, bottom, height, keepClear, most = 600f)

    @Test
    fun anEventAlreadyClearMovesNothing() {
        assertEquals(100f, after(offset = 100f, top = 300f, bottom = 348f), 0f)
    }

    @Test
    fun anEventLowInTheHoursComesUpJustSoFarThatItsEndIsClear() {
        assertEquals(98f, after(offset = 0f, top = 500f, bottom = 548f), 0f)
    }

    @Test
    fun inAShortWindowTheEventsStartStaysInSight() {
        // 200 show and 150 are kept clear: its end clear would put its start 50 above the top.
        assertEquals(500f, after(offset = 400f, top = 500f, bottom = 600f, height = 200f), 0f)
    }

    @Test
    fun theHoursNeverGoBackNorPastTheirEnd() {
        assertEquals("start above the top already", 400f, after(offset = 400f, top = 380f, bottom = 900f), 0f)
        assertEquals(600f, after(offset = 500f, top = 1100f, bottom = 1148f), 0f)
    }
}
