package com.frederikberg.mailverdict.calendar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.frederikberg.mailverdict.contacts.ContactsLook
import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.InvitationListResponse
import com.frederikberg.mailverdict.kit.calendar.CalendarClock
import com.frederikberg.mailverdict.kit.calendar.InvitationRow
import com.frederikberg.mailverdict.kit.calendar.InvitationsList
import com.frederikberg.mailverdict.kit.calendar.Reply
import com.frederikberg.mailverdict.kit.fixtures.EventFixtures
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.serialization.builtins.ListSerializer
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The invitations list drawn from the fixture run's list at the pictures' moment, in light, dark and the larger
 * text sizes, on a narrow and a short phone; offline, failed over a copy, empty, unavailable; a row opened from
 * outside brought into view, its fold opened. Each is handed exactly the callbacks its route wires.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class InvitationsScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val done = mutableListOf<String>()
    private val clock = CalendarClock(CalendarTestData.zone, clock24 = true)
    private val routes = CalendarTestData.routes()
    private val calendars =
        ContractJson.decodeFromString(
            ListSerializer(CalendarResponse.serializer()),
            routes.getValue("GET /api/calendars"),
        )
    private val items =
        ContractJson
            .decodeFromString(InvitationListResponse.serializer(), routes.getValue("GET /api/calendar/invitations"))
            .items

    private fun shown(
        target: String? = null,
        offline: Boolean = false,
    ) = InvitationsScreenState(
        phase = InvitationsScreenState.Phase.Shown,
        sections =
            InvitationsList.sections(
                items,
                calendars,
                mapOf(EventFixtures.PLANNING to "Room Oslo"),
                CalendarTestData.now,
                clock,
            ),
        offlineLine = if (offline) "Offline · list from 13:47. Answering and Not now need a connection." else null,
        offline = offline,
        target = target,
        calendars = calendars,
    )

    private val callbacks =
        InvitationsCallbacks(
            onBack = { done += "back" },
            onButton = { row, button -> done += "${row.title}:${button.title}" },
            onOpen = { done += "open:${it.title}" },
            onSetAllAside = { done += "set all aside" },
            onBringAllBack = { done += "bring all back" },
            onRetry = { done += "retry" },
            onAddTo = { row, calendar -> done += "${row.title}:${calendar.displayName}" },
            onTargetShown = { done += "target shown" },
        )

    private fun picture(name: String) =
        compose.onRoot().captureRoboImage(
            "build/outputs/roborazzi/calendar-c8-3$name.png",
        )

    /** Dark and text sizes, switched under one composition: a rule takes one `setContent` per test. */
    private var look by mutableStateOf(Look())

    private data class Look(
        val dark: Boolean = false,
        val scale: Float? = null,
    )

    private fun show(content: @Composable () -> Unit) =
        compose.setContent { ContactsLook(dark = look.dark, scale = look.scale, content = content) }

    private fun everyLook(name: String) {
        for ((suffix, next) in listOf(
            "" to Look(),
            "-dark" to Look(dark = true),
            "-larger" to Look(scale = 1.5f),
            "-large" to Look(scale = 2f),
        )) {
            look = next
            compose.waitForIdle()
            picture("$name$suffix")
        }
        look = Look()
        compose.waitForIdle()
    }

    @Test
    fun theListShowsWhatWaitsInItsSectionsWithItsCountAndAnswersInPlace() {
        show { InvitationsScreen(shown(), callbacks) }
        everyLook("")
        compose.onNodeWithText("Waiting for your answer · 2").assertIsDisplayed()
        compose
            .onNodeWithTag(
                InvitationsTags.button("event:${EventFixtures.PLANNING}", Reply.Accepted.label),
            ).performClick()
        compose.onNodeWithTag(InvitationsTags.aside("event:${EventFixtures.PLANNING}")).performClick()
        compose.onNodeWithTag(InvitationsTags.title("event:${EventFixtures.PLANNING}")).performClick()
        assertEquals(
            listOf("Quarterly planning Q1:Accept", "Quarterly planning Q1:Not now", "open:Quarterly planning Q1"),
            done,
        )
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xxhdpi")
    fun aNarrowPhoneKeepsEveryLineAndPutsButtonsThatDoNotFitUnderEachOther() {
        show { InvitationsScreen(shown(), callbacks) }
        compose.waitForIdle()
        picture("-360")
        look = Look(scale = 1.3f)
        compose.waitForIdle()
        picture("-360-1.3")
    }

    /** Landscape on a phone: the list still reads and every card's buttons are reachable by scrolling. */
    @Test
    @Config(qualifiers = "w740dp-h360dp-xxhdpi")
    fun aShortWindowStillShowsTheList() {
        show { InvitationsScreen(shown(), callbacks) }
        compose.waitForIdle()
        picture("-short")
    }

    /** A notification about the invitation in no calendar opens the list with its row on screen. */
    @Test
    fun theRowTheListWasOpenedForIsOnScreen() {
        val bookClub = items.single { it.summary == "Book club: January" }.item
        show { InvitationsScreen(shown(target = bookClub), callbacks) }
        compose.waitForIdle()
        compose.onNodeWithTag(InvitationsTags.row(bookClub)).assertIsDisplayed()
        assertEquals(listOf("target shown"), done)
    }

    /** A row set aside, opened from outside: its fold opens and the row is on screen. */
    @Test
    fun aRowSetAsideTheListWasOpenedForOpensItsFold() {
        val demo = "event:${EventFixtures.VENDOR_DEMO}"
        show { InvitationsScreen(shown(target = demo), callbacks) }
        compose.waitForIdle()
        compose.onNodeWithTag(InvitationsTags.row(demo)).assertIsDisplayed()
        picture("-set-aside")
    }

    /** Offline: the copy, said with its time; every button that needs the server waits, Open mail does not. */
    @Test
    fun offlineTheListSaysItIsACopyAndOnlyOpenMailActs() {
        show { InvitationsScreen(shown(offline = true), callbacks) }
        compose.waitForIdle()
        picture("-offline")
        compose.onNodeWithTag(InvitationsTags.STATE_LINE).assertIsDisplayed()
        compose.onNodeWithTag(InvitationsTags.aside("event:${EventFixtures.PLANNING}")).assertIsNotEnabled()
        val kickoff = items.single { it.summary == "Offsite kick-off" }.item
        compose
            .onNodeWithTag(
                InvitationsTags.button(kickoff, InvitationRow.Button.AcceptChange.title),
            ).assertIsNotEnabled()
    }

    @Test
    fun aReadThatFailedOverACopySaysSoWithRetry() {
        show {
            InvitationsScreen(shown().copy(failedLine = "Could not refresh · copy from 13:47"), callbacks)
        }
        compose.waitForIdle()
        picture("-failed")
        compose.onNodeWithTag(InvitationsTags.RETRY).performClick()
        assertEquals(listOf("retry"), done)
    }

    @Test
    fun theEmptyListSaysWhatIsSetAside() {
        val setAside = items.filter { it.setAside }
        show {
            InvitationsScreen(
                shown().copy(
                    sections = InvitationsList.sections(setAside, calendars, emptyMap(), CalendarTestData.now, clock),
                ),
                callbacks,
            )
        }
        compose.waitForIdle()
        picture("-empty")
        compose.onNodeWithText("2 are set aside, below.").assertIsDisplayed()
    }

    /** The first read with nothing on the phone shows a sign that it is under way, never a blank page. */
    @Test
    fun theFirstReadShowsThatItIsUnderWay() {
        show { InvitationsScreen(InvitationsScreenState(InvitationsScreenState.Phase.Loading), callbacks) }
        compose.waitForIdle()
        compose.onAllNodesWithTag(InvitationsTags.READING).assertCountEquals(0)
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        compose.onNodeWithTag(InvitationsTags.READING).assertIsDisplayed()
        picture("-reading")
    }

    /** An answer pressed shows that it is being prepared, and no other row's answer starts meanwhile. */
    @Test
    fun anAnswerBeingPreparedShowsItAndHoldsTheOtherRowsAnswers() {
        val planning = "event:${EventFixtures.PLANNING}"
        show {
            InvitationsScreen(
                shown().copy(busy = setOf(planning), pressed = planning to Reply.Accepted.label),
                callbacks,
            )
        }
        compose.waitForIdle()
        picture("-preparing")
        compose.onNodeWithTag(InvitationsTags.PREPARING).assertIsDisplayed()
        compose
            .onNodeWithTag(InvitationsTags.button("event:${EventFixtures.HOUSEWARMING}", Reply.Accepted.label))
            .assertIsNotEnabled()
    }

    @Test
    fun withNothingOnThePhoneAndNoServerTheListSaysSoWithTryAgain() {
        show {
            InvitationsScreen(
                InvitationsScreenState(InvitationsScreenState.Phase.Unavailable(unreachable = true, message = null)),
                callbacks,
            )
        }
        compose.waitForIdle()
        picture("-no-copy")
        compose.onNodeWithTag(InvitationsTags.RETRY).performClick()
        assertEquals(listOf("retry"), done)
    }
}
