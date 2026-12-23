package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.kit.api.getSettings
import com.frederikberg.mailverdict.kit.api.updateSettings
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull

/** What a new event starts with, the person's server settings: the same on the web and on every phone. */
data class CalendarDefaults(
    val lengthMinutes: Int,
    val calendarId: String?,
    /** Minutes before the start; null is none. */
    val reminderMinutes: Int?,
) {
    companion object {
        /** From the `calendar` settings category as it reads; null when the length is missing. */
        fun of(settings: JsonObject): CalendarDefaults? {
            val length = (settings[LENGTH] as? JsonPrimitive)?.intOrNull ?: return null
            val calendar = (settings[CALENDAR] as? JsonPrimitive)?.takeIf { it.isString }?.content
            val reminder = (settings[REMINDER] as? JsonPrimitive)?.intOrNull
            return CalendarDefaults(length, calendar, reminder)
        }

        const val LENGTH = "default_event_duration_minutes"
        const val CALENDAR = "default_calendar_id"
        const val REMINDER = "default_reminder_minutes"
    }
}

/** The settings route the calendar settings screen reads and writes; a fixture run keeps its writes in memory. */
interface CalendarSettingsBackend {
    suspend fun read(): JsonObject

    /** Writes [values] alone and answers the category as it reads afterwards. */
    suspend fun write(values: JsonObject): JsonObject
}

class ApiCalendarSettingsBackend(
    private val api: ApiClient,
) : CalendarSettingsBackend {
    override suspend fun read() = api.getSettings(CATEGORY)

    override suspend fun write(values: JsonObject) = api.updateSettings(CATEGORY, values)

    private companion object {
        const val CATEGORY = "calendar"
    }
}

/** A fixture run's settings: the canned ones read once, a change kept in memory over them. */
class FixtureCalendarSettings(
    private val canned: CalendarSettingsBackend,
) : CalendarSettingsBackend {
    private val lock = Mutex()
    private var settings: JsonObject? = null

    override suspend fun read(): JsonObject = lock.withLock { settings ?: canned.read().also { settings = it } }

    override suspend fun write(values: JsonObject): JsonObject =
        lock.withLock {
            val merged = JsonObject((settings ?: canned.read()) + values)
            settings = merged
            merged
        }
}

/**
 * The calendar settings screen's "New events": the calendar, the length and the reminder a new event starts with.
 * Each change is one request with its key alone, shown at once; the answer goes to the calendar, so the quick sheet
 * and the form start from it. A refusal puts the value back and says so under the section, naming the value that
 * stays. The iPhone kit's `MVCalendarSettingsStore`.
 */
class CalendarSettingsStore(
    private val calendar: CalendarStore,
    private val backend: CalendarSettingsBackend,
) {
    enum class Field { Calendar, Length, Reminder }

    data class State(
        /** As shown: the server's, with a change on its way already applied. */
        val defaults: CalendarDefaults? = null,
        val saving: Set<Field> = emptySet(),
        /** Why the last change was not kept, under the section. */
        val failure: String? = null,
        /** The settings could not be read and nothing is known. */
        val loadFailure: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** Reads the settings; what the calendar's copy knows shows meanwhile. */
    suspend fun load() {
        val read =
            try {
                CalendarDefaults.of(backend.read())
            } catch (e: ApiError) {
                if (_state.value.defaults == null) _state.update { it.copy(loadFailure = e.userMessage) }
                return
            }
        if (_state.value.saving.isNotEmpty()) return
        _state.update { it.copy(defaults = read, loadFailure = null) }
        if (read != null) tell(read)
    }

    /** The calendars a new event can go to. */
    val choices get() = calendar.state.value.writableCalendars

    /** The calendar the setting names: the chosen one, else the first writable, the way a new event picks it without a pick. */
    fun chosenCalendar(defaults: CalendarDefaults? = _state.value.defaults) =
        choices.firstOrNull { it.id == defaults?.calendarId } ?: choices.firstOrNull()

    /**
     * Where new events go is now [id]: the setting is written when it names another calendar, and the calendar
     * picked last on this phone stops outranking it either way, so picking the value the setting already holds
     * is how the person goes back to it.
     */
    suspend fun setCalendar(id: String) {
        if (id != _state.value.defaults?.calendarId) {
            write(Field.Calendar, CalendarDefaults.CALENDAR, JsonPrimitive(id)) { it.copy(calendarId = id) }
            if (_state.value.defaults?.calendarId != id) return
        }
        calendar.forgetCalendarPick()
    }

    suspend fun setLength(minutes: Int) {
        if (minutes == _state.value.defaults?.lengthMinutes) return
        write(Field.Length, CalendarDefaults.LENGTH, JsonPrimitive(minutes)) { it.copy(lengthMinutes = minutes) }
    }

    /** Null: new events start without a reminder, sent as an explicit `null`. */
    suspend fun setReminder(minutes: Int?) {
        val before = _state.value.defaults
        if (before != null && minutes == before.reminderMinutes) return
        write(Field.Reminder, CalendarDefaults.REMINDER, minutes?.let(::JsonPrimitive) ?: JsonNull) {
            it.copy(reminderMinutes = minutes)
        }
    }

    private suspend fun write(
        field: Field,
        key: String,
        value: kotlinx.serialization.json.JsonElement,
        change: (CalendarDefaults) -> CalendarDefaults,
    ) {
        val before = _state.value.defaults
        if (before == null) {
            _state.update { it.copy(failure = "The settings are not read yet. Nothing was changed.") }
            return
        }
        _state.update { it.copy(defaults = change(before), saving = it.saving + field, failure = null) }
        try {
            val saved = CalendarDefaults.of(backend.write(buildJsonObject { put(key, value) })) ?: change(before)
            _state.update { it.copy(defaults = saved, saving = it.saving - field) }
            tell(saved)
            // The calendars' own resolved reminder follows the general one: read them again.
            if (field == Field.Reminder) calendar.refreshCalendars()
        } catch (e: ApiError) {
            val why = if (e is ApiError.Transport) "The server cannot be reached." else sentence(e.userMessage)
            _state.update {
                it.copy(
                    defaults = before,
                    saving = it.saving - field,
                    failure = "Not saved. $why ${keeps(field, before)}",
                )
            }
        }
    }

    private suspend fun tell(defaults: CalendarDefaults) {
        calendar.takeSettings(NewEventSettings(defaults.lengthMinutes, defaults.calendarId))
    }

    /** "The length stays 1 hour." */
    private fun keeps(
        field: Field,
        defaults: CalendarDefaults,
    ): String =
        when (field) {
            Field.Calendar ->
                chosenCalendar(defaults)?.let { "New events still go to ${it.displayName}." } ?: "Nothing was changed."
            Field.Length -> "The length stays ${lengthText(defaults.lengthMinutes)}."
            Field.Reminder ->
                defaults.reminderMinutes?.let { "The reminder stays ${reminderText(it).lowercase()}." }
                    ?: "New events still start without a reminder."
        }

    companion object {
        /** The lengths offered, in minutes. */
        val lengths = listOf(15, 30, 45, 60, 90, 120)

        /** The reminders offered, in minutes before the start; null is none. */
        val reminders: List<Int?> = listOf(null) + listOf(0, 5, 10, 15, 30, 60, 120, 1440, 2880, 10080)

        /** "30 min", "1 h", "1 h 30 min": the reminder's and the calendars' way of writing minutes. */
        fun lengthText(minutes: Int): String = CalendarRelativeText.duration(minutes)

        /** "15 min before", "None". */
        fun reminderText(minutes: Int?): String = minutes?.let { EventPage.offsetText(-it) } ?: "None"

        private fun sentence(reason: String): String {
            val trimmed = reason.trim()
            return if (trimmed.endsWith(".")) trimmed else "$trimmed."
        }
    }
}
