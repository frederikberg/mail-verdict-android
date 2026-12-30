package com.frederikberg.mailverdict.shell

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.FixtureMode
import com.frederikberg.mailverdict.MailVerdictApp
import com.frederikberg.mailverdict.MainActivity
import com.frederikberg.mailverdict.calendar.CalendarTags
import com.frederikberg.mailverdict.compose.ComposeTags
import com.frederikberg.mailverdict.contacts.ContactsLook
import com.frederikberg.mailverdict.contacts.ContactsTags
import com.frederikberg.mailverdict.kit.fixtures.ContactFixtures
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.kit.session.SessionState
import com.frederikberg.mailverdict.kit.shell.RootArea
import com.frederikberg.mailverdict.kit.shell.ShellPlace
import com.frederikberg.mailverdict.launch.LaunchTarget
import com.frederikberg.mailverdict.mailboxes.MailboxesTags
import com.frederikberg.mailverdict.maillist.MailListTags
import com.frederikberg.mailverdict.nav.AppNavigation
import com.frederikberg.mailverdict.nav.AreasSetupDestination
import com.frederikberg.mailverdict.nav.CalendarArea
import com.frederikberg.mailverdict.nav.CalendarDestination
import com.frederikberg.mailverdict.nav.CalendarServersDestination
import com.frederikberg.mailverdict.nav.ContactsArea
import com.frederikberg.mailverdict.nav.ContactsDestination
import com.frederikberg.mailverdict.nav.MailArea
import com.frederikberg.mailverdict.orders.OrdersTags
import com.frederikberg.mailverdict.settings.SettingsTags
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The shell as it runs, on canned data: with the switch off the app is the mail app it always was, every mail
 * screen without a bar and every way in landing where it did; with it on, a bar switches areas, each opening
 * where it was left, a target from outside opens in Mail, and selecting takes the bar away.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class ShellFlowTest {
    @get:Rule
    val compose = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<MailVerdictApp>()
    private lateinit var nav: NavHostController

    private fun start(
        switchOn: Boolean,
        dark: Boolean = false,
        large: Boolean = false,
    ): AppGraph {
        val graph = AppGraph.create(app, fixtureMode = true, calendarContactsSwitch = switchOn)
        compose.waitUntil(10_000) { graph.session.state.value is SessionState.SignedIn }
        val connection: Connection = (graph.session.state.value as SessionState.SignedIn).connection
        compose.setContent {
            nav = rememberNavController()
            ContactsLook(dark = dark, large = large) { AppNavigation(graph, connection, "test", onSignOut = {}, nav) }
        }
        waitForText("Inboxes")
        if (switchOn) {
            // The first Mailboxes with the bar says where Calendar and Contacts went, over the list's lowest rows;
            // a row is scrolled to once that message is there, so it stands clear of it.
            compose.waitUntil(30_000) { graph.shell.state.value.memory.barAnnounced }
            compose.waitForIdle()
        }
        return graph
    }

    private fun waitForTag(tag: String) =
        compose.waitUntil(30_000) { compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForText(text: String) =
        compose.waitUntil(30_000) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    private fun barIsGone() =
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag(ShellTags.BAR)).fetchSemanticsNodes().isEmpty() }

    private fun picture(name: String) {
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/shell-$name.png")
    }

    private fun back() = compose.runOnUiThread { nav.popBackStack() }

    private fun stack(): List<String> =
        nav.currentBackStack.value.mapNotNull {
            it.destination.route
                ?.substringBefore('?')
                ?.substringBefore('/')
                ?.substringAfterLast('.')
        }

    private fun tab(area: RootArea) = compose.onNodeWithTag(ShellTags.tab(area)).performClick()

    // The switch off

    @Test
    fun withTheSwitchOffNoDestinationOfTheAreasIsMountedAndNoMailScreenHasABar() {
        val graph = start(switchOn = false)
        assertFalse(graph.shell.offered)
        compose.runOnUiThread {
            for (absent in listOf(
                nav.graph.findNode<MailArea>(),
                nav.graph.findNode<CalendarArea>(),
                nav.graph.findNode<ContactsArea>(),
                nav.graph.findNode<CalendarDestination>(),
                nav.graph.findNode<ContactsDestination>(),
                nav.graph.findNode<AreasSetupDestination>(),
                nav.graph.findNode<CalendarServersDestination>(),
            )) {
                assertNull(absent)
            }
        }
        compose.onNodeWithTag(ShellTags.BAR).assertDoesNotExist()
        compose.onNodeWithTag(ShellTags.COMPOSE).assertDoesNotExist()
        compose.onNodeWithTag(MailboxesTags.entry(ShellTags.SETUP_ROW)).assertDoesNotExist()
        assertEquals(listOf("Mailboxes"), stack())

        compose.onNodeWithText("Archive").performClick()
        waitForTag(MailListTags.LIST)
        compose.onNodeWithTag(ShellTags.BAR).assertDoesNotExist()
        back()
        compose.onNodeWithTag(MailboxesTags.LIST).performScrollToKey(MailboxesTags.entry("orders"))
        compose.onNodeWithTag(MailboxesTags.entry("orders")).performClick()
        waitForTag(OrdersTags.CHIP_OPEN)
        compose.onNodeWithTag(ShellTags.BAR).assertDoesNotExist()
        back()
        compose.onNodeWithTag(MailboxesTags.SETTINGS).performClick()
        waitForTag(SettingsTags.SIGN_OUT)
        compose.onNodeWithTag(SettingsTags.CALENDAR_CONTACTS).assertDoesNotExist()
        assertEquals(listOf("Mailboxes", "Settings"), stack())
    }

    @Test
    fun withTheSwitchOffEveryWayInLandsWhereItDid() {
        val graph = start(switchOn = false)
        graph.deepLinks.offer(LaunchTarget.NewMessage)
        waitForTag(ComposeTags.SEND)
        assertEquals(listOf("Mailboxes", "Compose"), stack())
        back()
        graph.deepLinks.offer(LaunchTarget.OpenTickets)
        waitForTag(OrdersTags.CHIP_OPEN)
        assertEquals(listOf("Mailboxes", "OrdersDestination"), stack())
        graph.deepLinks.offer(LaunchTarget.NewAssistantChat)
        compose.waitUntil(10_000) { stack().lastOrNull() == "Chat" }
        assertEquals(listOf("Mailboxes", "Chats", "Chat"), stack())
    }

    // The switch on, a server that does not list the feature

    /** An older server answers `GET /api/me` without the feature: a build with the switch on is the mail app. */
    @Test
    fun withTheSwitchOnAnOlderServerLeavesTheMailAppAsItWas() {
        val graph = start(switchOn = true)
        waitForTag(ShellTags.BAR)
        compose.runOnUiThread {
            assertFalse(graph.shell.serverAnswered(emptyList(), RootArea.Mail))
        }
        compose.waitForIdle()
        assertFalse(graph.shell.offered)
        barIsGone()
        compose.onNodeWithTag(ShellTags.COMPOSE).assertDoesNotExist()
        compose.onNodeWithTag(MailboxesTags.entry(ShellTags.SETUP_ROW)).assertDoesNotExist()
        compose.onNodeWithText("Archive").performClick()
        waitForTag(MailListTags.LIST)
        compose.onNodeWithTag(ShellTags.BAR).assertDoesNotExist()
        back()
        compose.onNodeWithTag(MailboxesTags.SETTINGS).performClick()
        waitForTag(SettingsTags.SIGN_OUT)
        compose.onNodeWithTag(SettingsTags.CALENDAR_CONTACTS).assertDoesNotExist()
    }

    // The switch on

    @Test
    fun aBarSwitchesAreasEachOpeningWhereItWasLeftAndBackFromAnAreaReturnsToMail() {
        start(switchOn = true)
        waitForTag(ShellTags.BAR)
        compose.onNodeWithTag(ShellTags.COMPOSE).assertExists()

        compose.onNodeWithText("Archive").performClick()
        waitForText("Quarterly planning")
        compose.onNodeWithTag(ShellTags.BAR).assertExists()
        picture("s1-8")

        compose.onNodeWithText("Ada Lovelace").performTouchInput { longClick() }
        waitForTag(MailListTags.STOP_SELECTING)
        barIsGone()
        picture("s1-9")
        compose.onNodeWithTag(MailListTags.STOP_SELECTING).performClick()
        waitForTag(ShellTags.BAR)

        tab(RootArea.Calendar)
        waitForTag(CalendarTags.LIST)
        waitForTag(ShellTags.BAR)
        picture("s1-calendar")

        tab(RootArea.Contacts)
        waitForTag(ContactsTags.LIST)
        picture("s1-contacts")

        tab(RootArea.Mail)
        waitForText("Quarterly planning")
        assertEquals("the mail list came back as it was left", listOf("Mailboxes", "MailList"), stack().takeLast(2))

        tab(RootArea.Mail)
        waitForText("Inboxes")
        assertEquals("the tab again goes back to the area's root", "Mailboxes", stack().last())

        tab(RootArea.Calendar)
        waitForTag(CalendarTags.LIST)
        back()
        waitForText("Inboxes")
        assertEquals("Back from an area's root returns to Mail", "Mailboxes", stack().last())
    }

    @Test
    fun theCalendarTabPressedOnTheCalendarJumpsToToday() {
        start(switchOn = true)
        waitForTag(ShellTags.BAR)
        tab(RootArea.Calendar)
        waitForTag(CalendarTags.LIST)
        compose.waitUntil(30_000) {
            compose.onNodeWithTag(CalendarTags.LIST).performTouchInput { swipeUp() }
            compose.onAllNodes(hasTestTag(CalendarTags.TODAY)).fetchSemanticsNodes().isNotEmpty()
        }

        tab(RootArea.Calendar)
        compose.waitUntil(10_000) { compose.onAllNodes(hasTestTag(CalendarTags.TODAY)).fetchSemanticsNodes().isEmpty() }
        assertEquals("the List stays the area's root", "CalendarDestination", stack().last())
    }

    /**
     * The first time Mailboxes shows with the bar after an update, a message says where Calendar and Contacts went. The clock is
     * held, because a test clock running freely passes the message's whole showing in one wait.
     */
    @Test
    fun theFirstTimeTheBarShowsMailboxesSaysWhereCalendarAndContactsAre() {
        // Somebody who had an earlier version: a fresh install has nothing to be told.
        shadowOf(app.packageManager).getInternalMutablePackageInfo(app.packageName).lastUpdateTime = 1
        val graph = AppGraph.create(app, fixtureMode = true, calendarContactsSwitch = true)
        compose.waitUntil(10_000) { graph.session.state.value is SessionState.SignedIn }
        val connection = (graph.session.state.value as SessionState.SignedIn).connection
        compose.mainClock.autoAdvance = false
        compose.setContent {
            nav = rememberNavController()
            ContactsLook { AppNavigation(graph, connection, "test", onSignOut = {}, nav) }
        }
        val announcement = "Calendar and Contacts are now at the bottom of this screen."
        val deadline = System.currentTimeMillis() + 30_000
        while (compose.onAllNodes(hasText(announcement)).fetchSemanticsNodes().isEmpty()) {
            check(System.currentTimeMillis() < deadline) { "the announcement never showed" }
            compose.mainClock.advanceTimeByFrame()
            Thread.sleep(16)
        }
        // Past the message's fade-in, still well inside its showing.
        repeat(9) {
            compose.mainClock.advanceTimeByFrame()
            check(compose.onAllNodes(hasText(announcement)).fetchSemanticsNodes().isNotEmpty()) {
                "the announcement left after ${it + 1} frames"
            }
        }
        picture("s1-2-announced")
        assertFalse("once only", graph.shell.takeAnnouncement(RootArea.Mail, ShellPlace.Root, selecting = false))
    }

    @Test
    fun ordersKeepsTheBarAndSelectingContactsTakesItAway() {
        start(switchOn = true)
        waitForTag(ShellTags.BAR)
        compose.onNodeWithTag(MailboxesTags.LIST).performScrollToKey(MailboxesTags.entry("orders"))
        compose.onNodeWithTag(MailboxesTags.entry("orders")).performClick()
        waitForTag(OrdersTags.CHIP_OPEN)
        compose.onNodeWithTag(ShellTags.BAR).assertExists()
        picture("s1-orders")

        tab(RootArea.Contacts)
        waitForTag(ContactsTags.LIST)
        compose.onNodeWithTag(ContactsTags.LIST).performScrollToKey(ContactFixtures.LENA)
        compose.onNodeWithTag(ContactsTags.row(ContactFixtures.LENA)).performTouchInput { longClick() }
        barIsGone()
        picture("s1-contacts-select")
    }

    @Test
    fun aTargetFromOutsideOpensInMailFromAnyArea() {
        val graph = start(switchOn = true)
        waitForTag(ShellTags.BAR)
        tab(RootArea.Contacts)
        waitForTag(ContactsTags.LIST)
        graph.deepLinks.offer(LaunchTarget.NewMessage)
        waitForTag(ComposeTags.SEND)
        assertEquals(listOf("Mailboxes", "Compose"), stack().takeLast(2))
        back()
        waitForText("Inboxes")

        tab(RootArea.Calendar)
        waitForTag(CalendarTags.LIST)
        graph.deepLinks.offer(LaunchTarget.OpenTickets)
        waitForTag(OrdersTags.CHIP_OPEN)
        assertEquals(listOf("Mailboxes", "OrdersDestination"), stack().takeLast(2))
    }

    @Test
    fun theSettingsRowLeadsToTheCalendarServers() {
        start(switchOn = true)
        waitForTag(ShellTags.BAR)
        compose.onNodeWithTag(MailboxesTags.SETTINGS).performClick()
        waitForTag(SettingsTags.SIGN_OUT)
        compose.onNodeWithTag(SettingsTags.CALENDAR_CONTACTS).performScrollTo().performClick()
        waitForText("Studio Kaltwasser")
        compose.onNodeWithTag(ShellTags.BAR).assertDoesNotExist()
        picture("c8-4-app")
    }

    @Test
    fun theRootsWithTheBarInDarkAndAtTheLargestText() {
        start(switchOn = true, dark = true)
        waitForTag(ShellTags.BAR)
        picture("s1-2-dark")
        tab(RootArea.Calendar)
        waitForTag(CalendarTags.LIST)
        picture("s1-calendar-dark")
        tab(RootArea.Contacts)
        waitForTag(ContactsTags.LIST)
        picture("s1-contacts-dark")
    }

    @Test
    fun theRootsWithTheBarAtTheLargestText() {
        start(switchOn = true, large = true)
        waitForTag(ShellTags.BAR)
        picture("s1-2-large")
        tab(RootArea.Calendar)
        waitForTag(CalendarTags.LIST)
        picture("s1-calendar-large")
        tab(RootArea.Contacts)
        waitForTag(ContactsTags.LIST)
        picture("s1-contacts-large")
    }

    // The Mail tab's dot

    /** Dark and the text size, switched under one composition: a rule takes one `setContent` per test. */
    private var look by mutableStateOf(false to 1f)

    private val looks =
        listOf(
            "" to (false to 1f),
            "-dark" to (true to 1f),
            "-1.3" to (false to 1.3f),
            "-dark-1.3" to (true to 1.3f),
        )

    /** The app with something waiting behind the bell, as the server last said: the fixtures serve no count. */
    private fun startWithBellWaiting(graph: AppGraph = AppGraph.create(app, fixtureMode = true)): AppGraph {
        compose.waitUntil(10_000) { graph.session.state.value is SessionState.SignedIn }
        graph.shell.bellCountRead(2)
        val connection = (graph.session.state.value as SessionState.SignedIn).connection
        compose.setContent {
            nav = rememberNavController()
            ContactsLook(dark = look.first, scale = look.second) {
                AppNavigation(graph, connection, "test", onSignOut = {}, nav)
            }
        }
        waitForText("Inboxes")
        compose.waitUntil(30_000) { graph.shell.state.value.memory.barAnnounced }
        waitForTag(ShellTags.BAR)
        return graph
    }

    private fun mailDotShows() =
        compose.onAllNodes(hasTestTag(ShellTags.MAIL_DOT), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun theMailTabsDotShowsInCalendarAndContactsBesideTheInvitationsAndLeavesAtZero() {
        val graph = startWithBellWaiting()
        compose.onNodeWithTag(ShellTags.tab(RootArea.Mail)).assert(hasContentDescription("Mail, new notifications"))
        for ((suffix, next) in looks) {
            look = next
            tab(RootArea.Calendar)
            waitForTag(CalendarTags.LIST)
            compose.waitUntil(30_000) {
                compose
                    .onAllNodes(
                        hasTestTag(ShellTags.BADGE),
                        useUnmergedTree = true,
                    ).fetchSemanticsNodes()
                    .isNotEmpty()
            }
            assertTrue(mailDotShows())
            picture("mail-dot-calendar$suffix")
            tab(RootArea.Contacts)
            waitForTag(ContactsTags.LIST)
            assertTrue(mailDotShows())
            picture("mail-dot-contacts$suffix")
        }
        compose.runOnUiThread { graph.shell.bellCountRead(0) }
        compose.waitUntil(10_000) { !mailDotShows() }
        compose
            .onNodeWithTag(
                ShellTags.tab(RootArea.Mail),
            ).assert(hasContentDescription("Mail, new notifications").not())
    }

    @Test
    @Config(qualifiers = "w844dp-h390dp-land-xxhdpi")
    fun inAShortWindowTheRailCarriesTheDot() {
        startWithBellWaiting()
        tab(RootArea.Calendar)
        waitForTag(CalendarTags.LIST)
        for ((suffix, next) in looks) {
            look = next
            compose.waitForIdle()
            assertTrue(mailDotShows())
            picture("mail-dot-rail$suffix")
        }
    }

    /**
     * Brought back after its process ended, the app draws the bar and the dot in its first frame from what this
     * phone remembered, at the bar's own height: the clock is held so nothing can grow in afterwards.
     */
    @Test
    fun aRestoreDrawsTheBarAndTheDotInItsFirstFrame() {
        val first = AppGraph.create(app, fixtureMode = true)
        compose.waitUntil(10_000) { first.session.state.value is SessionState.SignedIn }
        first.shell.bellCountRead(2)
        // Read afresh each time the content is set up, as the restore does.
        var graph = first
        var connection = (first.session.state.value as SessionState.SignedIn).connection
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            nav = rememberNavController()
            ContactsLook { AppNavigation(graph, connection, "test", onSignOut = {}, nav) }
        }
        waitForText("Inboxes")
        compose.waitUntil(30_000) { first.shell.state.value.memory.barAnnounced }
        tab(RootArea.Calendar)
        waitForTag(CalendarTags.LIST)
        compose.waitForIdle()
        val height =
            compose
                .onNodeWithTag(ShellTags.BAR)
                .fetchSemanticsNode()
                .size.height

        // A new process: a graph of its own, which reads this phone's memory afresh.
        val next = AppGraph.create(app, fixtureMode = true, freshRun = false)
        compose.waitUntil(10_000) { next.session.state.value is SessionState.SignedIn }
        assertTrue("the memory carried the count", next.shell.state.value.mailTabDot)
        compose.mainClock.autoAdvance = false
        graph = next
        connection = (next.session.state.value as SessionState.SignedIn).connection
        restoration.emulateSavedInstanceStateRestore()
        assertEquals(
            height,
            compose
                .onNodeWithTag(ShellTags.BAR)
                .fetchSemanticsNode()
                .size.height,
        )
        assertTrue(mailDotShows())
        compose.mainClock.autoAdvance = true
    }
}

/** The activity recreated (a rotation; process death restores the same saved state) keeps the area on show. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xxhdpi")
class ShellRestoreTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun aRecreatedActivityShowsTheAreaItWasIn() {
        val intent =
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .putExtra(FixtureMode.EXTRA, true)
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            compose.waitUntil(30_000) {
                compose.onAllNodes(hasTestTag(ShellTags.BAR)).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag(ShellTags.tab(RootArea.Contacts)).performClick()
            compose.waitUntil(30_000) {
                compose.onAllNodes(hasTestTag(ContactsTags.LIST)).fetchSemanticsNodes().isNotEmpty()
            }
            scenario.recreate()
            compose.waitUntil(30_000) {
                compose.onAllNodes(hasTestTag(ContactsTags.LIST)).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag(ShellTags.BAR).assertExists()
            compose.onNodeWithTag(MailboxesTags.LIST).assertDoesNotExist()
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitUntil(30_000) {
                compose.onAllNodes(hasTestTag(MailboxesTags.LIST)).fetchSemanticsNodes().isNotEmpty()
            }
        }
    }
}

/**
 * A fixture run started afresh forgets the shell's memory; the same run brought back after its process ended
 * keeps it, so a tester sees what a phone shows after a process death.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FixtureShellMemoryTest {
    @Test
    fun aFixtureRunBroughtBackKeepsWhereItWasAndAFreshOneStartsClean() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val first = AndroidShellMemoryStore(context, fixtureMode = true)
        first.write(first.read().copy(area = RootArea.Contacts, barAnnounced = true))

        val broughtBack = AndroidShellMemoryStore(context, fixtureMode = true, freshRun = false).read()
        assertEquals(RootArea.Contacts, broughtBack.area)
        assertTrue(broughtBack.barAnnounced)

        val fresh = AndroidShellMemoryStore(context, fixtureMode = true).read()
        assertEquals(RootArea.Mail, fresh.area)
        assertFalse(fresh.barAnnounced)
    }

    @Test
    fun theBellsCountIsKeptAndAnUnknownOneStaysUnknown() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = AndroidShellMemoryStore(context, fixtureMode = true)
        assertNull(store.read().bellCount)
        store.write(store.read().copy(bellCount = 3))
        assertEquals(3, AndroidShellMemoryStore(context, fixtureMode = true, freshRun = false).read().bellCount)
        store.write(store.read().copy(bellCount = 0))
        assertEquals(0, AndroidShellMemoryStore(context, fixtureMode = true, freshRun = false).read().bellCount)
        store.write(store.read().copy(bellCount = null))
        assertNull(AndroidShellMemoryStore(context, fixtureMode = true, freshRun = false).read().bellCount)
    }
}
