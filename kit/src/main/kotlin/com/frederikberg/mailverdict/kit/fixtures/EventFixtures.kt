package com.frederikberg.mailverdict.kit.fixtures

import java.security.MessageDigest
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
 * `GET /calendar/events` answers a span from the first of each of the 49 months around today, for three
 * months from there in the routes' zone (the longest span the List asks for; the client keeps what it
 * asked for); the request's own `end`, `tz` and `calendars` are not looked at. A write answers a canned
 * result and its body is what [FixtureInterceptor.recorded] keeps.
 *
 * [routes] with `pageEvents` adds the events the iPhone app draws its event page's pictures from: an
 * invitation to a monthly series tomorrow, a train journey of the person's own in two days, a weekly
 * dinner whose occurrence in five days was moved, declined, the answer not sent and the last change not
 * kept, and an all-day offsite in a week; and today's planning meeting is then one occurrence of a series
 * every three months, come in by mail, as on the iPhone's answering pictures.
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

    /** An invitation to a monthly series from Mira, tomorrow, not answered yet. */
    val BUDGET_REVIEW = id('e', 20)

    /** The person's own train journey, made from a mail, with two reminders and the booking's link. */
    val TRAIN = id('e', 21)

    /** One moved occurrence of Ben's weekly dinner: declined, the answer not sent, the last change not kept. */
    val FAMILY_DINNER = id('e', 22)

    /** A whole-day team offsite in a week, from Ada, not answered, at a venue one can be routed to. */
    val TEAM_OFFSITE = id('e', 23)

    /** The mails the page events came from. */
    val BUDGET_REVIEW_MAIL = id('m', 1)
    val TRAIN_MAIL = id('m', 2)
    val PLANNING_MAIL = id('m', 3)
    val OFFSITE_MAIL = id('m', 4)

    /** The three days full of all-day events ([allDayStackDay]). */
    val VACATION = id('e', 24)
    val NO_MEETINGS = id('e', 25)
    val STAND_IN = id('e', 26)
    val RECYCLING = id('e', 27)
    val FAREWELL = id('e', 28)
    val PAYDAY = id('e', 29)
    val PUBLIC_HOLIDAY = id('e', 30)
    val PICK_UP_BIKE = id('e', 31)

    /** What `GET /calendar/invitations/count` answers, as the iPhone's fixture server does. */
    const val OPEN_INVITATIONS = 4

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
        /** Minutes before the start. */
        val reminders: List<Int> = emptyList(),
        val transparency: String = "opaque",
        val url: String? = null,
        val sourceMessageId: String? = null,
        val isException: Boolean = false,
        val sequence: Int = 0,
        val ownReply: String? = null,
        /** The undecided invitation's overlaps, as the server works them out. */
        val overlaps: List<Item> = emptyList(),
        /** The occurrence's original start, when it was moved: what names it. */
        val recurrenceStart: Instant? = null,
    ) {
        val allDay: Boolean get() = day != null

        val begin: Instant get() = day?.atStartOfDay()?.toInstant(ZoneOffset.UTC) ?: start!!.toInstant()

        val finish: Instant
            get() = day?.plusDays(days.toLong())?.atStartOfDay()?.toInstant(ZoneOffset.UTC) ?: end!!.toInstant()

        /** An occurrence is named by its start in UTC (its original start, when it was moved), an all-day one by its day. */
        val recurrenceId: String?
            get() =
                when {
                    rrule == null -> null
                    allDay -> dayText.format(day!!)
                    else -> recurrenceText.format((recurrenceStart ?: begin).atOffset(ZoneOffset.UTC))
                }

        /** Whether the occurrence reminds at all: it has reminders and is neither cancelled nor declined. */
        private val reminds: Boolean get() = reminders.isNotEmpty() && status != "cancelled" && partstat != "declined"

        /** The server's recipe for a reminder's key: `mvr-` and 32 hex characters of SHA-256 over the event, occurrence and trigger. */
        private fun reminderKey(offset: Int): String {
            val digest =
                MessageDigest
                    .getInstance(
                        "SHA-256",
                    ).digest("$id|${recurrenceId ?: "-"}|o$offset".toByteArray())
            return "mvr-" + digest.joinToString("") { "%02x".format(it) }.take(32)
        }

        val overlapJson: String
            get() =
                fields(
                    "object_id" to quoted(id),
                    "recurrence_id" to quoted(recurrenceId),
                    "summary" to quoted(summary),
                    "start" to quoted(instantText.format(begin.atOffset(ZoneOffset.UTC))),
                    "end" to quoted(instantText.format(finish.atOffset(ZoneOffset.UTC))),
                    "calendar_id" to quoted(calendar),
                )

        val json: String
            get() {
                val zone = if (allDay) ZoneOffset.UTC else madeIn ?: start!!.zone
                val reminders =
                    reminders.joinToString(",", "[", "]") { minutes ->
                        val firesAt = recurrenceText.format(begin.minusSeconds(minutes * 60L).atOffset(ZoneOffset.UTC))
                        val name = if (reminds) "\"${reminderKey(-minutes)}@$firesAt\"" else "null"
                        val time =
                            if (reminds) {
                                quoted(
                                    instantText.format(begin.minusSeconds(minutes * 60L).atOffset(ZoneOffset.UTC)),
                                )
                            } else {
                                "null"
                            }
                        """{"offset_minutes":-$minutes,"id":$name,"fires_at":$time}"""
                    }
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
                    "sequence" to "$sequence",
                    "rrule" to quoted(rrule),
                    "organizer" to (organizer ?: "null"),
                    "attendees" to attendees.joinToString(",", "[", "]"),
                    "partstat" to quoted(partstat),
                    "is_recurring" to "${rrule != null}",
                    "is_exception" to "$isException",
                    "pending" to "$pending",
                    "sync_error" to quoted(syncError),
                    "own_reply" to (ownReply ?: "null"),
                    "source_message_id" to quoted(sourceMessageId),
                    "read_only" to "$readOnly",
                    "reminders" to reminders,
                    "transparency" to quoted(transparency),
                    "url" to quoted(url),
                    "reminds" to "$reminds",
                    "overlaps" to
                        if (partstat == "needs-action" || partstat == "tentative") {
                            overlaps.joinToString(",", "[", "]") { it.overlapJson }
                        } else {
                            "null"
                        },
                )
            }
    }

    /**
     * How many days after [today] the first of the three days full of all-day events is: the third day of the week
     * after next in a week starting on [weekStart], so the three share one week, as on the iPhone. The days hold 2, 4
     * and 6 all-day events there: a vacation over all three, a stand-in over the last two, an invitation not
     * answered, a monthly payday, a holiday of a read-only calendar, a to-do, and a birthday, which the phone draws
     * from its contacts (a test adds it with `CalendarStore.setBirthdays`).
     */
    fun allDayStackDay(
        today: LocalDate,
        weekStart: DayOfWeek,
    ): Long {
        val toNextWeek = (weekStart.value - today.dayOfWeek.value + 7) % 7
        return (if (toNextWeek == 0) 7L else toNextWeek.toLong()) + 7 + 2
    }

    private fun allDayStack(
        today: LocalDate,
        weekStart: DayOfWeek,
    ): List<Item> {
        val first = today.plusDays(allDayStackDay(today, weekStart))
        val payday = first.plusDays(2)
        return listOf(
            Item(VACATION, PERSONAL, "Vacation", day = first, days = 3),
            Item(NO_MEETINGS, WORK, "No meetings", day = first),
            Item(STAND_IN, WORK, "Stand-in for Mira", day = first.plusDays(1), days = 2),
            Item(RECYCLING, PERSONAL, "Recycling pickup", day = first.plusDays(1)),
            Item(
                FAREWELL,
                WORK,
                "Ada's farewell",
                day = first.plusDays(1),
                organizer = ada,
                attendees = listOf(guest("alex@example.com", "Alex Example", "needs-action")),
                partstat = "needs-action",
            ),
            Item(PAYDAY, PERSONAL, "Payday", day = payday, rrule = "FREQ=MONTHLY"),
            Item(PUBLIC_HOLIDAY, SHARED, "Public holiday", day = first.plusDays(2), readOnly = true),
            Item(PICK_UP_BIKE, TODOS, "Pick up the bike", day = first.plusDays(2), transparency = "transparent"),
        )
    }

    private fun items(
        now: Instant,
        zone: ZoneId,
        pageEvents: Boolean,
        allDayStack: DayOfWeek? = null,
    ): List<Item> {
        val minute = now.truncatedTo(ChronoUnit.MINUTES).atZone(zone)
        val today = minute.toLocalDate()

        fun at(
            days: Long,
            time: String,
        ) = ZonedDateTime.of(today.plusDays(days), LocalTime.parse(time), zone)

        fun weekday(days: Long) = today.plusDays(days).dayOfWeek !in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

        // On today's weekday, so today always has an evening still to come.
        fun boulderingDay(days: Long) = Math.floorMod(days, 7L) == 0L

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
                rrule = "FREQ=WEEKLY;BYDAY=${today.dayOfWeek.name.take(2)}",
            )
        }
        val running = minute.minusMinutes(32)
        val next = minute.plusMinutes(58)
        val planning = minute.plusMinutes(88)
        val edge = today.plusMonths(MONTHS_AROUND.toLong())
        val dentist =
            Item(
                DENTIST,
                PERSONAL,
                "Dentist",
                next,
                next.plusMinutes(45),
                location = "Praxis Dr. Weber, Theaterstr. 12",
                reminders = listOf(30),
            )
        return (-7L..60L).filter(::weekday).map(standup) +
            (-7L..60L).filter(::boulderingDay).map(bouldering) +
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
                    reminders = listOf(15),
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
                dentist,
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
                    overlaps = listOf(dentist),
                    rrule = if (pageEvents) "FREQ=MONTHLY;INTERVAL=3" else null,
                    sourceMessageId = if (pageEvents) PLANNING_MAIL else null,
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
                    madeIn = otherZone(at(3, "16:00")),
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
                    "Book train to Utrecht",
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
                    reminders = listOf(7 * 1440),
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
            } +
            (if (pageEvents) pageEvents(today, ::at) else emptyList()) +
            (allDayStack?.let { allDayStack(today, it) } ?: emptyList())
    }

    /**
     * A zone other than the phone's for the event made elsewhere: Lisbon, or New York on a phone whose zone has
     * Lisbon's offset then, so its page always has a second time.
     */
    private fun otherZone(at: ZonedDateTime): ZoneId {
        val lisbon = ZoneId.of("Europe/Lisbon")
        val instant = at.toInstant()
        val sameOffset = lisbon.rules.getOffset(instant) == at.zone.rules.getOffset(instant)
        return if (sameOffset) ZoneId.of("America/New_York") else lisbon
    }

    private fun pageEvents(
        today: LocalDate,
        at: (Long, String) -> ZonedDateTime,
    ): List<Item> {
        val budget = at(1, "15:30")
        val dinner = at(5, "19:00")
        return listOf(
            Item(
                TEAM_OFFSITE,
                WORK,
                "Team offsite",
                day = today.plusDays(7),
                location = "Haus Overbach, Jülich",
                organizer = ada,
                attendees =
                    listOf(
                        guest("ada@example.org", "Ada Lovelace", "accepted"),
                        guest("alex@example.com", "Alex Example", "needs-action"),
                    ),
                partstat = "needs-action",
                sourceMessageId = OFFSITE_MAIL,
            ),
            Item(
                BUDGET_REVIEW,
                WORK,
                "Budget review",
                budget,
                budget.plusHours(1),
                location = "Room Kopenhagen, 3rd floor",
                description = "Numbers for Q1 first, then hiring.\nJoin: https://meet.google.com/abc-defg-hij",
                rrule = "FREQ=MONTHLY;BYMONTHDAY=${today.plusDays(1).dayOfMonth}",
                organizer = mira,
                attendees =
                    listOf(
                        guest("mira.klein@example.com", "Mira Klein", "accepted"),
                        guest("alex@example.com", "Alex Example", "needs-action"),
                        guest("ben@example.com", "Ben Fischer", "needs-action"),
                        guest("ada@example.org", "Ada Lovelace", "needs-action"),
                    ),
                partstat = "needs-action",
                sequence = 2,
                sourceMessageId = BUDGET_REVIEW_MAIL,
            ),
            Item(
                TRAIN,
                PERSONAL,
                "Aachen Hbf → Utrecht Centraal",
                at(2, "08:12"),
                at(2, "10:47"),
                location = "Aachen Hbf\nBahnhofplatz 2a, 52064 Aachen",
                description = "Seat 54, coach 7. Change in Venlo, 9 minutes. Service: +49 30 2970",
                reminders = listOf(60, 1440),
                url = "https://www.ns.nl/en/journeyplanner",
                sourceMessageId = TRAIN_MAIL,
            ),
            Item(
                FAMILY_DINNER,
                PERSONAL,
                "Family dinner",
                dinner,
                dinner.plusHours(2),
                location = "Pontstraße 40, Aachen",
                rrule = "FREQ=WEEKLY",
                organizer = ben,
                attendees =
                    listOf(
                        guest("ben@example.com", "Ben Fischer", "accepted"),
                        guest("alex@example.com", "Alex Example", "declined"),
                    ),
                partstat = "declined",
                isException = true,
                sequence = 3,
                syncError = "The calendar server kept its own version.",
                ownReply =
                    """{"partstat":"declined","outbox_id":"${id('o', 1)}","outbox_status":"dead",""" +
                        """"error":"Connection refused","updated_at":"${instantText.format(dinner.minusDays(5))}"}""",
                recurrenceStart = at(5, "18:00").toInstant(),
            ),
        )
    }

    /** The events of the three months from [month], from midnight to midnight in [zone]. */
    private fun span(
        month: YearMonth,
        zone: ZoneId,
        items: List<Item>,
    ): String {
        val from = month.atDay(1).atStartOfDay(zone).toInstant()
        val to =
            month
                .plusMonths(SPAN_MONTHS)
                .atDay(1)
                .atStartOfDay(zone)
                .toInstant()
        val events =
            items
                .filter { it.begin < to && it.finish > from }
                .sortedBy { it.begin }
                .joinToString(",") { it.json }
        return """{"events":[$events],"truncated":false}"""
    }

    /** An answer owed that the person set aside, and one from mail marked as spam: listed, never counted. */
    val VENDOR_DEMO = id('e', 0x31)
    val ALL_HANDS = id('e', 0x32)
    val WEBINAR = id('e', 0x33)

    /** Another invitation of Mira's, a held change of Ada's, and the mails of the change and of an invitation in no calendar. */
    val HOUSEWARMING = id('e', 0x34)
    val OFFSITE_KICKOFF = id('e', 0x35)
    val KICKOFF_MAIL = id('m', 0x31)
    val BOOK_CLUB_MAIL = id('m', 0x32)

    /**
     * `GET /calendar/invitations` as the iPhone's fixture server answers it: two answers owed (today's planning,
     * a series overlapping the Dentist, and a housewarming), a change by the organizer, an invitation forwarded
     * into no calendar; two set aside and one from mail marked as spam, which are not counted, so the count is
     * [OPEN_INVITATIONS], the line's.
     */
    private fun invitations(
        now: Instant,
        zone: ZoneId,
        items: List<Item>,
    ): String {
        val today = now.truncatedTo(ChronoUnit.MINUTES).atZone(zone).toLocalDate()

        fun at(
            days: Long,
            time: String,
        ) = quoted(instantText.format(ZonedDateTime.of(today.plusDays(days), LocalTime.parse(time), zone)))
        val planning = items.first { it.id == PLANNING }
        val dentist = items.first { it.id == DENTIST }

        fun item(
            key: String,
            kind: String,
            summary: String,
            start: String,
            end: String,
            vararg extra: Pair<String, String>,
        ): String {
            val values =
                linkedMapOf(
                    "item" to quoted(key),
                    "kind" to quoted(kind),
                    "status" to "null",
                    "message_id" to "null",
                    "method" to "null",
                    "uid" to quoted("${key.substringAfterLast(':')}@example.com"),
                    "summary" to quoted(summary),
                    "start" to start,
                    "end" to end,
                    "all_day" to "false",
                    "old_start" to "null",
                    "old_end" to "null",
                    "organizer" to mira,
                    "from_addr" to "null",
                    "object_id" to "null",
                    "recurrence_id" to "null",
                    "calendar_id" to "null",
                    "rrule" to "null",
                    "error" to "null",
                    "overlaps" to "[]",
                    "set_aside" to "false",
                    "from_spam" to "false",
                )
            values.putAll(extra)
            return fields(*values.toList().toTypedArray())
        }

        fun answer(
            id: String,
            summary: String,
            start: String,
            end: String,
            calendar: String,
            vararg extra: Pair<String, String>,
        ) = item(
            "event:$id",
            "needs_answer",
            summary,
            start,
            end,
            "object_id" to quoted(id),
            "calendar_id" to quoted(calendar),
            *extra,
        )
        val mail = "mail:${Fixtures.PRIVATE_ACCOUNT}:INBOX"
        val list =
            listOf(
                answer(
                    PLANNING,
                    "Quarterly planning Q1",
                    quoted(instantText.format(planning.begin.atZone(zone))),
                    quoted(instantText.format(planning.finish.atZone(zone))),
                    WORK,
                    "rrule" to quoted("FREQ=MONTHLY;INTERVAL=3"),
                    "overlaps" to "[${dentist.overlapJson}]",
                ),
                answer(HOUSEWARMING, "Mira's housewarming", at(17, "19:00"), at(17, "23:00"), PERSONAL),
                item(
                    "$mail:4711",
                    "pending_review",
                    "Offsite kick-off",
                    at(21, "10:00"),
                    at(21, "12:00"),
                    "status" to quoted("pending_review"),
                    "message_id" to quoted(KICKOFF_MAIL),
                    "method" to quoted("REQUEST"),
                    "old_start" to at(20, "09:00"),
                    "old_end" to at(20, "11:00"),
                    "organizer" to ada,
                    "from_addr" to quoted("ada@example.org"),
                    "object_id" to quoted(OFFSITE_KICKOFF),
                    "calendar_id" to quoted(WORK),
                ),
                item(
                    "$mail:4712",
                    "unfiled",
                    "Book club: January",
                    at(30, "19:30"),
                    at(30, "21:00"),
                    "status" to quoted("unlinked"),
                    "message_id" to quoted(BOOK_CLUB_MAIL),
                    "method" to quoted("REQUEST"),
                    "organizer" to organizer("clara.neumann@example.com", "Clara Neumann"),
                    "from_addr" to quoted("ben@example.com"),
                ),
                answer(
                    VENDOR_DEMO,
                    "Vendor demo",
                    at(6, "11:00"),
                    at(6, "12:00"),
                    WORK,
                    "organizer" to organizer("sales@vendor.example.net", "Vendor sales"),
                    "set_aside" to "true",
                ),
                answer(
                    ALL_HANDS,
                    "All-hands",
                    at(9, "16:00"),
                    at(9, "17:00"),
                    WORK,
                    "organizer" to organizer("office@example.com", "Office"),
                    "rrule" to quoted("FREQ=MONTHLY;BYDAY=1FR"),
                    "set_aside" to "true",
                ),
                answer(
                    WEBINAR,
                    "Exclusive webinar: grow your reach",
                    at(3, "18:00"),
                    at(3, "19:00"),
                    PERSONAL,
                    "organizer" to """{"email":"promo@example.net","cn":null}""",
                    "from_spam" to "true",
                ),
            )
        return """{"items":[${list.joinToString(",")}],"count":$OPEN_INVITATIONS}"""
    }

    /**
     * The routes with the story placed around [now], its days and times read in [zone]; [pageEvents] adds the event
     * page's own, [allDayStack] the three days full of all-day events in a week starting on that day.
     */
    fun routes(
        now: Instant,
        zone: ZoneId,
        pageEvents: Boolean = false,
        allDayStack: DayOfWeek? = null,
    ): Map<String, String> =
        buildMap {
            val items = items(now, zone, pageEvents, allDayStack)
            put("GET /api/calendars", "[${calendars.joinToString(",") { it.json }}]")
            put("POST /api/calendars", calendars.first().json)
            for (calendar in calendars) {
                put("PATCH /api/calendars/${calendar.id}", calendar.json)
                put("DELETE /api/calendars/${calendar.id}", "{}")
            }
            val current = YearMonth.from(now.atZone(zone))
            for (offset in -MONTHS_AROUND..MONTHS_AROUND) {
                val month = current.plusMonths(offset.toLong())
                put("GET /api/calendar/events?start=${month.atDay(1)}", span(month, zone, items))
            }
            put("POST /api/calendar/events", items.first { it.id == DENTIST }.json)
            put("GET /api/calendar/invitations/count", """{"count":$OPEN_INVITATIONS}""")
            put("GET /api/calendar/invitations", invitations(now, zone, items))
            put("POST /api/calendar/invitations/set-aside", """{"count":${OPEN_INVITATIONS - 1}}""")
            // The person's new-event settings, as the iPhone's fixtures hold them.
            put(
                "GET /api/settings/calendar",
                """{"default_event_duration_minutes":30,"default_calendar_id":"$PERSONAL",""" +
                    """"default_reminder_minutes":15}""",
            )
            for ((id, occurrences) in items.groupBy { it.id }) {
                val page = (occurrences.firstOrNull { it.rrule == null } ?: occurrences.first()).json
                put("GET /api/calendar/events/$id", page)
                put("PATCH /api/calendar/events/$id", page)
                put("POST /api/calendar/events/$id/respond", page)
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

    private const val SPAN_MONTHS = 3L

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
             "username":"$username","is_active":true,"state":"active","state_error":null,"state_problem":null,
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
