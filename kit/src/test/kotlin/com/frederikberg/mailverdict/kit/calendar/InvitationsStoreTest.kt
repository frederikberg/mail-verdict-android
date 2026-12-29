package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.EventOrganizerOut
import com.frederikberg.mailverdict.contract.ImportInvitationRequest
import com.frederikberg.mailverdict.contract.InvitationItemOut
import com.frederikberg.mailverdict.contract.InvitationListResponse
import com.frederikberg.mailverdict.contract.InvitationMethod
import com.frederikberg.mailverdict.contract.InvitationResponse
import com.frederikberg.mailverdict.contract.InvitationStatus
import com.frederikberg.mailverdict.kit.fixtures.EventFixtures
import com.frederikberg.mailverdict.kit.live.LiveEvent
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import com.frederikberg.mailverdict.kit.live.Reachability
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.util.concurrent.CopyOnWriteArrayList

/** An invitations server whose reads and writes can be held after they were made, refused, or taken down. */
private class HeldInvitationsServer(
    @Volatile var items: List<InvitationItemOut>,
) : InvitationsBackend {
    @Volatile var down = false

    @Volatile var refusal: ApiError? = null

    @Volatile var reads = 0
    val writes = CopyOnWriteArrayList<Pair<List<String>, Boolean>>()
    val heldReads = CopyOnWriteArrayList<CompletableDeferred<Unit>>()
    val heldWrites = CopyOnWriteArrayList<CompletableDeferred<Unit>>()

    @Volatile var holdReads = false

    @Volatile var holdWrites = false

    private fun counted() = items.count { !it.setAside && !it.fromSpam }

    override suspend fun invitations(): InvitationListResponse {
        reads++
        if (down) throw ApiError.Transport("offline")
        val answer = InvitationListResponse(items, counted())
        if (holdReads) CompletableDeferred<Unit>().also { heldReads += it }.await()
        return answer
    }

    override suspend fun setAside(
        items: List<String>,
        setAside: Boolean,
    ): Int {
        writes += items to setAside
        if (holdWrites) CompletableDeferred<Unit>().also { heldWrites += it }.await()
        if (down) throw ApiError.Transport("offline")
        refusal?.let { throw it }
        this.items = this.items.map { if (it.item in items) it.copy(setAside = setAside) else it }
        return counted()
    }

    override suspend fun import(
        messageId: String,
        request: ImportInvitationRequest,
    ): InvitationResponse {
        refusal?.let { throw it }
        items = items.filterNot { it.messageId == messageId }
        return InvitationResponse(
            messageId,
            InvitationMethod.Request,
            InvitationStatus.Imported,
            "x",
            "x",
            "",
            "",
            false,
            sequence = 0,
        )
    }
}

private class MemoryInvitationsCopy(
    var saved: SavedInvitations? = null,
) : InvitationsCopy {
    override suspend fun read() = saved

    override suspend fun save(saved: SavedInvitations) {
        this.saved = saved
    }
}

/**
 * The invitations list against a fake server: what it counts and tells the calendar, "Not now" and its Undo, a
 * read older than a write, offline and an older server. The cases are the iPhone kit's
 * (`CalendarInvitationsListTests`), read on Wednesday 23 December 2026, 14:02 in Berlin.
 */
class InvitationsStoreTest {
    private val now: Instant = LocalDateTime.parse("2026-12-23T14:02").atZone(BERLIN).toInstant()
    private val clock = CalendarClock(BERLIN, clock24 = true)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val told = CopyOnWriteArrayList<Int>()

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun at(hours: Long) = now.plusSeconds(hours * 3600).toString()

    private fun answer(
        n: Int,
        summary: String,
        setAside: Boolean = false,
        spam: Boolean = false,
    ) = InvitationItemOut(
        item = "event:o$n",
        kind = InvitationItemOut.NEEDS_ANSWER,
        uid = "$n",
        summary = summary,
        start = at(n.toLong()),
        end = at(n.toLong() + 1),
        allDay = false,
        organizer = EventOrganizerOut("mira@example.com", "Mira Klein"),
        objectId = "o$n",
        calendarId = "cal-1",
        setAside = setAside,
        fromSpam = spam,
    )

    private val change =
        InvitationItemOut(
            item = "mail:a:INBOX:1",
            kind = InvitationItemOut.PENDING_REVIEW,
            status = "pending_review",
            messageId = "m50",
            method = "REQUEST",
            uid = "m1",
            summary = "Offsite",
            start = at(72),
            end = at(73),
            allDay = false,
            oldStart = at(48),
            oldEnd = at(49),
            organizer = EventOrganizerOut("ada@example.org", "Ada"),
            fromAddr = "ada@example.org",
            objectId = "o60",
            calendarId = "cal-1",
            setAside = false,
            fromSpam = false,
        )

    private val mixed =
        listOf(
            answer(1, "Planning"),
            answer(2, "Housewarming"),
            answer(3, "Demo", setAside = true),
            answer(4, "Webinar", spam = true),
            change,
        )

    private fun made(
        server: InvitationsBackend,
        copy: InvitationsCopy = MemoryInvitationsCopy(),
    ) = InvitationsStore(server, copy, scope, { told += it }, clockMs = { now.toEpochMilli() })

    private fun sections(store: InvitationsStore) =
        InvitationsList.sections(store.state.value.items, listOf(calendar("cal-1")), emptyMap(), now, clock)

    private suspend fun until(condition: suspend () -> Boolean) {
        withTimeout(5_000) { while (!condition()) delay(5) }
    }

    /** The number on the line and the tab is the number of rows opening the list shows: set aside and spam are listed, not counted. */
    @Test
    fun theCountIsTheRowsTheListShowsAndReachesTheBadge() =
        runBlocking {
            val store = made(HeldInvitationsServer(mixed))
            store.load()
            val drawn = sections(store)
            assertEquals(3, drawn.waiting.size + drawn.changed.size + drawn.unfiled.size)
            assertEquals(drawn.count, store.state.value.count)
            assertEquals(drawn.count, told.last())
            assertEquals(listOf("Demo"), drawn.setAside.map { it.title })
            assertEquals(listOf("Webinar"), drawn.spam.map { it.title })
            assertNull("a spam row is not counted, so there is nothing to set aside", drawn.spam.single().aside)
        }

    /** "Not now" moves the row at once, before the server answered; the words carry the server's count; Undo brings it back. */
    @Test
    fun notNowLeavesTheCountAtOnceAndUndoBringsItBack() =
        runBlocking {
            val server = HeldInvitationsServer(mixed)
            val store = made(server)
            store.load()
            val planning = store.state.value.items[0]
            server.holdWrites = true
            val pending = scope.async { store.setAside(planning) }
            until { server.heldWrites.size == 1 }
            assertEquals("the row left before the server answered", 2, store.state.value.count)
            assertEquals(2, told.last())
            assertTrue(sections(store).setAside.any { it.title == "Planning" })
            server.holdWrites = false
            server.heldWrites.forEach { it.complete(Unit) }
            val done = pending.await()
            assertFalse(done.failed)
            assertTrue(done.text, done.text.contains("2 still wait"))
            assertNotNull(done.undo)

            val undone = store.undo(done)
            assertEquals(false, undone?.failed)
            assertEquals(3, store.state.value.count)
            assertEquals(3, told.last())
            assertEquals(listOf(true, false), server.writes.map { it.second })
            assertEquals(listOf(listOf(planning.item), listOf(planning.item)), server.writes.map { it.first })
        }

    /** A refused "Not now" puts the row back and says why in a sentence, and where the row is. */
    @Test
    fun aRefusedNotNowPutsTheRowBackAndSaysSo() =
        runBlocking {
            val server = HeldInvitationsServer(mixed)
            val store = made(server)
            store.load()
            server.refusal = ApiError.Detail("Not Found", 404)
            val refused = store.setAside(store.state.value.items[1])
            assertTrue(refused.failed)
            assertNull(refused.undo)
            assertFalse("a status phrase is not a sentence: ${refused.text}", refused.text.contains("Not Found"))
            assertTrue(refused.text, refused.text.contains("still in the list"))
            assertEquals(3, store.state.value.count)
            assertEquals(3, told.last())
        }

    /** A read that left the server before "Not now" landed never draws the row back. */
    @Test
    fun aReadFromBeforeAWriteIsNotAppliedOverIt() =
        runBlocking {
            val server = HeldInvitationsServer(mixed)
            val store = made(server)
            store.load()
            server.holdReads = true
            val reading = scope.async { store.refresh() }
            until { server.heldReads.size == 1 }
            val done = store.setAside(store.state.value.items[0])
            assertFalse(done.failed)
            // The answer that left before the write arrives; the read after the write is held.
            server.heldReads[0].complete(Unit)
            until { server.heldReads.size == 2 }
            assertTrue(
                "the older answer drew the row back",
                store.state.value.items[0]
                    .setAside,
            )
            assertEquals(2, store.state.value.count)
            server.holdReads = false
            server.heldReads.forEach { it.complete(Unit) }
            reading.await()
            assertTrue(
                store.state.value.items[0]
                    .setAside,
            )
        }

    /** A change of what waits, announced live (another device, an answer elsewhere), is read again and the count follows. */
    @Test
    fun aLiveChangeReadsTheListAgain() =
        runBlocking {
            val server = HeldInvitationsServer(mixed)
            val store = made(server)
            val live = MutableSharedFlow<List<LiveEvent>>()
            store.follow(live, MutableStateFlow<Reachability>(Reachability.Online))
            store.load()
            server.items = mixed.drop(1)
            until { live.subscriptionCount.value > 0 }
            live.emit(listOf(LiveEvent(LiveInvalidation.CalendarInvitationsChanged(2), 0)))
            until { store.state.value.count == 2 }
            assertEquals(2, told.last())
            server.items = mixed.drop(2)
            live.emit(
                listOf(LiveEvent(LiveInvalidation.CalendarObjectChanged(null, null, "update", null, null, null), 0)),
            )
            until { store.state.value.count == 1 }
            assertEquals(1, told.last())
        }

    /** Offline the list is the copy on the phone, said as such; "Not now" sends nothing and says so. Without a copy, it cannot be read. */
    @Test
    fun offlineTheCopyShowsAndNothingIsSent() =
        runBlocking {
            val server = HeldInvitationsServer(mixed).apply { down = true }
            val saved = now.minusSeconds(3600).toEpochMilli()
            val store = made(server, MemoryInvitationsCopy(SavedInvitations(mixed, saved)))
            store.load()
            val state = store.state.value
            assertTrue(state.hasList)
            assertTrue(state.isOffline)
            assertEquals(saved, state.savedAtMs)
            assertEquals(3, told.last())
            val refused = store.setAside(state.items[0])
            assertTrue(refused.failed)
            assertTrue(refused.text, refused.text.contains("needs a connection"))
            assertTrue(server.writes.isEmpty())
            assertEquals(3, store.state.value.count)

            val empty = made(server)
            empty.load()
            assertFalse(empty.state.value.hasList)
            assertEquals(InvitationsStore.Failure.Unreachable, empty.state.value.failure)
        }

    /** Opened for one invitation, the list names its row once it has it: by its mail, by its key also set aside, by its event. */
    @Test
    fun theListOpensOnTheRowItWasOpenedFor() =
        runBlocking {
            val store = made(HeldInvitationsServer(mixed))
            store.reveal(InvitationsStore.Target.Message("M50"))
            assertNull("nothing is read yet", store.state.value.targetRow)
            store.load()
            assertEquals(
                "mail:a:INBOX:1",
                store.state.value.targetRow
                    ?.item,
            )
            store.targetShown()
            assertNull(store.state.value.targetRow)
            store.reveal(InvitationsStore.Target.Item(mixed[2].item))
            assertEquals(
                true,
                store.state.value.targetRow
                    ?.setAside,
            )
            // The event page's held change: the mail item about the event.
            store.reveal(InvitationsStore.Target.Event("O60"))
            assertEquals(
                "mail:a:INBOX:1",
                store.state.value.targetRow
                    ?.item,
            )
        }

    /** A row answered elsewhere before the list showed it is no target any more: a later opening does not jump to it. */
    @Test
    fun aTargetNoReadHoldsIsDropped() =
        runBlocking {
            val store = made(HeldInvitationsServer(mixed))
            store.reveal(InvitationsStore.Target.Item("event:gone"))
            store.load()
            assertNull(store.state.value.target)
        }

    /** The line and the badge follow the list after every read, also when another source moved the calendar's number. */
    @Test
    fun everyReadOfTheListTellsTheCalendarItsCount() =
        runBlocking {
            val calendar = CalendarStore(FakeCalendarBackend().apply { invitations = 4 }, MemoryCalendarCopy(), scope)
            val store =
                InvitationsStore(
                    HeldInvitationsServer(mixed),
                    MemoryInvitationsCopy(),
                    scope,
                    calendar::takeInvitationCount,
                )
            store.load()
            assertEquals(3, calendar.state.value.invitations)
            calendar.refreshInvitations()
            until { calendar.state.value.invitations == 4 }
            store.refresh()
            assertEquals(3, calendar.state.value.invitations)
        }

    /** An answer given in the list takes its row away at once; the next read decides what still waits. */
    @Test
    fun anAnswerTakesItsRowAwayAtOnceAndTheNextReadDecides() =
        runBlocking {
            val server = HeldInvitationsServer(mixed)
            val store = made(server)
            store.load()
            val planning = store.state.value.items[0]
            server.holdReads = true
            val answering = scope.async { store.answered(planning.item) }
            until { server.heldReads.size == 1 }
            assertFalse(
                "the answered row left at once",
                store.state.value.items
                    .any { it.item == planning.item },
            )
            assertEquals(2, told.last())
            // Answered for one occurrence only: the series still waits, and the server's list says so.
            server.holdReads = false
            server.heldReads.forEach { it.complete(Unit) }
            answering.await()
            assertTrue(
                store.state.value.items
                    .any { it.item == planning.item },
            )
            assertEquals(3, told.last())
        }

    /** "Bring all back" returns every item set aside at once, and is undone together. */
    @Test
    fun everythingSetAsideComesBackAtOnce() =
        runBlocking {
            val store = made(HeldInvitationsServer(mixed))
            store.load()
            store.setAllAside()
            assertEquals(0, store.state.value.count)
            val back = store.bringAllBack()
            assertEquals("the three set aside together and the one set aside before", 4, store.state.value.count)
            assertTrue(
                store.state.value.setAsideItems
                    .isEmpty(),
            )
            assertEquals(false, back?.failed)
            assertNotNull(back?.undo)
        }

    /** A waiting row says when, how it repeats and where, then from whom on a line of its own; one today says how soon. */
    @Test
    fun aWaitingRowSaysWhereAndFromWhomAndHowSoon() {
        val item =
            answer(70, "Planning").copy(
                start = now.plusSeconds(5280).toString(),
                end = now.plusSeconds(8880).toString(),
                rrule = "FREQ=MONTHLY;INTERVAL=3",
            )
        val row =
            InvitationsList
                .sections(listOf(item), listOf(calendar("cal-1")), mapOf("o70" to "Lothringerstr. 61"), now, clock)
                .waiting
                .single()
        val second = row.lines[1].text
        assertTrue(second, second.contains("Lothringerstr. 61"))
        assertFalse(second, second.contains("from"))
        assertEquals("from Mira Klein", row.lines[2].text)
        assertEquals(EventPage.Pill.Tone.Soon, row.pill?.tone)
    }

    /** A server without the list is said to be one; no count is invented for the badge. */
    @Test
    fun aServerWithoutTheListGivesNoCount() =
        runBlocking {
            val old =
                object : InvitationsBackend {
                    override suspend fun invitations(): InvitationListResponse = throw ApiError.Detail("Not Found", 404)

                    override suspend fun setAside(
                        items: List<String>,
                        setAside: Boolean,
                    ) = 0

                    override suspend fun import(
                        messageId: String,
                        request: ImportInvitationRequest,
                    ): InvitationResponse = throw ApiError.Detail("Not Found", 404)
                }
            val store = made(old)
            store.load()
            assertTrue(store.state.value.unsupported)
            assertTrue(told.isEmpty())
        }

    /** A change mailed by someone other than the organizer it names says both, before it is applied. */
    @Test
    fun aChangeFromAnotherSenderThanItsOrganizerSaysBoth() {
        val forged =
            change.copy(
                item = "mail:a:INBOX:2",
                organizer = EventOrganizerOut("ceo@example.com", "CEO"),
                fromAddr = "someone@evil.example",
                objectId = "o61",
            )
        val row = InvitationsList.row(forged, listOf(calendar("cal-1")), null, now, clock)
        val text = row.lines.joinToString(" ") { it.text }
        assertTrue(text, text.contains("someone@evil.example"))
        assertTrue(text, text.contains("ceo@example.com"))
        assertEquals(InvitationRow.Opens.Event(EventKey("o61", null)), row.opens)
    }

    /**
     * The mail's sender comes as a header: the organizer's own mail is no forward and its change no forgery, and a
     * real forward names its sender by name, never in the raw `"Name" <address>` form.
     */
    @Test
    fun anInvitationNamesItsSenderByNameAndSaysForwardedOnlyWhenSomeoneElseSentIt() {
        fun unfiled(from: String) =
            InvitationsList
                .row(
                    InvitationItemOut(
                        item = "mail:a:INBOX:3",
                        kind = InvitationItemOut.UNFILED,
                        status = "unlinked",
                        messageId = "m52",
                        method = "REQUEST",
                        uid = "m3",
                        summary = "Design review",
                        start = at(24),
                        end = at(25),
                        allDay = false,
                        organizer = EventOrganizerOut("dana.whitfield@example.org", "Dana Whitfield"),
                        fromAddr = from,
                        setAside = false,
                        fromSpam = false,
                    ),
                    listOf(calendar("cal-1")),
                    null,
                    now,
                    clock,
                ).lines
                .map { it.text }
        val own = unfiled("\"Dana Whitfield\" <Dana.Whitfield@example.org>")
        assertEquals(own.toString(), 2, own.size)
        assertEquals("from Dana Whitfield", own[1])
        assertEquals("Forwarded by Ben Fischer", unfiled("\"Ben Fischer\" <ben@example.com>").last())
        assertEquals("Forwarded by ben@example.com", unfiled("<ben@example.com>").last())

        val ownChange = change.copy(fromAddr = "\"Ada\" <ADA@example.org>")
        val text = InvitationsList.row(ownChange, listOf(calendar("cal-1")), null, now, clock).lines[1].text
        assertTrue(text, text.startsWith("Sent by Ada, the organizer."))
        val forged = change.copy(fromAddr = "\"Ada\" <ada@evil.example>")
        val warned = InvitationsList.row(forged, listOf(calendar("cal-1")), null, now, clock).lines[1].text
        assertTrue(warned, warned.startsWith("Sent by ada@evil.example; the organizer it names is ada@example.org."))
    }

    /** The fixture run's list counts what the calendar's fixture line says, so no picture shows a count that disagrees with its list. */
    @Test
    fun theFixtureListCountsWhatTheFixtureLineSays() {
        val routes = EventFixtures.routes(now, BERLIN)
        val list =
            ContractJson.decodeFromString(
                InvitationListResponse.serializer(),
                routes.getValue("GET /api/calendar/invitations"),
            )
        val drawn = InvitationsList.sections(list.items, emptyList(), emptyMap(), now, clock)
        assertEquals(EventFixtures.OPEN_INVITATIONS, drawn.count)
        assertEquals(list.count, drawn.count)
        assertEquals(2, drawn.setAside.size)
        assertEquals(1, drawn.spam.size)
    }
}
