package com.frederikberg.mailverdict.kit.shell

import com.frederikberg.mailverdict.kit.dav.CalendarContactsSwitch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same cases as the iPhone's shell model, so the two phones cannot drift; Android's own differences are named. */
class ShellTest {
    /**
     * A shell with the switch as given, a server that offers the areas, and the calendar servers as last read
     * (null: not read).
     */
    private fun shell(
        on: Boolean,
        servers: Boolean?,
        store: ShellMemoryStore = InMemoryShellMemoryStore(),
    ): Shell =
        Shell(store, switchOn = on).also { shell ->
            shell.serverAnswered(listOf(CalendarContactsSwitch.SERVER_FEATURE), RootArea.Mail)
            servers?.let { shell.serversRead(it, RootArea.Mail) }
        }

    private val places = ShellPlace.entries

    // The switch off: today's app

    @Test
    fun withTheSwitchOffNothingOfTheAreasShowsWhateverTheServersAre() {
        for (servers in listOf(true, false, null)) {
            val shell = shell(on = false, servers = servers)
            val state = shell.state.value
            assertFalse(state.offered)
            assertFalse(state.reachable)
            for (place in places) {
                for (selecting in listOf(false, true)) {
                    assertFalse("servers $servers $place", state.barShows(place, selecting))
                }
            }
            assertFalse(state.showsSetupRow)
            assertFalse(state.showsSettingsRow)
            assertFalse(shell.takeAnnouncement(RootArea.Mail, ShellPlace.Root, selecting = false))
            assertNull(shell.coldStartArea())
        }
    }

    @Test
    fun withTheSwitchOffEveryTapAndEveryTargetLeavesTheStackAsItIs() {
        val shell = shell(on = false, servers = true)
        for (target in RootArea.entries) {
            for (current in RootArea.entries) {
                assertNull("$target from $current", shell.land(target, current))
                assertNull(shell.tap(target, current))
            }
        }
        assertFalse(shell.serversRead(false, RootArea.Mail))
        shell.entered(RootArea.Calendar)
        assertNull(shell.coldStartArea())
    }

    @Test
    fun theSwitchIsOnInThisBuildAndTheServerStillDecides() {
        assertTrue(CalendarContactsSwitch.ON)
        assertFalse("no server answer yet", Shell(InMemoryShellMemoryStore()).offered)
        assertFalse("an older server", CalendarContactsSwitch.areasAreOffered(emptyList()))
        assertTrue(CalendarContactsSwitch.areasAreOffered(listOf(CalendarContactsSwitch.SERVER_FEATURE)))
    }

    // The server's word: `features` of who is signed in

    /** An older server lists no features: with the switch on and a calendar server, the app stays the mail app. */
    @Test
    fun anOlderServerOffersNoAreas() {
        val shell = Shell(InMemoryShellMemoryStore(), switchOn = true)
        assertFalse("before the server answered", shell.offered)
        shell.serverAnswered(emptyList(), RootArea.Mail)
        shell.serversRead(true, RootArea.Mail)
        val state = shell.state.value
        assertFalse(state.offered)
        assertFalse(state.reachable)
        assertFalse(state.barShows(ShellPlace.Root, selecting = false))
        assertFalse(state.showsSetupRow)
        assertFalse(state.showsSettingsRow)
        assertNull(shell.tap(RootArea.Calendar, RootArea.Mail))
    }

    /** A server that lists the feature offers the areas; the bar shows once a calendar server is known. */
    @Test
    fun aServerListingTheFeatureOffersTheAreasAndTheAnswerIsKeptForTheNextStart() {
        val store = InMemoryShellMemoryStore()
        val shell = Shell(store, switchOn = true)
        assertFalse(shell.serverAnswered(listOf("orders", CalendarContactsSwitch.SERVER_FEATURE), RootArea.Mail))
        assertTrue(shell.offered)
        assertFalse("no calendar server known yet", shell.state.value.reachable)
        shell.serversRead(true, RootArea.Mail)
        assertTrue(shell.state.value.barShows(ShellPlace.Root, selecting = false))
        assertTrue("a cold start knows the last answer", Shell(store, switchOn = true).state.value.reachable)
        assertFalse("the build switch still decides", Shell(store, switchOn = false).offered)
    }

    /**
     * Without a calendar server the areas are offered (the set-up row) but not reachable; a server that stops
     * offering them takes them away.
     */
    @Test
    fun noCalendarServerAndAServerThatStopsOffering() {
        val shell = Shell(InMemoryShellMemoryStore(), switchOn = true)
        shell.serverAnswered(listOf(CalendarContactsSwitch.SERVER_FEATURE), RootArea.Mail)
        shell.serversRead(false, RootArea.Mail)
        assertTrue(shell.offered)
        assertFalse(shell.state.value.reachable)
        assertTrue(shell.state.value.showsSetupRow)

        shell.serversRead(true, RootArea.Mail)
        shell.entered(RootArea.Calendar)
        assertTrue("put back on Mail", shell.serverAnswered(emptyList(), RootArea.Calendar))
        assertFalse(shell.state.value.reachable)
        assertNull(shell.coldStartArea())
        shell.signedOut()
        assertFalse("a sign-out forgets the server's word", shell.offered)
    }

    // When the bar shows

    /**
     * Android keeps the bar on a mail list and the Orders list ([ShellPlace.List]), where the iPhone shows it on
     * the roots alone; everywhere else the rule is the iPhone's.
     */
    @Test
    fun theBarShowsOnARootOrAListOnlyWithTheSwitchAServerAndNoSelection() {
        for (on in listOf(false, true)) {
            for (servers in listOf(true, false, null)) {
                for (selecting in listOf(false, true)) {
                    for (place in places) {
                        val state = shell(on, servers).state.value
                        val expected = on && servers == true && !selecting && place != ShellPlace.Pushed
                        assertEquals(
                            "on $on servers $servers selecting $selecting $place",
                            expected,
                            state.barShows(place, selecting),
                        )
                    }
                }
            }
        }
    }

    // Areas

    @Test
    fun aTabOpensItsAreaAndTheAreaOnShowGoesBackToItsTop() {
        val shell = shell(on = true, servers = true)
        assertEquals(BarTap.Open(RootArea.Calendar), shell.tap(RootArea.Calendar, current = RootArea.Mail))
        assertEquals(BarTap.BackToTop, shell.tap(RootArea.Calendar, current = RootArea.Calendar))
        assertEquals(BarTap.Open(RootArea.Mail), shell.tap(RootArea.Mail, current = RootArea.Contacts))
    }

    @Test
    fun aColdStartReopensTheAreaLeftAndATabDoesNothingWithoutTheAreas() {
        val store = InMemoryShellMemoryStore()
        val before = shell(on = true, servers = true, store = store)
        before.entered(RootArea.Contacts)
        val after = Shell(store, switchOn = true)
        assertEquals("the area and the last known server came back", RootArea.Contacts, after.coldStartArea())
        assertTrue(after.state.value.barShows(ShellPlace.Root, selecting = false))

        after.entered(RootArea.Mail)
        assertNull("Mail is where the app opens anyway", Shell(store, switchOn = true).coldStartArea())

        val without = shell(on = true, servers = false)
        assertNull(without.tap(RootArea.Calendar, RootArea.Mail))
        without.entered(RootArea.Calendar)
        assertNull(without.coldStartArea())
    }

    @Test
    fun aTargetFromOutsideOpensInTheAreaItBelongsTo() {
        val shell = shell(on = true, servers = true)
        assertEquals(RootArea.Mail, shell.land(RootArea.Mail, current = RootArea.Contacts))
        assertEquals(RootArea.Mail, shell.land(RootArea.Mail, current = RootArea.Calendar))
        assertNull("already there: the path is taken as it is", shell.land(RootArea.Mail, current = RootArea.Mail))
        assertEquals(RootArea.Calendar, shell.land(RootArea.Calendar, current = RootArea.Mail))
        assertNull(shell(on = true, servers = false).land(RootArea.Mail, current = RootArea.Calendar))
    }

    @Test
    fun theLastServerGoneMovesAPersonOutOfTheAreas() {
        val inCalendar = shell(on = true, servers = true)
        assertTrue(inCalendar.serversRead(false, RootArea.Calendar))
        assertFalse(inCalendar.state.value.barShows(ShellPlace.Root, selecting = false))

        val onMail = shell(on = true, servers = true)
        onMail.entered(RootArea.Contacts)
        assertFalse("already on Mail", onMail.serversRead(false, RootArea.Mail))
        assertNull("a cold start opens on Mailboxes", onMail.coldStartArea())

        val stays = shell(on = true, servers = true)
        assertFalse(stays.serversRead(true, RootArea.Calendar))
        assertTrue(stays.state.value.reachable)
    }

    @Test
    fun signingOutForgetsTheServersAndOpensOnMailboxes() {
        val store = InMemoryShellMemoryStore()
        val shell = shell(on = true, servers = true, store = store)
        shell.entered(RootArea.Calendar)
        shell.dismissSetupRow()
        shell.signedOut()
        assertNull(shell.state.value.hasCalendarServer)
        assertNull(shell.coldStartArea())
        val next = Shell(store, switchOn = true)
        assertNull(next.state.value.hasCalendarServer)
        assertTrue("what this phone was told stays", next.state.value.memory.setupRowDismissed)
    }

    // Without a calendar server

    @Test
    fun theSetUpRowShowsOnlyKnownWithoutAServerAndGoesForGoodOnNotInterested() {
        assertFalse("not before the servers are known", shell(on = true, servers = null).state.value.showsSetupRow)
        assertFalse(shell(on = true, servers = true).state.value.showsSetupRow)
        val store = InMemoryShellMemoryStore()
        val shell = shell(on = true, servers = false, store = store)
        assertTrue(shell.state.value.showsSetupRow)
        shell.dismissSetupRow()
        assertFalse(shell.state.value.showsSetupRow)
        val relaunched = Shell(store, switchOn = true).state.value
        assertFalse("put away on this phone for good", relaunched.showsSetupRow)
        assertTrue("the page stays in Settings", relaunched.showsSettingsRow)
        assertFalse(relaunched.settingsRowLeadsToServers)
    }

    @Test
    fun settingsLeadsToTheServersOnceThereIsOne() {
        assertTrue(shell(on = true, servers = true).state.value.settingsRowLeadsToServers)
    }

    @Test
    fun theSetUpPageAlwaysHasSomethingToPress() {
        assertEquals(AreasSetupOffer.Assistant, AreasSetupOffer.make(true, "https://mail.example.org"))
        assertEquals(
            AreasSetupOffer.Web("https://mail.example.org/"),
            AreasSetupOffer.make(false, " https://mail.example.org/ "),
        )
        assertEquals(AreasSetupOffer.Unavailable, AreasSetupOffer.make(false, "javascript:alert(1)"))
    }

    // Announcement and slot

    @Test
    fun theBarIsAnnouncedOnceOnMailboxes() {
        val store = InMemoryShellMemoryStore()
        val shell = shell(on = true, servers = true, store = store)
        assertFalse("not over the calendar", shell.takeAnnouncement(RootArea.Calendar, ShellPlace.Root, false))
        assertFalse("not on a mail list", shell.takeAnnouncement(RootArea.Mail, ShellPlace.List, false))
        assertFalse("not while selecting", shell.takeAnnouncement(RootArea.Mail, ShellPlace.Root, true))
        assertTrue(shell.takeAnnouncement(RootArea.Mail, ShellPlace.Root, false))
        assertFalse(shell.takeAnnouncement(RootArea.Mail, ShellPlace.Root, false))
        assertFalse(Shell(store, switchOn = true).takeAnnouncement(RootArea.Mail, ShellPlace.Root, false))
    }

    @Test
    fun theSlotShowsAToastAloneElseTheCapsuleAndTodaySideBySide() {
        val toast = ShellSlot.layout(toastShowing = true, todayWanted = true)
        assertFalse(toast.showsCapsule)
        assertFalse(toast.showsToday)
        val both = ShellSlot.layout(toastShowing = false, todayWanted = true)
        assertTrue(both.showsCapsule && both.showsToday && both.shortCapsule)
        val alone = ShellSlot.layout(toastShowing = false, todayWanted = false)
        assertTrue(alone.showsCapsule)
        assertFalse("alone, the capsule is written out", alone.showsToday || alone.shortCapsule)
    }

    @Test
    fun atALargeTextSizeTheCapsuleIsShortAloneToo() {
        assertFalse(ShellSlot.layout(toastShowing = false, todayWanted = false, fontScale = 1.3f).shortCapsule)
        val large = ShellSlot.layout(toastShowing = false, todayWanted = false, fontScale = 1.5f)
        assertTrue(large.showsCapsule && large.shortCapsule)
        assertFalse(large.showsToday)
    }

    @Test
    fun theBadgeCountsWaitingInvitationsOnly() {
        assertNull(ShellBadge.text(null))
        assertNull(ShellBadge.text(0))
        assertEquals("4", ShellBadge.text(4))
        assertEquals("99+", ShellBadge.text(120))
    }

    /** The dot shows the bell's last count across a restart, never a count nobody has read, and leaves with a sign-out. */
    @Test
    fun theMailTabDotIsTheBellsLastCountRememberedUntilSignOut() {
        val store = InMemoryShellMemoryStore()
        val shell = shell(on = true, servers = true, store = store)
        assertFalse("unknown before the server answers", shell.state.value.mailTabDot)
        shell.bellCountRead(0)
        assertFalse(shell.state.value.mailTabDot)
        shell.bellCountRead(3)
        assertTrue(shell.state.value.mailTabDot)

        val restarted = Shell(store, switchOn = true)
        assertTrue("the first state after a restart has it", restarted.state.value.mailTabDot)
        restarted.bellCountRead(0)
        assertFalse(Shell(store, switchOn = true).state.value.mailTabDot)

        restarted.bellCountRead(1)
        restarted.signedOut()
        assertFalse(restarted.state.value.mailTabDot)
        assertNull(
            Shell(store, switchOn = true)
                .state.value.memory.bellCount,
        )
    }
}
