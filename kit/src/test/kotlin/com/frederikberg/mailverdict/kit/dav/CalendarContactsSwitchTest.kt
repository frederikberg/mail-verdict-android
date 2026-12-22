package com.frederikberg.mailverdict.kit.dav

import org.junit.Assert.assertEquals
import org.junit.Test

class CalendarContactsSwitchTest {
    /** Each of the three conditions alone keeps the areas hidden: only all together show them. */
    @Test
    fun theAreasShowOnlyWhenEveryConditionHolds() {
        val shown = mutableListOf<Triple<Boolean, Boolean, Boolean>>()
        for (switchOn in listOf(false, true)) {
            for (serverReady in listOf(false, true)) {
                for (hasServer in listOf(false, true)) {
                    if (CalendarContactsSwitch.shows(switchOn, serverReady, hasServer)) {
                        shown += Triple(switchOn, serverReady, hasServer)
                    }
                }
            }
        }
        assertEquals(listOf(Triple(true, true, true)), shown)
    }
}
