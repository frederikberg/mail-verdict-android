package com.frederikberg.mailverdict.calendar

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.lifecycle.Lifecycle
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneId

/**
 * A calendar left open overnight: the phone is locked in the evening and unlocked in the morning. The
 * screen reads the clock again as it comes back, rather than at the next minute its timer would wake.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CalendarNewDayTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun comingBackToTheForegroundReadsTheClockAgain() {
        val berlin = ZoneId.of("Europe/Berlin")
        var clock = Instant.parse("2026-12-22T22:59:30Z")
        // No virtual time passes on its own, so only the return to the foreground can move the day.
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Text(rememberNow { clock }.atZone(berlin).toLocalDate().toString(), Modifier.testTag("day"))
        }
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("day").assertTextEquals("2026-12-22")

        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        clock = Instant.parse("2026-12-23T06:30:00Z")
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.mainClock.advanceTimeByFrame()

        compose.onNodeWithTag("day").assertTextEquals("2026-12-23")
    }
}
