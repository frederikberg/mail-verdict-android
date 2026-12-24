package com.frederikberg.mailverdict.kit.calendar

import com.frederikberg.mailverdict.contract.CalendarCreateRequest
import com.frederikberg.mailverdict.contract.CalendarLinkRowOut
import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.CalendarUpdateRequest
import com.frederikberg.mailverdict.contract.DavAccountResponse
import com.frederikberg.mailverdict.contract.DavAccountState
import com.frederikberg.mailverdict.kit.api.createCalendar
import com.frederikberg.mailverdict.kit.api.updateCalendar
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.JsonNull

/**
 * The calendars list: every calendar grouped by its server, a circle for shown or hidden, a second line only where a
 * calendar is special, then the phone's own Birthdays, and at the end New calendar, the calendars taken out of the
 * list (the way back to them) and the to-do lists that hold no events. The iPhone kit's `MVCalendarsSheet`.
 */
data class CalendarsSheet(
    val groups: List<Group>,
    /** A calendar server that cannot sync, in the server's words: "Home server: <error>". */
    val serverErrors: List<String>,
    val birthdaysShown: Boolean,
    /** The calendars taken out of the list ("Show in Calendars" off), each with its switch. */
    val notShown: List<Row>,
    /** "2 calendars not shown in this list"; null when there are none. */
    val notShownLine: String?,
    /** "1 task list is not shown here: it holds tasks, not events."; null when there are none. */
    val todoLine: String?,
) {
    data class Row(
        val id: String,
        val name: String,
        val color: String,
        /** Filled circle: its events are drawn. */
        val isShown: Boolean,
        /** "New events go here · Answers as sam@example.com", "Hidden"; null for an ordinary one. */
        val detail: String?,
        val readOnly: Boolean,
    )

    data class Group(
        val id: String,
        /** "Nextcloud · alex". */
        val title: String,
        val rows: List<Row>,
        /** "Personal and Work answer invitations as sam@example.com.": said once under the group, not on each row. */
        val answersLine: String?,
    )

    companion object {
        /** Above the calendars: what a tap on one does, and where. */
        const val VISIBILITY_LINE = "A tap shows or hides a calendar on every device and on the web."

        /** [newEventsGoTo]: the calendar a new event on this phone starts in ([CalendarState.newEventDefaults]). */
        fun of(
            calendars: List<CalendarResponse>,
            addresses: Map<String, String>,
            newEventsGoTo: String?,
            servers: List<DavAccountResponse>,
            birthdaysShown: Boolean,
        ): CalendarsSheet {
            fun row(
                calendar: CalendarResponse,
                sharedAddress: String? = null,
            ): Row {
                val parts = mutableListOf<String>()
                if (calendar.id == newEventsGoTo) parts += "New events go here"
                addresses[calendar.id]?.takeIf { it != sharedAddress }?.let { parts += "Answers as $it" }
                if (!calendar.isVisible) parts += "Hidden"
                return Row(
                    calendar.id,
                    calendar.displayName,
                    CalendarColor.resolve(calendar),
                    calendar.isVisible,
                    parts.takeIf { it.isNotEmpty() }?.joinToString(" · "),
                    calendar.readOnly,
                )
            }
            val users = servers.associate { it.id to it.username }
            val groups =
                calendars
                    .filter { it.holdsEvents && it.isEnabled }
                    .groupBy { it.davAccountId }
                    .map { (id, members) ->
                        val answering = members.filter { addresses[it.id] != null }
                        val shared = answering.mapNotNull { addresses[it.id] }.toSet()
                        // The calendars answering as one address: one sentence under the group, never the address on
                        // every row.
                        val sharedAddress = shared.singleOrNull()
                        val name = members.first().davAccountName
                        val user = users[id].orEmpty()
                        // The server's name and the account on it, said once where they are the same word.
                        val sameWord = user.isEmpty() || user.equals(name, ignoreCase = true)
                        Group(
                            id,
                            if (sameWord) name else "$name · $user",
                            members.map { row(it, sharedAddress) },
                            sharedAddress?.let {
                                val verb = if (answering.size == 1) "answers" else "answer"
                                "${listed(answering.map { it.displayName })} $verb invitations as $it."
                            },
                        )
                    }
            val notShown = calendars.filter { it.holdsEvents && !it.isEnabled }.map { row(it) }
            val todos = calendars.count { !it.holdsEvents }
            return CalendarsSheet(
                groups,
                servers.filter { it.state == DavAccountState.Error }.map { server ->
                    server.stateError?.let { "${server.name}: $it" } ?: "${server.name} cannot sync."
                },
                birthdaysShown,
                notShown,
                when (notShown.size) {
                    0 -> null
                    1 -> "1 calendar not shown in this list"
                    else -> "${notShown.size} calendars not shown in this list"
                },
                when (todos) {
                    0 -> null
                    1 -> "1 task list is not shown here: it holds tasks, not events."
                    else -> "$todos task lists are not shown here: they hold tasks, not events."
                },
            )
        }

        /** "Personal and Work", "Personal, Work and Family". */
        fun listed(names: List<String>): String =
            if (names.size <
                2
            ) {
                names.firstOrNull().orEmpty()
            } else {
                "${names.dropLast(1).joinToString(", ")} and ${names.last()}"
            }
    }
}

/**
 * A calendar's own page: its name, its colour, the two reminder rows that read apart, which address answers its
 * invitations, and whether it is in the list at all. The iPhone kit's `MVCalendarPageModel`.
 */
data class CalendarPageModel(
    val id: String,
    val name: String,
    /** A read-only calendar cannot be renamed on its server. */
    val canRename: Boolean,
    val color: String,
    /** The colour the calendar server gives it, the first swatch: picking it removes the phone's own choice. */
    val serverColor: String,
    /** A colour picked over the server's is in use; otherwise the server's swatch is ticked. */
    val hasColorOverride: Boolean,
    val defaultReminder: DefaultReminder,
    /** "10 min", "None". */
    val defaultReminderValue: String,
    /** "Overrides the general setting (15 min) for this calendar"; null while it follows the general setting. */
    val defaultReminderLine: String?,
    val defaultReminderOptions: List<Pair<DefaultReminder, String>>,
    /** "Reminders from this calendar"; null from a server that does not say, so no switch shows. */
    val notifies: Boolean?,
    /** Above the invitation lines, once: where they are set; without an address, why invitations here cannot be answered. */
    val answersLine: String,
    /** The invitation facts as plain sentences: nothing on this page changes them. */
    val invitationLines: List<String>,
    val isEnabled: Boolean,
    val readOnly: Boolean,
) {
    /** What a new event in this calendar starts with. */
    sealed interface DefaultReminder {
        /** The general setting, whatever it is. */
        data object General : DefaultReminder

        data object None : DefaultReminder

        data class Minutes(
            val minutes: Int,
        ) : DefaultReminder
    }

    companion object {
        const val NOTIFY_LINE = "Off: its events never remind you, on any device"
        const val ENABLED_LINE =
            "Off removes it from the list on every device. " +
                "It comes back from “calendars not shown” at the end of that list."
        private val defaultMinutes = listOf(0, 5, 10, 15, 30, 60, 120, 1440)

        /**
         * [general]: the person's default reminder in minutes, null for none; [calendars] name where invitations land;
         * [links] null while they could not be read, so nothing is said about where invitations land.
         */
        fun of(
            calendar: CalendarResponse,
            address: String?,
            links: List<CalendarLinkRowOut>?,
            general: Int?,
            calendars: List<CalendarResponse>,
        ): CalendarPageModel {
            val generalText = general?.let(::minutesText) ?: "none"
            val (reminder, value, line) =
                when {
                    calendar.remindersEnabled == false ->
                        Triple(DefaultReminder.None, "None", "New events in this calendar start without a reminder")
                    calendar.defaultReminderMinutes != null ->
                        Triple(
                            DefaultReminder.Minutes(calendar.defaultReminderMinutes!!),
                            minutesText(calendar.defaultReminderMinutes!!),
                            "Overrides the general setting ($generalText) for this calendar",
                        )
                    // Following the general setting reads as such, so the same value of its own reads apart.
                    else -> Triple(DefaultReminder.General, "General ($generalText)", null)
                }
            val options =
                mutableListOf<Pair<DefaultReminder, String>>(
                    DefaultReminder.General to "General setting ($generalText)",
                )
            options += defaultMinutes.map { DefaultReminder.Minutes(it) to minutesText(it) }
            if (reminder is DefaultReminder.Minutes && reminder.minutes !in defaultMinutes) {
                options += reminder to minutesText(reminder.minutes)
            }
            options += DefaultReminder.None to "None"
            val receives = address?.let { links?.any { it.receivesInvitationsCalendarId == calendar.id } }
            // The calendar the address's invitations land in, named, when it is not this one.
            val landsIn =
                links
                    ?.firstOrNull { calendar.id in it.calendarIds }
                    ?.receivesInvitationsCalendarId
                    ?.let { id -> calendars.firstOrNull { it.id == id }?.displayName }
            return CalendarPageModel(
                id = calendar.id,
                name = calendar.displayName,
                canRename = !calendar.readOnly,
                color = CalendarColor.resolve(calendar),
                serverColor = calendar.color,
                hasColorOverride = calendar.colorOverride != null,
                defaultReminder = reminder,
                defaultReminderValue = value,
                defaultReminderLine = line,
                defaultReminderOptions = options,
                notifies = calendar.notifyReminders,
                answersLine =
                    if (address == null) {
                        "No address is linked: invitations in this calendar cannot be answered here."
                    } else {
                        "Set on the web, in Settings, Calendar."
                    },
                invitationLines =
                    address
                        ?.let {
                            listOfNotNull(
                                "Replies go out from $it.",
                                when {
                                    links == null -> null
                                    receives == true -> "New invitations land in this calendar."
                                    landsIn != null -> "New invitations to $it land in $landsIn."
                                    else -> "New invitations land in another calendar."
                                },
                            )
                        }.orEmpty(),
                isEnabled = calendar.isEnabled,
                readOnly = calendar.readOnly,
            )
        }

        /** "At the start", "10 min", "1 h", "1 day". */
        fun minutesText(minutes: Int): String =
            when {
                minutes == 0 -> "At the start"
                minutes % 1440 == 0 -> if (minutes == 1440) "1 day" else "${minutes / 1440} days"
                else -> CalendarRelativeText.duration(minutes)
            }

        /** [calendar] as it reads once [value] is its default reminder: what the page shows while the change is sent. */
        fun applied(
            calendar: CalendarResponse,
            value: DefaultReminder,
        ): CalendarResponse =
            when (value) {
                DefaultReminder.General -> calendar.copy(defaultReminderMinutes = null, remindersEnabled = null)
                DefaultReminder.None -> calendar.copy(remindersEnabled = false)
                is DefaultReminder.Minutes ->
                    calendar.copy(defaultReminderMinutes = value.minutes, remindersEnabled = null)
            }

        /** The change that sets the default reminder: the general setting clears both of the calendar's own values, None switches its default off. */
        fun request(value: DefaultReminder): CalendarUpdateRequest =
            when (value) {
                DefaultReminder.General ->
                    CalendarUpdateRequest(
                        defaultReminderMinutes = JsonNull,
                        remindersEnabled = JsonNull,
                    )
                DefaultReminder.None ->
                    CalendarUpdateRequest(
                        remindersEnabled = CalendarUpdateRequest.remindersOn(false),
                    )
                is DefaultReminder.Minutes ->
                    CalendarUpdateRequest(
                        defaultReminderMinutes = CalendarUpdateRequest.reminderMinutes(value.minutes),
                        remindersEnabled = JsonNull,
                    )
            }
    }
}

/** The writes of the calendars list and a calendar's page; a fixture run keeps them in memory. */
interface CalendarManageBackend {
    suspend fun update(
        id: String,
        request: CalendarUpdateRequest,
    ): CalendarResponse

    suspend fun create(request: CalendarCreateRequest): CalendarResponse
}

class ApiCalendarManageBackend(
    private val api: ApiClient,
) : CalendarManageBackend {
    override suspend fun update(
        id: String,
        request: CalendarUpdateRequest,
    ) = api.updateCalendar(id, request)

    override suspend fun create(request: CalendarCreateRequest) = api.createCalendar(request)
}

/**
 * The calendars list's and a calendar's page's writes, each one request whose answer replaces the calendar in the
 * calendar store, so the List, the strips and the list show it at once. Nothing here mails anyone.
 */
class CalendarManageStore(
    private val calendar: CalendarStore,
    private val backend: CalendarManageBackend,
) {
    /** A new calendar on its way: [failure] why the last one was not made, [made] once the server made it. */
    data class Creation(
        val saving: Boolean = false,
        val failure: String? = null,
        val made: Boolean = false,
    )

    private val _creation = MutableStateFlow(Creation())
    val creation: StateFlow<Creation> = _creation.asStateFlow()

    /** The form saw its calendar made, or opened anew: what the last one left is forgotten. */
    fun creationSeen() {
        _creation.value = Creation()
    }

    private val _saving = MutableStateFlow<Set<String>>(emptySet())

    /** Calendars with a change on its way. */
    val saving: StateFlow<Set<String>> = _saving.asStateFlow()

    /** The circle: shown or hidden, on every device. */
    suspend fun toggleShown(id: String): String? {
        val current = calendar.state.value.calendar(id) ?: return null
        val shown = !current.isVisible
        return update(id, CalendarUpdateRequest(isVisible = shown), { it.copy(isVisible = shown) }) {
            "${it.displayName} is still ${if (shown) "hidden" else "shown"}."
        }
    }

    /** "Show in Calendars": in the list, or taken out of it. */
    suspend fun setEnabled(
        id: String,
        enabled: Boolean,
    ) = update(id, CalendarUpdateRequest(isEnabled = enabled), { it.copy(isEnabled = enabled) }) {
        "${it.displayName} is still ${if (enabled) "out of" else "in"} the list."
    }

    /** Renames the calendar on its server. An empty name, or the name it has, changes nothing. */
    suspend fun rename(
        id: String,
        name: String,
    ): String? {
        val trimmed = name.trim()
        if (trimmed.isEmpty() ||
            trimmed ==
            calendar.state.value
                .calendar(id)
                ?.displayName
        ) {
            return null
        }
        val request = CalendarUpdateRequest(displayName = trimmed)
        return update(id, request, { it.copy(displayName = trimmed) }, "Not renamed.") {
            "It is still called “${it.displayName}”."
        }
    }

    /** One of the palette's colours over the server's own; null goes back to the server's. */
    suspend fun setColor(
        id: String,
        color: String?,
    ) = update(
        id,
        CalendarUpdateRequest(colorOverride = CalendarUpdateRequest.color(color)),
        { it.copy(colorOverride = color) },
    ) {
        "${it.displayName} keeps its colour."
    }

    suspend fun setDefaultReminder(
        id: String,
        value: CalendarPageModel.DefaultReminder,
    ) = update(id, CalendarPageModel.request(value), { CalendarPageModel.applied(it, value) }) {
        "${it.displayName} keeps its default reminder."
    }

    /** "Reminders from this calendar", for the person on every device. */
    suspend fun setNotifies(
        id: String,
        on: Boolean,
    ) = update(
        id,
        CalendarUpdateRequest(notifyReminders = CalendarUpdateRequest.notify(on)),
        { it.copy(notifyReminders = on) },
    ) {
        "Reminders from ${it.displayName} stay ${if (on) "off" else "on"}."
    }

    /** The servers a new calendar can be made on: those holding the person's writable calendars, by id with their names. */
    fun serversForNew(): List<Pair<String, String>> =
        calendar.state.value.calendars
            .orEmpty()
            .filter { !it.readOnly }
            .distinctBy { it.davAccountId }
            .map { it.davAccountId to it.davAccountName }

    /** New calendar: name, server, colour; what became of it is [creation]. */
    suspend fun create(
        name: String,
        serverId: String,
        color: String?,
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return _creation.update { Creation(failure = "A calendar needs a name.") }
        if (_creation.value.saving) return
        _creation.value = Creation(saving = true)
        _creation.value =
            try {
                calendar.takeCalendar(backend.create(CalendarCreateRequest(serverId, trimmed, color)))
                Creation(made = true)
            } catch (e: ApiError) {
                Creation(failure = refusal(e))
            }
    }

    /**
     * One change: shown at once ([applied] to the calendar as it is), then sent; a refusal puts the calendar back as
     * it was and answers why, with what stays ([stays], of the calendar as it was).
     */
    private suspend fun update(
        id: String,
        request: CalendarUpdateRequest,
        applied: (CalendarResponse) -> CalendarResponse,
        refused: String = "Not changed.",
        stays: (CalendarResponse) -> String,
    ): String? {
        val before = calendar.state.value.calendar(id) ?: return null
        _saving.update { it + id }
        calendar.takeCalendar(applied(before))
        return try {
            calendar.takeCalendar(backend.update(id, request))
            null
        } catch (e: ApiError) {
            calendar.takeCalendar(before)
            "$refused ${InvitationsStore.reason(e)} ${stays(before)}"
        } finally {
            _saving.update { it - id }
        }
    }

    private fun refusal(e: ApiError): String = "Not made. ${InvitationsStore.reason(e)}"
}
