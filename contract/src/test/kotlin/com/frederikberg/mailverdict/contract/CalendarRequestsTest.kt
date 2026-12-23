package com.frederikberg.mailverdict.contract

import org.junit.Assert.assertEquals
import org.junit.Test

/** What each write puts on the wire: a left-out field is untouched on the server, a cleared one is not the same thing. */
class CalendarRequestsTest {
    private fun update(request: CalendarUpdateRequest) =
        ContractJson.encodeToString(CalendarUpdateRequest.serializer(), request)

    @Test
    fun aCalendarChangeSendsOnlyWhatItNamesAndAClearAsAnExplicitNull() {
        assertEquals("""{"is_visible":false}""", update(CalendarUpdateRequest(isVisible = false)))
        assertEquals(
            """{"color_override":null,"identity_id":"i1","default_reminder_minutes":15,"reminders_enabled":null}""",
            update(
                CalendarUpdateRequest(
                    colorOverride = CalendarUpdateRequest.color(null),
                    identityId = CalendarUpdateRequest.identity("i1"),
                    defaultReminderMinutes = CalendarUpdateRequest.reminderMinutes(15),
                    remindersEnabled = CalendarUpdateRequest.remindersOn(null),
                ),
            ),
        )
    }

    @Test
    fun anEventChangeSendsAnEmptyListAsTheClearAndALeftOutOneAsNothing() {
        fun encode(request: EventUpdateRequest) = ContractJson.encodeToString(EventUpdateRequest.serializer(), request)

        assertEquals("""{"summary":"Dentist"}""", encode(EventUpdateRequest(summary = "Dentist")))
        assertEquals("""{"rrule":"","reminders":[]}""", encode(EventUpdateRequest(rrule = "", reminders = emptyList())))
    }

    /** A create always says whether the event is all-day, so what went out is what the form showed. */
    @Test
    fun aNewEventAlwaysStatesWhetherItIsAllDay() {
        val body =
            ContractJson.encodeToString(
                EventCreateRequest.serializer(),
                EventCreateRequest("c1", "Dentist", "2026-12-21T15:30:00", "2026-12-21T16:30:00", tz = "Europe/Berlin"),
            )
        assertEquals(
            """{"calendar_id":"c1","summary":"Dentist","dtstart":"2026-12-21T15:30:00",""" +
                """"dtend":"2026-12-21T16:30:00","tz":"Europe/Berlin","all_day":false,"notify":false}""",
            body,
        )
    }

    @Test
    fun aContactChangeSendsAnEmptyTextAsTheClearAndALeftOutFieldAsNothing() {
        fun encode(request: ContactUpdateRequest) =
            ContractJson.encodeToString(ContactUpdateRequest.serializer(), request)

        assertEquals(
            """{"notes":"","photo_data_url":""}""",
            encode(ContactUpdateRequest(notes = "", photoDataUrl = "")),
        )
        assertEquals("""{"phones":[]}""", encode(ContactUpdateRequest(phones = emptyList())))
    }

    @Test
    fun aListCarriesItsCursorOnlyWhileThereIsMore() {
        val last =
            ContractJson.decodeFromString(ContactListResponse.serializer(), """{"contacts":[],"has_more":false}""")
        assertEquals(null, last.nextCursor)
        val more =
            ContractJson.decodeFromString(
                ContactListResponse.serializer(),
                """{"contacts":[],"has_more":true,"next_cursor":"NTA="}""",
            )
        assertEquals("NTA=", more.nextCursor)
    }
}
