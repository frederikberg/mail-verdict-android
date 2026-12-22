package com.frederikberg.mailverdict.kit.api

import com.frederikberg.mailverdict.contract.EventDeleteRequest
import com.frederikberg.mailverdict.contract.RecurrenceScope
import com.frederikberg.mailverdict.kit.TestServer
import com.frederikberg.mailverdict.kit.auth.AuthMode
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.RequestFactory
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.YearMonth
import java.time.ZoneId

class CalendarApiTest {
    private val server = TestServer()
    private val api = ApiClient(RequestFactory(server.baseUrl, "Test phone") { AuthMode.None }, OkHttpClient())

    @After
    fun stop() = server.close()

    /** The month is the device zone's local month, so the zone goes with every list, and the chosen calendars as one list. */
    @Test
    fun anEventListAsksForTheMonthInTheDevicesZone() =
        runBlocking {
            server.script("/api/calendar/events", TestServer.json("""{"events":[]}"""))

            val answer = api.listEvents(YearMonth.of(2026, 3), ZoneId.of("Europe/Berlin"), listOf("a", "b"))

            val url = server.requestsTo("/api/calendar/events").single().url
            assertEquals("2026-03", url.queryParameter("month"))
            assertEquals("Europe/Berlin", url.queryParameter("tz"))
            assertEquals("a,b", url.queryParameter("calendars"))
            assertEquals(false, answer.truncated)
        }

    @Test
    fun noChosenCalendarsLeavesTheParameterOut() =
        runBlocking {
            server.script("/api/calendar/events", TestServer.json("""{"events":[],"truncated":true}"""))

            val answer = api.listEvents(YearMonth.of(2026, 3), ZoneId.of("UTC"))

            assertNull(
                server
                    .requestsTo("/api/calendar/events")
                    .single()
                    .url
                    .queryParameter("calendars"),
            )
            assertEquals(true, answer.truncated)
        }

    @Test
    fun deletingOneOccurrenceSendsItsScopeAndADeleteOfTheWholeSendsNoBody() =
        runBlocking {
            server.script("/api/calendar/events/e1", TestServer.status(204), TestServer.status(204))

            api.deleteEvent("e1", EventDeleteRequest(RecurrenceScope.This, "20261221T143000Z"))
            api.deleteEvent("e1")

            val sent = server.requestsTo("/api/calendar/events/e1")
            assertEquals("""{"scope":"this","recurrence_id":"20261221T143000Z"}""", sent[0].body?.utf8())
            assertNull(sent[1].body?.utf8()?.takeIf { it.isNotEmpty() })
        }

    @Test
    fun aCalendarIsDeletedWithTheEventCountTheServerChecks() =
        runBlocking {
            server.script("/api/calendars/c1", TestServer.status(204))

            api.deleteCalendar("c1", 42)

            assertEquals(
                "42",
                server
                    .requestsTo("/api/calendars/c1")
                    .single()
                    .url
                    .queryParameter("confirm_event_count"),
            )
        }
}
