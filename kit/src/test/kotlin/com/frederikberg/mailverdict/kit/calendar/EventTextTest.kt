package com.frederikberg.mailverdict.kit.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

class EventTextTest {
    private val friday = Instant.parse("2026-12-11T09:00:00Z")

    private fun sentence(rule: String?) = RecurrenceSentence.describe(rule, friday, ZoneOffset.UTC)

    @Test
    fun aRuleThatDoesNotRepeatHasNoSentence() {
        assertNull(sentence(null))
        assertNull(sentence(""))
    }

    @Test
    fun repeatRulesReadLikeTheWeb() {
        assertEquals("Every day", sentence("FREQ=DAILY"))
        assertEquals("Every 2 weeks on Friday", sentence("RRULE:FREQ=WEEKLY;INTERVAL=2"))
        assertEquals("Every weekday", sentence("FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR"))
        assertEquals("Every week on Monday and Wednesday", sentence("FREQ=WEEKLY;BYDAY=WE,MO"))
        assertEquals("Every month on the 11th", sentence("FREQ=MONTHLY"))
        assertEquals("Every month on the last Friday", sentence("FREQ=MONTHLY;BYDAY=-1FR"))
        assertEquals("Every month on the last day", sentence("FREQ=MONTHLY;BYMONTHDAY=-1"))
        assertEquals("Every year on 11 Dec, 3 times", sentence("FREQ=YEARLY;COUNT=3"))
        assertEquals("Every day, 1 time", sentence("FREQ=DAILY;COUNT=1"))
    }

    @Test
    fun anUntilInstantNamesTheDayItFallsOnWhereTheReaderIs() {
        assertEquals("Every day, until 31 Dec 2026", sentence("FREQ=DAILY;UNTIL=20261231"))
        val berlin = ZoneId.of("Europe/Berlin")
        assertEquals(
            "Every day, until 1 Jan 2027",
            RecurrenceSentence.describe("FREQ=DAILY;UNTIL=20261231T233000Z", friday, berlin),
        )
    }

    @Test
    fun partsTheSentenceCannotStateAreFlaggedNotDropped() {
        assertEquals("Every month on the 11th (with further conditions)", sentence("FREQ=MONTHLY;BYSETPOS=1"))
        assertEquals("Repeats (FREQ=HOURLY)", sentence("FREQ=HOURLY"))
    }

    @Test
    fun linksAreCutOutOfPlainTextWithoutTheirTrailingPunctuation() {
        assertEquals(
            listOf(
                EventLinks.Part.Text("Join at "),
                EventLinks.Part.Url("https://meet.google.com/abc-defg"),
                EventLinks.Part.Text(". Thanks"),
            ),
            EventLinks.split("Join at https://meet.google.com/abc-defg. Thanks"),
        )
    }

    @Test
    fun aMeetingLinkIsFoundByItsHostNeverALookalike() {
        assertEquals(
            EventLinks.MeetingLink("https://acme.zoom.us/j/1", "Join Zoom meeting"),
            EventLinks.meetingLink(listOf(null, "Room 4", "Dial in or https://acme.zoom.us/j/1")),
        )
        assertNull(EventLinks.meetingLink(listOf("https://zoom.us.evil.example/j/1", "https://notzoom.us/x")))
    }

    /** Expected values computed with the web's own palette function, so both clients agree. */
    @Test
    fun anUncolouredCalendarGetsTheSameColourAsTheWeb() {
        assertEquals("#3b82f6", CalendarColor.paletteColor("5b1d7e0a-3c2f-4b8e-9f10-2a6c4d8e0301"))
        assertEquals("#ef4444", CalendarColor.paletteColor("00000000-0000-0000-0000-000000000000"))
        assertEquals("#22c55e", CalendarColor.paletteColor("ffffffff-ffff-ffff-ffff-ffffffffffff"))
    }

    @Test
    fun aServerColourThatIsNotHexNeverIsUsed() {
        val resolved = CalendarColor.resolve(CalendarFixtures.calendar(null, color = "red;background:url(x)"))
        assertTrue(resolved in CalendarColor.palette)
        assertEquals("#123456", CalendarColor.resolve(CalendarFixtures.calendar(null, color = "#123456")))
        assertEquals(0xFF112233.toInt(), CalendarColor.argb("#123"))
        assertEquals(0xFFFF0000.toInt(), CalendarColor.argb("#ff000080"))
    }

    /** A custom reminder is written as the person picked it: amount and unit before a timed start, days and a time for an all-day event. */
    @Test
    fun aCustomReminderReadsAsItWasPicked() {
        val clock = CalendarClock(ZoneId.of("Europe/Berlin"), clock24 = true)
        val today = java.time.LocalDate.of(2026, 12, 23)

        fun text(
            reminder: com.frederikberg.mailverdict.contract.EventReminder,
            allDay: Boolean,
        ) = ReminderPresets.text(reminder, allDay, clock, today)
        assertEquals("3 h before", text(ReminderPresets.custom(3, 60), allDay = false))
        assertEquals("3 weeks before", text(ReminderPresets.custom(3, 10080), allDay = false))
        assertEquals("2 days before at 18:00", text(ReminderPresets.customAllDay(2, 18 * 60), allDay = true))
        assertEquals("On the day at 07:30", text(ReminderPresets.customAllDay(0, 7 * 60 + 30), allDay = true))
    }
}
