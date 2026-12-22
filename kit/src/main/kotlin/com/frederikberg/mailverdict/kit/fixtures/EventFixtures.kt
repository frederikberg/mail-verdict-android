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

/**
 * Canned calendar servers, calendars and events. Every day is counted from [today] and times are read in
 * [zone], so the same screen shows the same week whenever it is looked at; [Fixtures.routes] passes the
 * launch day and the device zone, a test passes its own.
 *
 * `GET /calendar/events` answers the 49 months around [today], an event once per month it overlaps in
 * UTC; the request's own `tz` and `calendars` are not looked at. A write answers a canned result and its
 * body is what [FixtureInterceptor.recorded] keeps.
 */
object EventFixtures {
    const val PERSONAL = ReaderFixtures.CALENDAR
    val WORK = id('c', 2)
    val FAMILY = id('c', 3)
    val HOLIDAYS = id('c', 4)
    val ARCHIVE = id('c', 5)
    val SERVER = id('d', 1)

    /** A weekly series, an invitation waiting for an answer, a cancelled event and a read-only calendar's day. */
    val STANDUP = id('e', 1)
    val LUNCH = id('e', 2)
    val DENTIST = id('e', 3)
    val NIGHT_TRAIN = id('e', 4)
    val DESIGN_REVIEW = id('e', 5)
    val CONFERENCE = id('e', 6)
    val PLANNING = id('e', 7)
    val GAMES_NIGHT = id('e', 8)
    val FOCUS = id('e', 9)
    val LISBON_CALL = id('e', 10)
    val WINTER_BREAK = id('e', 11)
    val CANCELLED_WORKSHOP = id('e', 12)
    val UNSAVED = id('e', 13)
    val CLIMBING = id('e', 14)
    val BIRTHDAY_DINNER = id('e', 15)
    val RETRO = id('e', 16)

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
        text?.let { "\"" + it.replace("\\", "\\\\").replace("\"", "\\\"") + "\"" } ?: "null"

    private class Calendar(
        val id: String,
        val name: String,
        val color: String,
        val readOnly: Boolean = false,
        val visible: Boolean = true,
        val identity: String? = null,
        val count: Int,
        val reminder: Int? = null,
    ) {
        val json: String get() =
            """
            {"id":"$id","dav_account_id":"$SERVER","dav_account_name":"Nextcloud","display_name":"$name",
             "color":"$color","color_override":null,"is_visible":$visible,"is_enabled":true,"read_only":$readOnly,
             "identity_id":${quoted(identity)},"intake":"none","supported_components":["VEVENT"],"holds_events":true,
             "sync_error":null,"initial_sync_done":true,"total_count":$count,"default_reminder_minutes":null,
             "reminders_enabled":null,"resolved_default_reminder_minutes":$reminder}
            """.trimIndent()
    }

    private val calendars =
        listOf(
            Calendar(PERSONAL, "Personal", "#22c55e", identity = ReaderFixtures.IDENTITY, count = 42, reminder = 15),
            Calendar(WORK, "Work", "#3b82f6", identity = ReaderFixtures.IDENTITY, count = 311, reminder = 10),
            Calendar(FAMILY, "Family", "#f97316", count = 18),
            Calendar(HOLIDAYS, "Public holidays", "#a855f7", readOnly = true, count = 26),
            Calendar(ARCHIVE, "Old projects", "#6b7280", visible = false, count = 120),
        )

    private fun guest(
        email: String,
        name: String,
        partstat: String,
        role: String = "req-participant",
    ) = """{"email":"$email","cn":"$name","partstat":"$partstat","role":"$role"}"""

    private fun me(partstat: String) = guest("alex@example.com", "Alex Example", partstat)

    private fun ada(partstat: String) = guest("ada@example.com", "Ada Lovelace", partstat)

    private fun ben(partstat: String) = guest("ben@example.com", "Ben Fischer", partstat, "opt-participant")

    private val olga = guest("olga@example.com", "Olga Organizer", "accepted", "chair")

    private const val OLGA = """{"email":"olga@example.com","cn":"Olga Organizer"}"""

    /** One thing in a calendar: a timed event ([start] to [end]) or an all-day one ([day], [days] long), once or as a series. */
    private class Item(
        val id: String,
        val calendar: String,
        val summary: String,
        val start: ZonedDateTime? = null,
        val end: ZonedDateTime? = null,
        val day: LocalDate? = null,
        val days: Int = 1,
        val location: String? = null,
        val description: String? = null,
        val status: String = "confirmed",
        val weekly: DayOfWeek? = null,
        val organizer: String? = null,
        val attendees: List<String> = emptyList(),
        val partstat: String? = null,
        val pending: Boolean = false,
        val syncError: String? = null,
        val readOnly: Boolean = false,
        val reminder: Int? = null,
        val transparency: String = "opaque",
        val sequence: Int = 0,
    ) {
        val allDay: Boolean get() = day != null

        /** The first occurrence's start, as an instant. */
        fun begin(shift: Long = 0): Instant =
            if (day !=
                null
            ) {
                day.plusDays(shift).atStartOfDay().toInstant(ZoneOffset.UTC)
            } else {
                start!!.plusDays(shift).toInstant()
            }

        fun finish(shift: Long = 0): Instant =
            if (day !=
                null
            ) {
                day.plusDays(shift + days).atStartOfDay().toInstant(ZoneOffset.UTC)
            } else {
                end!!.plusDays(shift).toInstant()
            }

        /** Day offsets of the occurrences: one for a single event, a window of weeks for a series. */
        val shifts: List<Long> get() = if (weekly == null) listOf(0L) else (-8L..8L).map { it * 7 }

        /** A series' occurrence is named by its start in UTC, an all-day one by its day. */
        fun recurrenceId(shift: Long): String? =
            when {
                weekly == null -> null
                allDay -> dayText.format(day!!.plusDays(shift))
                else -> recurrenceText.format(begin(shift).atOffset(ZoneOffset.UTC))
            }

        fun json(shift: Long): String {
            val offset = { instant: Instant -> if (allDay) ZoneOffset.UTC else start!!.zone.rules.getOffset(instant) }
            val from = begin(shift).atOffset(offset(begin(shift)))
            val to = finish(shift).atOffset(offset(finish(shift)))
            val reminders = reminder?.let { """[{"offset_minutes":-$it}]""" } ?: "[]"
            val rule = weekly?.let { quoted("FREQ=WEEKLY;BYDAY=${it.name.take(2)}") }
            return fields(
                "object_id" to quoted(id),
                "recurrence_id" to quoted(recurrenceId(shift)),
                "calendar_id" to quoted(calendar),
                "uid" to quoted("$id@example.com"),
                "summary" to quoted(summary),
                "dtstart" to quoted(instantText.format(from)),
                "dtend" to quoted(instantText.format(to)),
                "tz" to quoted(if (allDay) null else start!!.zone.id),
                "all_day" to "$allDay",
                "location" to quoted(location),
                "description" to quoted(description),
                "status" to quoted(status),
                "sequence" to "$sequence",
                "rrule" to (rule ?: "null"),
                "organizer" to (organizer ?: "null"),
                "attendees" to attendees.joinToString(",", "[", "]"),
                "partstat" to quoted(partstat),
                "is_recurring" to "${weekly != null}",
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
        today: LocalDate,
        zone: ZoneId,
    ): List<Item> {
        fun at(
            days: Long,
            time: String,
            zoneOf: ZoneId = zone,
        ) = ZonedDateTime.of(today.plusDays(days), LocalTime.parse(time), zoneOf)

        val meetLink = "https://meet.google.com/abc-defg-hij"
        return listOf(
            Item(
                STANDUP,
                WORK,
                "Stand-up",
                at(0, "09:30"),
                at(0, "09:45"),
                location = meetLink,
                description = "Quick sync. $meetLink",
                weekly = today.dayOfWeek,
                organizer = OLGA,
                attendees = listOf(me("accepted"), ada("accepted")),
                partstat = "accepted",
                reminder = 10,
            ),
            Item(
                LUNCH,
                PERSONAL,
                "Lunch with Lena",
                at(0, "12:30"),
                at(0, "13:30"),
                location = "Café Kaffeeklatsch, Aachen",
            ),
            Item(
                DENTIST,
                PERSONAL,
                "Dentist",
                at(0, "15:30"),
                at(0, "16:30"),
                location = "Dr. Meyer, Theaterstraße 12",
                reminder = 60,
            ),
            Item(RETRO, WORK, "Sprint retro", at(-1, "16:00"), at(-1, "17:00"), organizer = OLGA),
            Item(
                NIGHT_TRAIN,
                PERSONAL,
                "Night train to Vienna",
                at(1, "22:30"),
                at(2, "02:00"),
                location = "Aachen Hbf",
            ),
            Item(
                DESIGN_REVIEW,
                WORK,
                "Design review",
                at(2, "14:00"),
                at(2, "15:00"),
                location = "Room 4",
                description = "Walk through the new calendar screens.",
                organizer = OLGA,
                sequence = 1,
                attendees = listOf(me("needs-action"), ada("accepted"), ben("tentative")),
                partstat = "needs-action",
            ),
            Item(CONFERENCE, WORK, "Rail conference", day = today.plusDays(3), days = 3, location = "Cologne"),
            Item(
                PLANNING,
                WORK,
                "Planning",
                at(1, "11:00"),
                at(1, "12:00"),
                organizer = OLGA,
                attendees = listOf(me("tentative"), olga),
                partstat = "tentative",
            ),
            Item(
                GAMES_NIGHT,
                PERSONAL,
                "Board games night",
                at(4, "19:00"),
                at(4, "22:00"),
                organizer = OLGA,
                attendees = listOf(me("declined"), olga),
                partstat = "declined",
            ),
            Item(FOCUS, WORK, "Focus time", at(1, "13:00"), at(1, "15:00"), transparency = "transparent"),
            Item(
                LISBON_CALL,
                WORK,
                "Call with the Lisbon team",
                at(2, "16:00", ZoneId.of("Europe/Lisbon")),
                at(2, "16:30", ZoneId.of("Europe/Lisbon")),
                location = meetLink,
            ),
            Item(WINTER_BREAK, HOLIDAYS, "Winter break", day = today.plusDays(5), readOnly = true),
            Item(
                CANCELLED_WORKSHOP,
                WORK,
                "Workshop",
                at(1, "10:00"),
                at(1, "11:30"),
                status = "cancelled",
                organizer = OLGA,
                attendees = listOf(me("accepted"), olga),
                partstat = "accepted",
            ),
            Item(UNSAVED, PERSONAL, "Team lunch", at(1, "12:00"), at(1, "13:00"), pending = true),
            Item(
                CLIMBING,
                PERSONAL,
                "Climbing session",
                at(3, "18:00"),
                at(3, "20:00"),
                location = "Climbing hall",
                syncError = "Your last change to this event was replaced by the server's own version.",
            ),
            Item(BIRTHDAY_DINNER, FAMILY, "Birthday dinner", at(6, "19:30"), at(6, "22:00"), location = "Home"),
        )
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
                .flatMap { item -> item.shifts.map { item to it } }
                .filter { (item, shift) -> item.begin(shift) < to && item.finish(shift) > from }
                .sortedBy { (item, shift) -> item.begin(shift) }
                .joinToString(",") { (item, shift) -> item.json(shift) }
        return """{"events":[$events],"truncated":false}"""
    }

    fun routes(
        today: LocalDate,
        zone: ZoneId,
    ): Map<String, String> =
        buildMap {
            val items = items(today, zone)
            put("GET /api/calendars", "[${calendars.joinToString(",") { it.json }}]")
            val created = calendars.first().json
            put("POST /api/calendars", created)
            for (calendar in calendars) {
                put("PATCH /api/calendars/${calendar.id}", calendar.json)
                put("DELETE /api/calendars/${calendar.id}", "{}")
            }
            val current = YearMonth.from(today)
            for (offset in -MONTHS_AROUND..MONTHS_AROUND) {
                val month = current.plusMonths(offset.toLong())
                put("GET /api/calendar/events?month=$month", month(month, items))
            }
            put("POST /api/calendar/events", items.first { it.id == LUNCH }.json(0))
            for (item in items) {
                put("GET /api/calendar/events/${item.id}", item.json(0))
                put("PATCH /api/calendar/events/${item.id}", item.json(0))
                put("DELETE /api/calendar/events/${item.id}", "{}")
                for (shift in item.shifts) {
                    item.recurrenceId(shift)?.let {
                        put("GET /api/calendar/events/${item.id}?recurrence_id=$it", item.json(shift))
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
            val server = server(today)
            put("GET /api/dav-accounts", "[$server]")
            put("POST /api/dav-accounts", server)
            put("GET /api/dav-accounts/$SERVER", server)
            put("PATCH /api/dav-accounts/$SERVER", server)
            put("DELETE /api/dav-accounts/$SERVER", "{}")
            put("POST /api/dav-accounts/$SERVER/sync", """{"status":"sync_requested","dav_account_id":"$SERVER"}""")
        }

    /** The one calendar server, holding the calendars above and the address books of [ContactFixtures]. */
    private fun server(today: LocalDate): String {
        val polled = today.atStartOfDay().toInstant(ZoneOffset.UTC).atOffset(ZoneOffset.UTC)
        val collections =
            calendars.map { collection(it.id, "calendar", it.name, it.count) } +
                ContactFixtures.books.map { collection(it.id, "addressbook", it.name, it.count) }
        return """
            {"id":"$SERVER","name":"Nextcloud","discovery_url":"https://cloud.example.com/remote.php/dav/",
             "username":"alex","is_active":true,"state":"active","state_error":null,
             "last_polled_at":"${instantText.format(polled)}","collections":[${collections.joinToString(",")}],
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
