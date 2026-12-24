package com.frederikberg.mailverdict.kit.dav

import org.junit.Assert.assertEquals
import org.junit.Test

class CalendarContactsSwitchTest {
    /**
     * Each condition alone keeps the areas hidden: only the build switch, a server listing the feature and a
     * calendar server together show them. A server older than the features list sends none.
     */
    @Test
    fun theAreasShowOnlyWhenEveryConditionHolds() {
        val shown = mutableListOf<Triple<Boolean, List<String>, Boolean>>()
        val answers = listOf(emptyList(), listOf("orders"), listOf(CalendarContactsSwitch.SERVER_FEATURE))
        for (switchOn in listOf(false, true)) {
            for (features in answers) {
                for (hasServer in listOf(false, true)) {
                    val offered = CalendarContactsSwitch.areasAreOffered(features, switchOn)
                    if (CalendarContactsSwitch.areasAreReachable(offered, hasServer)) {
                        shown += Triple(switchOn, features, hasServer)
                    }
                }
            }
        }
        assertEquals(listOf(Triple(true, listOf(CalendarContactsSwitch.SERVER_FEATURE), true)), shown)
    }
}
