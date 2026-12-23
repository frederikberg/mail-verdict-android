package com.frederikberg.mailverdict.kit.push

import com.frederikberg.mailverdict.contract.PushSubscriptionResponse
import com.frederikberg.mailverdict.contract.PushSubscriptionUpdate
import com.frederikberg.mailverdict.kit.calendar.ReminderObstacle
import com.frederikberg.mailverdict.kit.net.ApiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.ZoneId
import java.time.ZoneOffset

/** Whether the system lets the app's reminders show. */
enum class NotificationPermission {
    Allowed,

    /** Android 13 and later, not granted and never asked for here: asking may still give it. */
    NotAsked,

    /** Notifications, or the reminders' own channel, are off for the app in the phone's settings. */
    Denied,
}

/**
 * "Can this phone show a reminder": the one check every place that lists a reminder reads (the event's page,
 * the calendar's notification settings). The system's permission comes first, then the person's own switch,
 * then whether push works (a phone without push still shows the reminders it holds), then whether alarms can be
 * set to the minute.
 */
object ReminderReadiness {
    fun obstacle(
        permission: NotificationPermission,
        remindersOn: Boolean,
        pushWorks: Boolean,
        exactAlarms: Boolean = true,
    ): ReminderObstacle? =
        when {
            permission == NotificationPermission.Denied -> ReminderObstacle.NotificationsOff
            !remindersOn -> ReminderObstacle.OffOnThisPhone
            !pushWorks -> ReminderObstacle.NoPush
            !exactAlarms -> ReminderObstacle.LateWithoutConnection
            else -> null
        }

    /**
     * The zone the server is told, as an IANA region id: a fixed offset such as `GMT+01:00` would be refused
     * and is not sent at all.
     */
    fun regionId(zone: ZoneId): String? {
        if (zone is ZoneOffset || OFFSET_ID.containsMatchIn(zone.id)) return null
        return zone.id
    }

    private val OFFSET_ID = Regex("^(GMT|UTC|UT)[+-]")
}

/** What the person chose on this phone for the calendar's notifications. */
@Serializable
data class CalendarNotificationChoice(
    /** The first-open question was answered; nothing reminds before. */
    val answered: Boolean = false,
    val reminders: Boolean = false,
    /**
     * On from the moment the phone shows the calendar: an invitation's notification takes the place of the
     * mail's own, so it doubles nothing.
     */
    val invitations: Boolean = true,
    /** The system's notification permission was asked for here once. */
    @SerialName("permission_asked") val permissionAsked: Boolean = false,
)

/** Where the choice is kept: per server on the phone. */
interface CalendarNotificationChoices {
    fun read(): CalendarNotificationChoice?

    fun write(choice: CalendarNotificationChoice)

    fun clear()
}

class InMemoryCalendarNotificationChoices(
    private var choice: CalendarNotificationChoice? = null,
) : CalendarNotificationChoices {
    override fun read() = choice

    override fun write(choice: CalendarNotificationChoice) {
        this.choice = choice
    }

    override fun clear() {
        choice = null
    }
}

/** What only the phone can say about it. */
interface CalendarNotificationPlatform {
    /** Notifications are allowed for the app. */
    fun notificationsEnabled(): Boolean

    /** The reminders' own channel is switched off in the phone's settings, while the app's notifications may be on. */
    fun remindersChannelOff(): Boolean = false

    /** The invitations' own channel is switched off in the phone's settings. */
    fun invitationsChannelOff(): Boolean = false

    /** The runtime permission exists on this phone (Android 13 and later) and is not granted. */
    fun permissionRequestable(): Boolean

    /** Alarms can be set to the minute; without it a reminder may come some minutes late while the phone sleeps. */
    fun exactAlarms(): Boolean

    fun zone(): ZoneId
}

/**
 * The calendar's two switches for this phone and the question asked before anything reminds.
 *
 * The person's choice is kept on the phone, and this device's row on the server (`reminders_enabled`,
 * `invitations_enabled`, `time_zone`) follows it: reminders the phone schedules itself need no server, and a
 * choice made offline holds and reaches the server once it answers. The row the server last answered is the
 * record of what it was told, so only a field that differs is sent. Nothing here acts unless the calendar
 * shows, so a phone that never shows it sends nothing new and is sent nothing new.
 */
class CalendarNotificationSettings(
    private val choices: CalendarNotificationChoices,
    private val platform: CalendarNotificationPlatform,
    /** This phone's subscription as the server last answered it; null while it has none. */
    private val subscription: () -> PushSubscriptionResponse?,
    /** Writes a change to that subscription; null while there is none, throws the server's refusal. */
    private val update: suspend (PushSubscriptionUpdate) -> PushSubscriptionResponse?,
) {
    data class State(
        val choice: CalendarNotificationChoice,
        val permission: NotificationPermission,
        /** This phone is registered for push with the server. */
        val pushWorks: Boolean,
        val exactAlarms: Boolean,
        /** Said once by the screen that shows it, then cleared. */
        val notice: String? = null,
        val remindersChannelOff: Boolean = false,
        val invitationsChannelOff: Boolean = false,
    ) {
        /** The first-open question is due. */
        val asksQuestion: Boolean get() = !choice.answered

        /** Reminders show only once the person said yes. */
        val remindersOn: Boolean get() = choice.answered && choice.reminders

        /** Reminders' own permission: the app's, or denied when only their channel is off. */
        private val remindersPermission: NotificationPermission
            get() = if (remindersChannelOff) NotificationPermission.Denied else permission

        val obstacle: ReminderObstacle?
            get() = ReminderReadiness.obstacle(remindersPermission, remindersOn, pushWorks, exactAlarms)

        val section: CalendarNotificationSection
            get() =
                CalendarNotificationSection(
                    permission,
                    remindersOn,
                    choice.invitations,
                    pushWorks,
                    exactAlarms,
                    remindersChannelOff,
                    invitationsChannelOff,
                )
    }

    private val _state = MutableStateFlow(read(choices.read() ?: CalendarNotificationChoice()))
    val state: StateFlow<State> = _state.asStateFlow()

    /** Called after every change of what the phone may show, so its own alarms follow at once. */
    var onChange: () -> Unit = {}

    private fun read(
        choice: CalendarNotificationChoice,
        notice: String? = null,
    ): State {
        val permission =
            when {
                platform.notificationsEnabled() -> NotificationPermission.Allowed
                platform.permissionRequestable() && !choice.permissionAsked -> NotificationPermission.NotAsked
                else -> NotificationPermission.Denied
            }
        return State(
            choice,
            permission,
            subscription() != null,
            platform.exactAlarms(),
            notice,
            platform.remindersChannelOff(),
            platform.invitationsChannelOff(),
        )
    }

    /** Reads the system permission and this phone's registration again. */
    fun refreshState() {
        _state.value = read(_state.value.choice, _state.value.notice)
    }

    private fun choose(change: (CalendarNotificationChoice) -> CalendarNotificationChoice) {
        val choice = change(_state.value.choice)
        choices.write(choice)
        _state.value = read(choice, _state.value.notice)
        onChange()
    }

    /** "Remind me on this phone" or "Not on this phone". */
    suspend fun answer(remind: Boolean) = setReminders(remind)

    suspend fun setReminders(on: Boolean) {
        choose { it.copy(answered = true, reminders = on) }
        syncServer(calendarShown = true, saying = true)
    }

    suspend fun setInvitations(on: Boolean) {
        choose { it.copy(invitations = on) }
        syncServer(calendarShown = true, saying = true)
    }

    /** The system's permission dialog was answered, whatever the answer. */
    fun permissionAnswered() = choose { it.copy(permissionAsked = true) }

    fun clearNotice() = _state.update { it.copy(notice = null) }

    /**
     * Brings this device's row to the person's choice and the phone's zone; asks nothing while the row already
     * says so. Only for a phone that shows the calendar and is registered.
     *
     * [saying]: a choice the person just made, so a server that cannot be told is said.
     */
    suspend fun syncServer(
        calendarShown: Boolean,
        saying: Boolean = false,
    ): Boolean {
        if (!calendarShown) return false
        val row = subscription() ?: return false
        val state = _state.value
        val zone = ReminderReadiness.regionId(platform.zone())
        val change =
            PushSubscriptionUpdate(
                remindersEnabled = state.remindersOn.takeIf { it != row.remindersEnabled },
                invitationsEnabled = state.choice.invitations.takeIf { it != row.invitationsEnabled },
                timeZone = zone?.takeIf { it != row.timeZone },
            )
        if (change == PushSubscriptionUpdate()) return true
        return try {
            update(change)
            _state.value = read(_state.value.choice, _state.value.notice)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: ApiError) {
            if (saying) _state.update { it.copy(notice = NOT_TOLD) }
            false
        }
    }

    /** The phone left this server: its next sign-in starts from nothing. */
    fun forget() {
        choices.clear()
        _state.value = read(CalendarNotificationChoice())
    }

    companion object {
        const val NOT_TOLD = "Saved on this phone. The server is told once it can be reached."
    }
}

/** The section that holds this phone's two switches, as words: the screen only draws it. */
data class CalendarNotificationSection(
    val reminders: Row,
    val invitations: Row,
    val warning: Warning?,
) {
    data class Row(
        val title: String,
        val line: String,
        /** Amber: the switch is on and nothing it promises can show. */
        val lineIsWarning: Boolean,
        val isOn: Boolean,
    )

    /** The line on top when something keeps notifications from showing. */
    data class Warning(
        val lead: String,
        val text: String,
        val actionTitle: String,
        val action: Action,
    ) {
        enum class Action {
            /** The system's notification settings for the app. */
            SystemSettings,

            /** This phone's notification settings in the app, where push is turned on. */
            PushSettings,
        }
    }

    companion object {
        const val NOTHING_SHOWS = "On, but nothing can show"
        const val REMINDERS_LINE = "A notification at each reminder's time, also without reception"
        const val INVITATIONS_LINE = "With Accept and Decline. Off: an invitation notifies like any other mail"

        /** Android without exact alarms: a reminder may wait for the phone's next wake-up while it is idle. */
        const val INEXACT_LINE = "Reminders may be some minutes late without a connection."
    }
}

/**
 * The section's words. The app's notifications, the reminders' channel and the invitations' channel are three
 * facts: each row warns of what keeps its own kind from showing, and the card above them names what is blocked.
 */
fun CalendarNotificationSection(
    permission: NotificationPermission,
    remindersOn: Boolean,
    invitationsOn: Boolean,
    pushWorks: Boolean,
    exactAlarms: Boolean = true,
    remindersChannelOff: Boolean = false,
    invitationsChannelOff: Boolean = false,
): CalendarNotificationSection {
    val denied = permission == NotificationPermission.Denied
    val remindersBlocked = remindersOn && (denied || remindersChannelOff)
    val reminders =
        CalendarNotificationSection.Row(
            title = "Event reminders",
            line =
                when {
                    remindersBlocked -> CalendarNotificationSection.NOTHING_SHOWS
                    remindersOn && !exactAlarms -> CalendarNotificationSection.INEXACT_LINE
                    else -> CalendarNotificationSection.REMINDERS_LINE
                },
            lineIsWarning = remindersBlocked,
            isOn = remindersOn,
        )
    // An invitation reaches the phone only as a push.
    val invitationsSilenced = invitationsOn && (denied || invitationsChannelOff)
    val invitationsBlocked = invitationsSilenced || (invitationsOn && !pushWorks)
    val invitations =
        CalendarNotificationSection.Row(
            title = "Invitations",
            line =
                if (invitationsBlocked) {
                    CalendarNotificationSection.NOTHING_SHOWS
                } else {
                    CalendarNotificationSection.INVITATIONS_LINE
                },
            lineIsWarning = invitationsBlocked,
            isOn = invitationsOn,
        )
    val warning =
        when {
            remindersBlocked || invitationsSilenced ->
                CalendarNotificationSection.Warning(
                    when {
                        remindersBlocked && invitationsSilenced -> "This phone will not show reminders or invitations:"
                        remindersBlocked -> "This phone will not show reminders:"
                        else -> "This phone will not show invitations:"
                    },
                    "notifications are off for MailVerdict in the phone's settings.",
                    "Turn on",
                    CalendarNotificationSection.Warning.Action.SystemSettings,
                )
            !pushWorks && remindersOn ->
                CalendarNotificationSection.Warning(
                    "Only reminders this phone already knows will show;",
                    if (invitationsOn) {
                        "changes made elsewhere may arrive late, and invitations cannot notify until the server " +
                            "can reach this phone."
                    } else {
                        "changes made elsewhere may arrive late."
                    },
                    "Details",
                    CalendarNotificationSection.Warning.Action.PushSettings,
                )
            !pushWorks && invitationsOn ->
                CalendarNotificationSection.Warning(
                    "Invitations cannot notify on this phone:",
                    "the server cannot reach it.",
                    "Details",
                    CalendarNotificationSection.Warning.Action.PushSettings,
                )
            else -> null
        }
    return CalendarNotificationSection(reminders, invitations, warning)
}
