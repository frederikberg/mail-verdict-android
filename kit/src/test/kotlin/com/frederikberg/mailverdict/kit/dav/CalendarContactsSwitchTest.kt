package com.frederikberg.mailverdict.kit.dav

import org.junit.Assert.assertEquals
import org.junit.Test

class CalendarContactsSwitchTest {
    /** Each condition alone keeps the areas hidden: only the switch and a calendar server together show them. */
    @Test
    fun theAreasShowOnlyWhenEveryConditionHolds() {
        val shown = mutableListOf<Pair<Boolean, Boolean>>()
        for (switchOn in listOf(false, true)) {
            for (hasServer in listOf(false, true)) {
                val offered = CalendarContactsSwitch.areasAreOffered(switchOn)
                if (CalendarContactsSwitch.areasAreReachable(offered, hasServer)) shown += switchOn to hasServer
            }
        }
        assertEquals(listOf(true to true), shown)
    }
}
