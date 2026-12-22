package com.frederikberg.mailverdict.kit.fixtures

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/**
 * Canned calendar servers, calendars and events: the same story the iPhone app's fixtures tell, so one
 * screen shows the same events on both phones. Everything is placed relative to [routes]' `now`, read in
 * its zone: one event is running, one starts within the hour, one waits for an answer, and the weeks
 * around hold two series, an all-day span, a night across midnight, a cancelled event of a read-only
 * calendar in another time zone, free time, a write the server has not confirmed and one it replaced;
 * further out a haircut, and near the List's far edge a passport expiring and a climbing evening.
 *
 * `GET /calendar/events` answers the 49 months around today, an event once per month it overlaps in UTC;
 * the request's own `tz` and `calendars` are not looked at. A write answers a canned result and its body
 * is what [FixtureInterceptor.recorded] keeps.
 */
object EventFixtures {
    const val PERSONAL = ReaderFixtures.CALENDAR
    val WORK = id('c', 2)
    val CLIMBING = id('c', 3)
    val TODOS = id('c', 4)

    /** A colleague's calendar on a second server, shared read-only. */
    val SHARED = id('c', 5)

    /** A to-do list: holds no events and is not enabled. */
    val SHOPPING = id('c', 6)
    val SERVER = id('d', 1)
    val STUDIO_SERVER = id('d', 2)

    val STANDUP = id('e', 1)
    val BOULDERING = id('e', 2)

    /** Four guests, a video-call link, a place, a reminder and notes with a link, every other week; already over. */
    val DESIGN_REVIEW = id('e', 3)

    /** Running now. */
    val ONE_ON_ONE = id('e', 4)

    /** Starts within the hour. */
    val DENTIST = id('e', 5)

    /** Waits for the person's answer. */
    val PLANNING = id('e', 6)
    val HAIRCUT = id('e', 7)

    /** Declined, so not drawn. */
    val SPRINT_REVIEW = id('e', 8)

    /** Answered Tentative. */
    val TEAM_LUNCH = id('e', 9)
    val CONFERENCE = id('e', 10)
    val NIGHT_TRAIN = id('e', 11)

    /** Cancelled by its organizer, in the read-only shared calendar, made in another time zone. */
    val WRAP_UP = id('e', 12)

    /** Marked Free. */
    val RENEW_PASSPORT = id('e', 13)
    val BOOK_TRAIN = id('e', 14)

    /** Written on the phone and not confirmed by the calendar server yet. */
    val PLUMBER = id('e', 15)

    /** The calendar server replaced the last change with its own version. */
    val PARENTS_VISIT = id('e', 16)
    val LATER_HAIRCUT = id('e', 17)
    val PASSPORT_EXPIRES = id('e', 18)
    val EDGE_BOULDERING = id('e', 19)

    /** Months before and after the launch month that have a route. */
    const val MONTHS_AROUND = 24

    private val instantText = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ssxxx")
    private val recurrenceText = DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss'Z'")
    private val dayText = DateTimeFormatter.ofPattern("uuuuMMdd")

    internal fun id(
        kind: Char,
        n: Int,
    ) = "00000000-0000-4000-8000-000000008$kind${n.toString(16).padStart(2, '0')}"

    private fun fields(vararg pairs: Pair<String, String>) =
        pairs.joinToString(",", "{", "}") { (name, value) -> "\"$name\":$value" }

    private fun quoted(text: String?) =
        text?.let { "\"" + it.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"" } ?: "null"

    private class Calendar(
        val id: String,
        val name: String,
        val color: String,
        val server: String = SERVER,
        val serverName: String = "Nextcloud",
        val readOnly: Boolean = false,
        val enabled: Boolean = true,
        val holdsEvents: Boolean = true,
        val identity: String? = null,
        val count: Int,
    ) {
        val json: String get() =
            """
            {"id":"$id","dav_account_id":"$server","dav_account_name":"$serverName","display_name":"$name",
             "color":"$color","color_override":null,"is_visible":true,"is_enabled":$enabled,"read_only":$readOnly,
             "identity_id":${quoted(identity)},"intake":"${if (identity != null) "import_and_link" else "none"}",
             "supported_components":["${if (holdsEvents) "VEVENT" else "VTODO"}"],"holds_events":$holdsEvents,
             "sync_error":null,"initial_sync_done":true,"total_count":$count,"default_reminder_minutes":null,
             "reminders_enabled":null,"resolved_default_reminder_minutes":${if (readOnly) "null" else "15"}}
            """.trimIndent()
    }

    private val calendars =
        listOf(
            Calendar(PERSONAL, "Personal", "#0d9488", identity = ReaderFixtures.IDENTITY, count = 212),
            Calendar(WORK, "Work", "#2563eb", identity = ReaderFixtures.IDENTITY, count = 640),
            Calendar(CLIMBING, "Climbing", "#65a30d", count = 96),
            Calendar(TODOS, "Todos", "#a78bfa", count = 41),
            Calendar(
                SHARED,
                "Work (shared)",
                "#2563eb",
                server = STUDIO_SERVER,
                serverName = "Studio Kaltwasser",
                readOnly = true,
                count = 58,
            ),
            Calendar(SHOPPING, "Shopping", "", enabled = false, holdsEvents = false, count = 0),
        )

    private fun guest(
        email: String,
        name: String,
        partstat: String,
    ) = """{"email":"$email","cn":"$name","partstat":"$partstat","role":"req-participant"}"""

    private fun organizer(
        email: String,
        name: String,
    ) = """{"email":"$email","cn":"$name"}"""

    private val me = organizer("alex@example.com", "Alex Example")
    private val mira = organizer("mira.klein@example.com", "Mira Klein")
    private val ada = organizer("ada@example.org", "Ada Lovelace")
    private val ben = organizer("ben@example.com", "Ben Fischer")

    /** One event, or one occurrence of a series when [rrule] is set: timed ([start] to [end]) or all-day. */
    private class Item(
        val id: String,
        val calendar: String,
        val summary: String,
        val start: ZonedDateTime? = null,
        val end: ZonedDateTime? = null,
        val day: LocalDate? = null,
        val days: Int = 1,
        /** The zone the event was made in, when it is not the phone's. */
        val madeIn: ZoneId? = null,
        val location: String? = null,
        val description: String? = null,
        val status: String = "confirmed",
        val rrule: String? = null,
        val organizer: String? = null,
        val attendees: List<String> = emptyList(),
        val partstat: String? = null,
        val pending: Boolean = false,
        val syncError: String? = null,
        val readOnly: Boolean = false,
        val reminder: Int? = null,
        val transparency: String = "opaque",
    ) {
        val allDay: Boolean get() = day != null

        val begin: Instant get() = day?.atStartOfDay()?.toInstant(ZoneOffset.UTC) ?: start!!.toInstant()

        val finish: Instant
            get() = day?.plusDays(days.toLong())?.atStartOfDay()?.toInstant(ZoneOffset.UTC) ?: end!!.toInstant()

        /** An occurrence is named by its start in UTC, an all-day one by its day. */
        val recurrenceId: String?
            get() =
                when {
                    rrule == null -> null
                    allDay -> dayText.format(day!!)
                    else -> recurrenceText.format(begin.atOffset(ZoneOffset.UTC))
                }

        val json: String
            get() {
                val zone = if (allDay) ZoneOffset.UTC else madeIn ?: start!!.zone
                val reminders = reminder?.let { """[{"offset_minutes":-$it}]""" } ?: "[]"
                return fields(
                    "object_id" to quoted(id),
                    "recurrence_id" to quoted(recurrenceId),
                    "calendar_id" to quoted(calendar),
                    "uid" to quoted("$id@example.com"),
                    "summary" to quoted(summary),
                    "dtstart" to quoted(instantText.format(begin.atZone(zone))),
                    "dtend" to quoted(instantText.format(finish.atZone(zone))),
                    "tz" to quoted(if (allDay) null else zone.id),
                    "all_day" to "$allDay",
                    "location" to quoted(location),
                    "description" to quoted(description),
                    "status" to quoted(status),
                    "sequence" to "0",
                    "rrule" to quoted(rrule),
                    "organizer" to (organizer ?: "null"),
                    "attendees" to attendees.joinToString(",", "[", "]"),
                    "partstat" to quoted(partstat),
                    "is_recurring" to "${rrule != null}",
                    "is_exception" to "false",
                    "pending" to "$pending",
                    "sync_error" to quoted(syncError),
                    "own_reply" to "null",
                    "source_message_id" to "null",
                    "read_only" to "$readOnly",
                    "reminders" to reminders,
                    "transparency" to quoted(transparency),
                )
            }
    }

    private fun items(
        now: Instant,
        zone: ZoneId,
    ): List<Item> {
        val minute = now.truncatedTo(ChronoUnit.MINUTES).atZone(zone)
        val today = minute.toLocalDate()

        fun at(
            days: Long,
            time: String,
        ) = ZonedDateTime.of(today.plusDays(days), LocalTime.parse(time), zone)

        fun weekday(days: Long) = today.plusDays(days).dayOfWeek !in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

        fun friday(days: Long) = today.plusDays(days).dayOfWeek == DayOfWeek.FRIDAY

        val standup = { days: Long ->
            Item(
                STANDUP,
                WORK,
                "Standup",
                at(days, "09:00"),
                at(days, "09:15"),
                location = "https://meet.example.com/standup",
                rrule = "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR",
            )
        }
        val bouldering = { days: Long ->
            Item(
                BOULDERING,
                CLIMBING,
                "Bouldering",
                at(days, "18:00"),
                at(days, "20:00"),
                location = "Kletterhalle Aachen",
                rrule = "FREQ=WEEKLY;BYDAY=FR",
            )
        }
        val running = minute.minusMinutes(32)
        val next = minute.plusMinutes(58)
        val planning = minute.plusMinutes(88)
        val edge = today.plusMonths(MONTHS_AROUND.toLong())
        return (-7L..60L).filter(::weekday).map(standup) +
            (-7L..60L).filter(::friday).map(bouldering) +
            listOf(
                Item(
                    DESIGN_REVIEW,
                    WORK,
                    "Design review: navigation for calendar and contacts on the phone, round two",
                    at(0, "11:00"),
                    at(0, "12:30"),
                    location = "Room Kopenhagen, 3rd floor\nBüchel 12, 52062 Aachen",
                    description =
                        "Second pass over the bottom bar. Mockups: https://docs.example.com/design/nav-2\n\n" +
                            "Join: https://zoom.us/j/99887766554",
                    rrule = "FREQ=WEEKLY;INTERVAL=2;BYDAY=${today.dayOfWeek.name.take(2)}",
                    organizer = me,
                    attendees =
                        listOf(
                            guest("alex@example.com", "Alex Example", "accepted"),
                            guest("mira.klein@example.com", "Mira Klein", "accepted"),
                            guest("ben@example.com", "Ben Fischer", "tentative"),
                            guest("ada@example.org", "Ada Lovelace", "needs-action"),
                        ),
                    partstat = "accepted",
                    reminder = 15,
                ),
                Item(
                    ONE_ON_ONE,
                    WORK,
                    "1:1 with Mira",
                    running,
                    running.plusMinutes(60),
                    location = "https://meet.example.com/mira",
                    organizer = me,
                    attendees =
                        listOf(
                            guest("alex@example.com", "Alex Example", "accepted"),
                            guest("mira.klein@example.com", "Mira Klein", "accepted"),
                        ),
                    partstat = "accepted",
                ),
                Item(
                    DENTIST,
                    PERSONAL,
                    "Dentist",
                    next,
                    next.plusMinutes(45),
                    location = "Praxis Dr. Weber, Theaterstr. 12",
                    reminder = 30,
                ),
                Item(
                    PLANNING,
                    WORK,
                    "Quarterly planning Q1",
                    planning,
                    planning.plusMinutes(60),
                    location = "Room Oslo",
                    organizer = mira,
                    attendees =
                        listOf(
                            guest("mira.klein@example.com", "Mira Klein", "accepted"),
                            guest("alex@example.com", "Alex Example", "needs-action"),
                        ),
                    partstat = "needs-action",
                ),
                Item(HAIRCUT, PERSONAL, "Haircut", at(2, "17:30"), at(2, "18:15"), location = "Salon Nord"),
                Item(
                    SPRINT_REVIEW,
                    WORK,
                    "Sprint review",
                    at(1, "14:00"),
                    at(1, "15:00"),
                    organizer = ben,
                    attendees = listOf(guest("alex@example.com", "Alex Example", "declined")),
                    partstat = "declined",
                ),
                Item(
                    TEAM_LUNCH,
                    WORK,
                    "Team lunch",
                    at(3, "12:00"),
                    at(3, "13:30"),
                    location = "Mensa",
                    organizer = ada,
                    attendees = listOf(guest("alex@example.com", "Alex Example", "tentative")),
                    partstat = "tentative",
                ),
                Item(
                    CONFERENCE,
                    PERSONAL,
                    "Conference in Lisbon",
                    day = today.plusDays(2),
                    days = 3,
                    location = "Lisbon",
                ),
                Item(
                    NIGHT_TRAIN,
                    PERSONAL,
                    "Night train to Vienna",
                    at(4, "22:30"),
                    at(5, "06:00"),
                    location = "Aachen Hbf",
                ),
                Item(
                    WRAP_UP,
                    SHARED,
                    "Team wrap-up",
                    at(3, "16:00"),
                    at(3, "16:30"),
                    madeIn = ZoneId.of("Europe/Lisbon"),
                    status = "cancelled",
                    organizer = ada,
                    attendees = listOf(guest("ada@example.org", "Ada Lovelace", "accepted")),
                    readOnly = true,
                ),
                Item(
                    RENEW_PASSPORT,
                    TODOS,
                    "Renew passport",
                    at(3, "10:00"),
                    at(3, "10:30"),
                    transparency = "transparent",
                ),
                Item(
                    BOOK_TRAIN,
                    TODOS,
                    "✓ Book train to Utrecht",
                    day = today.plusDays(3),
                    transparency = "transparent",
                ),
                Item(PLUMBER, PERSONAL, "Call plumber", at(1, "17:00"), at(1, "17:30"), pending = true),
                Item(
                    PARENTS_VISIT,
                    PERSONAL,
                    "Parents' visit",
                    at(2, "11:00"),
                    at(2, "13:00"),
                    syncError = "Your last change to this event was replaced by the server's own version.",
                ),
                Item(LATER_HAIRCUT, PERSONAL, "Haircut", at(23, "17:30"), at(23, "18:15"), location = "Salon Nord"),
                Item(
                    PASSPORT_EXPIRES,
                    PERSONAL,
                    "Passport expires",
                    day = edge.minusMonths(2),
                    reminder = 7 * 1440,
                ),
            ) +
            (0L..2L).map { weeks ->
                val evening = ZonedDateTime.of(edge.minusWeeks(weeks), LocalTime.of(18, 0), zone)
                Item(
                    EDGE_BOULDERING,
                    CLIMBING,
                    "Bouldering",
                    evening,
                    evening.plusHours(2),
                    location = "Kletterhalle Aachen",
                    rrule = "FREQ=WEEKLY",
                )
            }
    }

    private fun month(
        month: YearMonth,
        items: List<Item>,
    ): String {
        val from = month.atDay(1).atStartOfDay().toInstant(ZoneOffset.UTC)
        val to =
            month
                .plusMonths(1)
                .atDay(1)
                .atStartOfDay()
                .toInstant(ZoneOffset.UTC)
        val events =
            items
                .filter { it.begin < to && it.finish > from }
                .sortedBy { it.begin }
                .joinToString(",") { it.json }
        return """{"events":[$events],"truncated":false}"""
    }

    /** The routes with the story placed around [now], its days and times read in [zone]. */
    fun routes(
        now: Instant,
        zone: ZoneId,
    ): Map<String, String> =
        buildMap {
            val items = items(now, zone)
            put("GET /api/calendars", "[${calendars.joinToString(",") { it.json }}]")
            put("POST /api/calendars", calendars.first().json)
            for (calendar in calendars) {
                put("PATCH /api/calendars/${calendar.id}", calendar.json)
                put("DELETE /api/calendars/${calendar.id}", "{}")
            }
            val current = YearMonth.from(now.atZone(zone))
            for (offset in -MONTHS_AROUND..MONTHS_AROUND) {
                val month = current.plusMonths(offset.toLong())
                put("GET /api/calendar/events?month=$month", month(month, items))
            }
            put("POST /api/calendar/events", items.first { it.id == DENTIST }.json)
            for ((id, occurrences) in items.groupBy { it.id }) {
                val page = (occurrences.firstOrNull { it.rrule == null } ?: occurrences.first()).json
                put("GET /api/calendar/events/$id", page)
                put("PATCH /api/calendar/events/$id", page)
                put("DELETE /api/calendar/events/$id", "{}")
                for (occurrence in occurrences) {
                    occurrence.recurrenceId?.let {
                        put("GET /api/calendar/events/$id?recurrence_id=$it", occurrence.json)
                    }
                }
            }
            val links =
                """
                {"base_revision":3,"rows":[{"identity_id":"${ReaderFixtures.IDENTITY}","identity_address":"alex@example.com",
                 "account_id":"${Fixtures.PRIVATE_ACCOUNT}","calendar_ids":["$PERSONAL","$WORK"],
                 "receives_invitations_calendar_id":"$PERSONAL"}]}
                """.trimIndent()
            put("GET /api/calendar/links", links)
            put("PUT /api/calendar/links", links)
            val servers =
                listOf(
                    server(
                        SERVER,
                        "Nextcloud",
                        "https://cloud.example.com/remote.php/dav/",
                        "alex",
                        calendars.filter { it.server == SERVER }.map {
                            collection(it.id, "calendar", it.name, it.count)
                        } +
                            ContactFixtures.books.map { collection(it.id, "addressbook", it.name, it.count) },
                        now,
                    ),
                    server(
                        STUDIO_SERVER,
                        "Studio Kaltwasser",
                        "https://dav.studio.example.org/",
                        "alex@studio.example.org",
                        calendars.filter { it.server == STUDIO_SERVER }.map {
                            collection(it.id, "calendar", it.name, it.count)
                        },
                        now,
                    ),
                )
            put("GET /api/dav-accounts", servers.joinToString(",", "[", "]") { it.second })
            put("POST /api/dav-accounts", servers.first().second)
            for ((id, json) in servers) {
                put("GET /api/dav-accounts/$id", json)
                put("PATCH /api/dav-accounts/$id", json)
                put("DELETE /api/dav-accounts/$id", "{}")
                put("POST /api/dav-accounts/$id/sync", """{"status":"sync_requested","dav_account_id":"$id"}""")
            }
        }

    /** A calendar server, polled a minute and a half before [now]. */
    private fun server(
        id: String,
        name: String,
        url: String,
        username: String,
        collections: List<String>,
        now: Instant,
    ): Pair<String, String> {
        val polled = instantText.format(now.minusSeconds(90).atOffset(ZoneOffset.UTC))
        return id to
            """
            {"id":"$id","name":"$name","discovery_url":"$url",
             "username":"$username","is_active":true,"state":"active","state_error":null,
             "last_polled_at":"$polled","collections":[${collections.joinToString(",")}],
             "created_at":"2026-01-01T00:00:00+00:00","updated_at":"2026-01-01T00:00:00+00:00"}
            """.trimIndent()
    }

    private fun collection(
        id: String,
        kind: String,
        name: String,
        count: Int,
    ) = """{"id":"$id","kind":"$kind","display_name":"$name","sync_tier":"active","initial_sync_done":true,
        |"total_count":$count,"backfill_total":null,"last_synced_at":"2026-12-01T08:00:00+00:00"}
        """.trimMargin()
}
