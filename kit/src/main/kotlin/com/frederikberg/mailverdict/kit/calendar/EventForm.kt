package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.EventAttendeeIn
import com.frederikberg.mailverdict.contract.EventCreateRequest
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.EventReminder
import com.frederikberg.mailverdict.kit.format.MailFormat
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

/** A day written as `yyyy-MM-dd`, the form a draft keeps it in. */
object LocalDateText : KSerializer<LocalDate> {
    override val descriptor = PrimitiveSerialDescriptor("LocalDateText", PrimitiveKind.STRING)

    override fun serialize(
        encoder: Encoder,
        value: LocalDate,
    ) = encoder.encodeString(value.toString())

    override fun deserialize(decoder: Decoder): LocalDate = LocalDate.parse(decoder.decodeString())
}

/**
 * What the event form shows and edits, in the phone's zone: the title, all-day or the start and end
 * times, the repeat rule, the calendar, the place, the guests, the reminders, Busy or Free and the notes.
 * It is also what a draft of a new event keeps whole, so every field is plain data that survives the app
 * being closed. The rules and their cases are the iPhone kit's (`MVEventForm`).
 */
@Serializable
data class EventForm(
    val title: String = "",
    @SerialName("all_day") val allDay: Boolean = true,
    @Serializable(with = LocalDateText::class) @SerialName("start_day") val startDay: LocalDate,
    /** Minutes after midnight; kept while the event is all-day, so switching back restores it. */
    @SerialName("start_minute") val startMinute: Int = 9 * 60,
    /** The day the end falls on: for a timed event the day of its (exclusive) end time, for an all-day event its last day. */
    @Serializable(with = LocalDateText::class) @SerialName("end_day") val endDay: LocalDate = startDay,
    @SerialName("end_minute") val endMinute: Int = 10 * 60,
    /** The rule as stored, without `RRULE:`; null when the event does not repeat. A rule the form cannot show is kept as stored. */
    val rrule: String? = null,
    @SerialName("calendar_id") val calendarId: String? = null,
    val place: String = "",
    val guests: List<Guest> = emptyList(),
    /** As the server stores them: minutes from the start (negative before it), or a moment another client set. */
    val reminders: List<EventReminder> = emptyList(),
    /** Shown as Free: the event does not block time. */
    val free: Boolean = false,
    val notes: String = "",
) {
    /** A guest named on the event: an address, and the name it was picked with. */
    @Serializable
    data class Guest(
        val email: String,
        val name: String? = null,
    ) {
        val id: String get() = email.lowercase()

        /** The name when there is one, else the address. */
        val shown: String get() = name?.trim()?.ifEmpty { null } ?: email
    }

    /** The parts of the form, each changed and kept in an edit's draft as a whole. */
    enum class Field(
        /** The field in a sentence: "the time", "the reminders". */
        val spoken: String,
    ) {
        Title("the title"),
        When("the time"),
        RepeatRule("repeat"),
        Calendar("the calendar"),
        Place("the place"),
        Guests("the guests"),
        Reminders("the reminders"),
        ShowAs("Busy or Free"),
        Notes("the notes"),
    }

    val start: LocalDateTime get() = wall(startDay, startMinute)
    val end: LocalDateTime get() = wall(endDay, endMinute)

    /** The length in minutes of a timed event, by the wall clock. */
    val lengthMinutes: Int get() = ChronoUnit.MINUTES.between(start, end).toInt()

    /** "Ends before it starts": refused in its field rather than saved. */
    val endsBeforeStart: Boolean get() = if (allDay) endDay < startDay else !end.isAfter(start)

    /** A new start moves the end with it, so the event keeps its length. */
    fun withStart(
        day: LocalDate,
        minute: Int,
    ): EventForm {
        if (allDay) {
            val days = ChronoUnit.DAYS.between(startDay, endDay)
            return copy(startDay = day, startMinute = minute, endDay = day.plusDays(maxOf(0, days)))
        }
        val end = wall(day, minute + maxOf(lengthMinutes, 0))
        return copy(
            startDay = day,
            startMinute = minute,
            endDay = end.toLocalDate(),
            endMinute = end.hour * 60 + end.minute,
        )
    }

    fun withEnd(
        day: LocalDate,
        minute: Int,
    ): EventForm = copy(endDay = day, endMinute = minute)

    /** Switching all-day keeps the times for switching back; a timed event that ends at midnight covers only the days before it. */
    fun withAllDay(on: Boolean): EventForm {
        if (on == allDay) return this
        if (on) {
            var last = endDay
            if (endMinute == 0 && last > startDay) last = last.minusDays(1)
            if (last < startDay) last = startDay
            return copy(allDay = true, endDay = last)
        }
        val end = wall(startDay, startMinute + 60)
        return if (endDay <= startDay || end.toLocalDate() > endDay) {
            copy(allDay = false, endDay = end.toLocalDate(), endMinute = end.hour * 60 + end.minute)
        } else {
            copy(allDay = false)
        }
    }

    /** What the Repeat row says: "Never", or the rule's sentence. */
    fun repeatText(zone: ZoneId): String {
        val rule = rrule?.takeIf { it.isNotEmpty() } ?: return "Never"
        val (at, inZone) =
            if (allDay) {
                CalendarTimeRules.utcMidnight(startDay) to ZoneOffset.UTC
            } else {
                start.atZone(zone).toInstant() to
                    zone
            }
        return RecurrenceSentence.describe(rule, at, inZone) ?: "Custom"
    }

    /** A stored rule the form cannot show part of: kept until another is picked. */
    fun keepsUnknownRule(zone: ZoneId): Boolean {
        val rule = rrule?.takeIf { it.isNotEmpty() } ?: return false
        return RepeatRule.parse(rule, zone) == null
    }

    /** Why Save cannot be pressed, said beside it; null when it can. */
    fun saveBlockReason(calendar: com.frederikberg.mailverdict.contract.CalendarResponse?): String? {
        if (trimmedTitle.isEmpty()) return "Add a title"
        if (calendarId == null || calendar == null) return "Pick a calendar"
        if (calendar.readOnly) return "This calendar is read-only"
        if (endsBeforeStart) return "Ends before it starts"
        return null
    }

    /** The times as a create sends them: a timed event as its wall clock in [zone] with the zone's name, an all-day event as UTC days. */
    fun createTimes(zone: ZoneId): CalendarTimeRules.WireTimes =
        if (allDay) CalendarTimeRules.allDay(startDay, endDay) else CalendarTimeRules.createTimed(start, end, zone)

    /** The times as an edit sends them: instants, which the server writes in the zone the event already has. */
    fun editTimes(zone: ZoneId): CalendarTimeRules.WireTimes =
        if (allDay) CalendarTimeRules.allDay(startDay, endDay) else CalendarTimeRules.editTimed(start, end, zone)

    val trimmedTitle: String get() = title.trim()

    private val trimmedPlace: String get() = place.trim()

    /**
     * A new event's request. [uid] is made on the phone, so sending it twice creates one event. [notify] is
     * sent as given: false whenever the person was not asked about mail.
     */
    fun createRequest(
        zone: ZoneId,
        uid: String,
        notify: Boolean,
        sourceMessageId: String? = null,
    ): EventCreateRequest? {
        val calendarId = calendarId ?: return null
        if (trimmedTitle.isEmpty()) return null
        val times = createTimes(zone)
        return EventCreateRequest(
            calendarId = calendarId,
            summary = trimmedTitle,
            dtstart = times.dtstart,
            dtend = times.dtend,
            uid = uid,
            tz = times.tz,
            allDay = allDay,
            location = trimmedPlace.ifEmpty { null },
            description = notes.ifEmpty { null },
            rrule = rrule?.ifEmpty { null },
            attendees = guests.takeIf { it.isNotEmpty() }?.map { EventAttendeeIn(it.email, it.name) },
            reminders = reminders.takeIf { it.isNotEmpty() },
            transparency = if (free) "transparent" else null,
            sourceMessageId = sourceMessageId,
            notify = notify,
        )
    }

    /** The fields that differ from [base]. */
    fun changedFields(base: EventForm): Set<Field> =
        buildSet {
            if (trimmedTitle != base.trimmedTitle) add(Field.Title)
            if (!sameWhen(base)) add(Field.When)
            if (rrule.orEmpty() != base.rrule.orEmpty()) add(Field.RepeatRule)
            if (calendarId != base.calendarId) add(Field.Calendar)
            if (trimmedPlace != base.trimmedPlace) add(Field.Place)
            if (guests.map { it.id }.toSet() != base.guests.map { it.id }.toSet()) add(Field.Guests)
            if (reminders != base.reminders) add(Field.Reminders)
            if (free != base.free) add(Field.ShowAs)
            if (notes != base.notes) add(Field.Notes)
        }

    private fun sameWhen(other: EventForm): Boolean {
        if (allDay != other.allDay || startDay != other.startDay || endDay != other.endDay) return false
        return allDay || (startMinute == other.startMinute && endMinute == other.endMinute)
    }

    /** Whether anything differs from [base] that the person would lose by closing the form. */
    fun differs(base: EventForm): Boolean = changedFields(base).isNotEmpty()

    /** The fields the person changed in an edit, each whole: what an edit's draft keeps. */
    @Serializable
    data class Changes(
        val title: String? = null,
        @SerialName("when") val time: Time? = null,
        @SerialName("repeat_rule") val repeatRule: RuleValue? = null,
        @SerialName("calendar_id") val calendarId: String? = null,
        val place: String? = null,
        val guests: List<Guest>? = null,
        val reminders: List<EventReminder>? = null,
        val free: Boolean? = null,
        val notes: String? = null,
    ) {
        @Serializable
        data class Time(
            @SerialName("all_day") val allDay: Boolean,
            @Serializable(with = LocalDateText::class) @SerialName("start_day") val startDay: LocalDate,
            @SerialName("start_minute") val startMinute: Int,
            @Serializable(with = LocalDateText::class) @SerialName("end_day") val endDay: LocalDate,
            @SerialName("end_minute") val endMinute: Int,
        )

        /** A repeat rule set, or taken away (null inside). */
        @Serializable
        data class RuleValue(
            val rrule: String?,
        )

        val isEmpty: Boolean get() = this == Changes()
    }

    fun changes(base: EventForm): Changes {
        val fields = changedFields(base)
        return Changes(
            title = title.takeIf { Field.Title in fields },
            time = Changes.Time(allDay, startDay, startMinute, endDay, endMinute).takeIf { Field.When in fields },
            repeatRule = Changes.RuleValue(rrule).takeIf { Field.RepeatRule in fields },
            calendarId = calendarId.takeIf { Field.Calendar in fields },
            place = place.takeIf { Field.Place in fields },
            guests = guests.takeIf { Field.Guests in fields },
            reminders = reminders.takeIf { Field.Reminders in fields },
            free = free.takeIf { Field.ShowAs in fields },
            notes = notes.takeIf { Field.Notes in fields },
        )
    }

    /** This form with [changes] laid over it: a field changed in the draft takes the draft's value whole; nothing is merged inside a field. */
    fun applying(changes: Changes): EventForm {
        var form = this
        changes.title?.let { form = form.copy(title = it) }
        changes.time?.let {
            form =
                form.copy(
                    allDay = it.allDay,
                    startDay = it.startDay,
                    startMinute = it.startMinute,
                    endDay = it.endDay,
                    endMinute = it.endMinute,
                )
        }
        changes.repeatRule?.let { form = form.copy(rrule = it.rrule) }
        changes.calendarId?.let { form = form.copy(calendarId = it) }
        changes.place?.let { form = form.copy(place = it) }
        changes.guests?.let { form = form.copy(guests = it) }
        changes.reminders?.let { form = form.copy(reminders = it) }
        changes.free?.let { form = form.copy(free = it) }
        changes.notes?.let { form = form.copy(notes = it) }
        return form
    }

    /**
     * A short, stable digest of every field the form shows: an edit's draft keeps the one of the event as it
     * was when the draft began, so reopening can tell whether the event changed since. Stable across launches
     * (FNV-1a over a fixed text), never a security measure.
     */
    val fingerprint: String
        get() {
            val text =
                listOf(
                    trimmedTitle,
                    allDay.toString(),
                    startDay.toString(),
                    (if (allDay) 0 else startMinute).toString(),
                    endDay.toString(),
                    (if (allDay) 0 else endMinute).toString(),
                    rrule.orEmpty(),
                    calendarId.orEmpty(),
                    trimmedPlace,
                    guests.map { it.id }.sorted().joinToString(","),
                    reminders.joinToString(",") { "${it.offsetMinutes}|${it.at}" },
                    free.toString(),
                    notes,
                ).joinToString("\u0000")
            var hash = -0x340d631b7bdddcdbL
            for (byte in text.toByteArray()) {
                hash = hash xor (byte.toLong() and 0xff)
                hash *= 0x100000001b3L
            }
            return java.lang.Long.toUnsignedString(hash, 16)
        }

    companion object {
        /** The fields of a change that are only the person's own: no guest sees them, so saving them mails nobody and asks nothing. */
        val ownSideFields: Set<Field> = setOf(Field.Reminders, Field.ShowAs, Field.Calendar)

        /** The fields that belong to every event of a series at once. */
        val wholeSeriesFields: Set<Field> = setOf(Field.RepeatRule, Field.Guests, Field.Calendar)

        /** The minute steps a time picker takes: five for a time on a five-minute step, one for a time someone set off it (08:12 stays exactly as it is). */
        fun minuteStep(minute: Int): Int = if (minute % 5 == 0) 5 else 1

        /** [minutes] after midnight of [day], running into the next days past 24 hours. */
        fun wall(
            day: LocalDate,
            minutes: Int,
        ): LocalDateTime = day.atStartOfDay().plusMinutes(minutes.toLong())

        /** A reminder as the form keeps it: its offset or its moment, never the server's name for one firing. */
        fun reminder(stored: EventReminder): EventReminder =
            if (stored.offsetMinutes !=
                null
            ) {
                EventReminder(offsetMinutes = stored.offsetMinutes)
            } else {
                EventReminder(at = stored.at)
            }

        /** The event as it reads on this phone: times in [zone], all-day days as the server names them (UTC days, the last one inclusive). */
        fun of(
            event: EventInstanceOut,
            zone: ZoneId,
            ownAddress: String? = null,
        ): EventForm {
            val startInstant = MailFormat.parseInstant(event.dtstart) ?: java.time.Instant.EPOCH
            val endInstant = maxOf(startInstant, MailFormat.parseInstant(event.dtend) ?: startInstant)
            val start = CalendarTimeRules.wallClock(startInstant, zone)
            val end = CalendarTimeRules.wallClock(endInstant, zone)
            var form =
                EventForm(
                    title = event.summary,
                    allDay = event.allDay,
                    startDay = start.toLocalDate(),
                    startMinute = start.hour * 60 + start.minute,
                    endDay = end.toLocalDate(),
                    endMinute = end.hour * 60 + end.minute,
                    rrule = event.rrule?.ifEmpty { null },
                    calendarId = event.calendarId,
                    place = event.location.orEmpty(),
                    guests = guests(event, ownAddress),
                    reminders = event.reminders.map(::reminder),
                    free = event.transparency == "transparent",
                    notes = event.description.orEmpty(),
                )
            if (event.allDay) {
                val (first, last) = CalendarTimeRules.allDayDays(startInstant, endInstant)
                form = form.copy(startDay = first, endDay = last, startMinute = 9 * 60, endMinute = 10 * 60)
            }
            return form
        }

        /** The guests of [event] other than the person and the organizer: who a change would tell. */
        fun guests(
            event: EventInstanceOut,
            ownAddress: String?,
        ): List<Guest> {
            val organizer = event.organizer?.email?.lowercase()
            return event.attendees
                .filter { it.email.lowercase() != ownAddress && it.email.lowercase() != organizer }
                .map { Guest(it.email, it.cn) }
        }
    }
}

/** "a, b and c". */
fun spokenList(items: List<String>): String =
    when (items.size) {
        0 -> ""
        1 -> items.first()
        else -> items.dropLast(1).joinToString(", ") + " and " + items.last()
    }
