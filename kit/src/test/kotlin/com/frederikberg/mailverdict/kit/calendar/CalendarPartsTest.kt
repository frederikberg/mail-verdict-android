package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.EventDeleteRequest
import com.frederikberg.mailverdict.contract.EventReminder
import com.frederikberg.mailverdict.kit.live.LiveInvalidation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

/** The window's ranges, the live targeting, the phone-only reminder names and the copy on disk. */
class CalendarPartsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun change(
        start: String?,
        end: String?,
        recurring: Boolean? = false,
    ) = LiveInvalidation.CalendarObjectChanged("a", "cal-1", "update", start, end, recurring)

    @Test
    fun liveTargetsAreTheWebsRule() {
        val june = YearMonth.of(2026, 6)
        assertEquals(
            CalendarLiveTargets.Everything,
            CalendarLiveTargets.of(change("2026-06-01T10:00:00Z", "2026-06-01T11:00:00Z", true), emptySet(), BERLIN),
        )
        assertEquals(
            CalendarLiveTargets.Everything,
            CalendarLiveTargets.of(change("2026-06-01T10:00:00Z", "2026-06-01T11:00:00Z", null), emptySet(), BERLIN),
        )
        assertEquals(CalendarLiveTargets.Everything, CalendarLiveTargets.of(change(null, null), emptySet(), BERLIN))
        assertEquals(
            CalendarLiveTargets.Everything,
            CalendarLiveTargets.of(change("not-a-date", "2026-06-15T11:00:00Z"), emptySet(), BERLIN),
        )
        assertEquals(
            CalendarLiveTargets.Everything,
            CalendarLiveTargets.of(change("2000-01-01T00:00:00Z", "2030-01-01T00:00:00Z"), emptySet(), BERLIN),
        )
        assertEquals(
            CalendarLiveTargets.Months(setOf(june)),
            CalendarLiveTargets.of(change("2026-06-15T10:00:00Z", "2026-06-15T11:00:00Z"), emptySet(), BERLIN),
        )
        assertEquals(
            CalendarLiveTargets.Months(setOf(YearMonth.of(2026, 4), june)),
            CalendarLiveTargets.of(
                change("2026-06-15T10:00:00Z", "2026-06-15T11:00:00Z"),
                setOf(YearMonth.of(2026, 4)),
                BERLIN,
            ),
        )
    }

    @Test
    fun liveTargetsReadMonthsInThePhonesZone() {
        // 23:30 UTC on 30 June is already 1 July in Berlin.
        assertEquals(
            CalendarLiveTargets.Months(setOf(YearMonth.of(2026, 7))),
            CalendarLiveTargets.of(change("2026-06-30T23:30:00Z", "2026-06-30T23:45:00Z"), emptySet(), BERLIN),
        )
    }

    @Test
    fun rangesAreThreeMonthsAroundTheCentreAndStopAtTheEdge() {
        val window = CalendarWindow(LocalDate.of(2026, 12, 21))
        val dec = YearMonth.of(2026, 12)
        assertEquals(listOf(dec.minusMonths(1), dec, dec.plusMonths(1)), window.rangeOf(dec))
        assertEquals(listOf(dec.plusMonths(2), dec.plusMonths(3), dec.plusMonths(4)), window.rangeOf(dec.plusMonths(3)))
        assertEquals(listOf(dec.plusMonths(23), dec.plusMonths(24)), window.rangeOf(dec.plusMonths(24)))
        assertEquals(listOf(dec.minusMonths(24), dec.minusMonths(23)), window.rangeOf(dec.minusMonths(24)))
        assertEquals(emptyList<YearMonth>(), window.rangeOf(dec.plusMonths(25)))
        val ranges =
            generateSequence(window.first) { it.plusMonths(1) }
                .takeWhile { it <= window.last }
                .map { window.rangeOf(it) }
                .toSet()
        assertEquals(17, ranges.size)
    }

    @Test
    fun aQueuedEventsRemindersGoByPhoneOnlyNames() {
        val timed =
            QueuedCreate(
                createRequest("Dentist", "2026-12-22T12:15:00", "2026-12-22T13:00:00", uid = "6f1c0c1e")
                    .copy(
                        reminders =
                            listOf(
                                EventReminder(offsetMinutes = -15),
                                EventReminder(at = "2026-12-20T17:00:00Z"),
                            ),
                    ),
                0,
            )
        assertEquals(
            listOf(
                ReminderFiring("mvl-6f1c0c1e|o-15@20261222T110000Z", Instant.parse("2026-12-22T11:00:00Z")),
                ReminderFiring(
                    "mvl-6f1c0c1e|a20261220T170000Z@20261220T170000Z",
                    Instant.parse("2026-12-20T17:00:00Z"),
                ),
            ),
            EventReminderIds.queued(timed, BERLIN),
        )
        // An all-day event reminds from the day's midnight where the phone is.
        val allDay =
            QueuedCreate(
                createRequest("Passport", "2026-12-24T00:00:00Z", "2026-12-25T00:00:00Z", uid = "u2")
                    .copy(tz = null, allDay = true, reminders = listOf(EventReminder(offsetMinutes = 540))),
                0,
            )
        assertEquals(listOf("mvl-u2|o540@20261224T080000Z"), EventReminderIds.queued(allDay, BERLIN).map { it.id })
    }

    /** The server names each firing it will remind of; an occurrence that does not remind names none, and a reminder without a firing is skipped. */
    @Test
    fun theServersReminderNamesAreTakenAsTheyCome() {
        val reminded =
            event("e1", "2026-12-22T11:15:00Z", "2026-12-22T12:00:00Z").copy(
                reminds = true,
                reminders =
                    listOf(
                        EventReminder(
                            offsetMinutes = -15,
                            id = "mvr-abc@20261222T110000Z",
                            firesAt = "2026-12-22T11:00:00Z",
                        ),
                        EventReminder(at = "2026-12-01T09:00:00Z"),
                    ),
            )
        assertEquals(
            listOf(ReminderFiring("mvr-abc@20261222T110000Z", Instant.parse("2026-12-22T11:00:00Z"))),
            EventReminderIds.server(reminded),
        )
        assertEquals(emptyList<ReminderFiring>(), EventReminderIds.server(reminded.copy(reminds = false)))
    }

    @Test
    fun theCopyOnDiskComesBackWholeAndAnUnreadableFileCountsAsAbsent() =
        runBlocking {
            val root = folder.newFolder("calendar")
            val first = FileCalendarCopy(root)
            val month = YearMonth.of(2026, 12)
            val saved = SavedMonth(listOf(event("e1", "2026-12-22T08:00:00Z", "2026-12-22T09:00:00Z")), true, 42)
            val queued =
                QueuedCreate(
                    createRequest("Lunch", "2026-12-22T12:00:00", "2026-12-22T13:00:00", uid = "u1"),
                    7,
                    "Read-only",
                )
            first.saveMonth(month, saved)
            first.saveDirectory(SavedDirectory(listOf(calendar("cal-1")), setOf("alex@example.com")))
            first.saveQueue(listOf(queued))
            val held = HeldDelete("e1", null, EventDeleteRequest(notify = false))
            first.saveHeldDeletes(listOf(held))
            root.resolve("months/2026-11.json").writeText("{not json")

            val read = FileCalendarCopy(root).read()

            assertEquals(mapOf(month to saved), read.months)
            assertEquals(listOf(queued), read.queue)
            assertEquals(listOf(held), read.heldDeletes)
            assertEquals(setOf("alex@example.com"), read.directory?.ownAddresses)
            assertNull(FileCalendarCopy(folder.newFolder("empty")).read().directory)
        }
}
