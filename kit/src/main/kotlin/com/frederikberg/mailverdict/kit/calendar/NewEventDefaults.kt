package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.EventReminder
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.time.LocalDate

/** The person's settings a new event starts from, as `GET /settings/calendar` answers them. */
@Serializable
data class NewEventSettings(
    @SerialName("default_event_duration_minutes") val defaultEventDurationMinutes: Int,
    @SerialName("default_calendar_id") val defaultCalendarId: String? = null,
) {
    companion object {
        /** The two keys a new event needs, from the settings category as it reads; null when the length is missing. */
        fun of(settings: JsonObject): NewEventSettings? {
            val length = (settings["default_event_duration_minutes"] as? JsonPrimitive)?.intOrNull ?: return null
            val calendar = (settings["default_calendar_id"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            return NewEventSettings(length, calendar)
        }
    }
}

/**
 * The calendar a new event went to last on this phone, with the default calendar setting as it stood then: a
 * later change of that setting, here, on the web or on another phone, is the newer statement of where new
 * events go and outranks the pick.
 */
@Serializable
data class LastCalendar(
    val id: String,
    /** The setting's calendar when this one was picked; null when the setting was not known then. */
    @SerialName("default_when_picked") val defaultWhenPicked: String? = null,
)

/**
 * What a new event starts with when the person has not said otherwise, each shown before saving: the calendar
 * used last on this phone while the default calendar setting has not changed since, else the person's default
 * calendar, else the first writable one; the person's default length; for a timed event the calendar's own
 * default reminder, for an all-day event none. The iPhone kit's `MVNewEventDefaults`.
 */
data class NewEventDefaults(
    val writable: List<CalendarResponse>,
    val last: LastCalendar?,
    val settings: NewEventSettings?,
) {
    val lengthMinutes: Int get() = settings?.defaultEventDurationMinutes ?: UNREAD_LENGTH_MINUTES

    val calendar: CalendarResponse?
        get() =
            writable.firstOrNull { it.id == lastCalendarId }
                ?: writable.firstOrNull { it.id == settings?.defaultCalendarId }
                ?: writable.firstOrNull()

    /** The pick, while the default calendar setting is the one it was made against. */
    private val lastCalendarId: String?
        get() {
            val last = last ?: return null
            return last.id.takeIf {
                last.defaultWhenPicked == null ||
                    last.defaultWhenPicked == settings?.defaultCalendarId
            }
        }

    fun calendar(id: String?): CalendarResponse? = writable.firstOrNull { it.id == id }

    /** A new event's reminder in [calendar]: its resolved default for a timed event, none for an all-day one, whose start is midnight. */
    fun reminders(
        calendar: CalendarResponse?,
        allDay: Boolean,
    ): List<EventReminder> {
        if (allDay) return emptyList()
        val minutes = calendar?.resolvedDefaultReminderMinutes ?: return emptyList()
        return listOf(EventReminder(offsetMinutes = -minutes))
    }

    /** An empty new event on [day], all-day, or at [minute] for the default length. */
    fun form(
        day: LocalDate,
        minute: Int? = null,
    ): EventForm {
        var form = EventForm(startDay = day, calendarId = calendar?.id)
        if (minute != null) {
            val end = EventForm.wall(day, minute + lengthMinutes)
            form =
                form
                    .copy(allDay = false, startMinute = minute)
                    .withEnd(end.toLocalDate(), end.hour * 60 + end.minute)
        }
        return form.copy(reminders = reminders(calendar, form.allDay))
    }

    companion object {
        /** The server's own default length, used only while the phone has never read the person's setting (a first sheet opened offline). */
        const val UNREAD_LENGTH_MINUTES = 30
    }
}
