package com.frederikberg.mailverdict.push

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateFormat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.calendar.calendarStore
import com.frederikberg.mailverdict.contract.ContractJson
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.kit.calendar.CalendarState
import com.frederikberg.mailverdict.kit.calendar.EventKey
import com.frederikberg.mailverdict.kit.calendar.MonthStatus
import com.frederikberg.mailverdict.kit.push.CalendarNotificationChoice
import com.frederikberg.mailverdict.kit.push.CalendarNotificationChoices
import com.frederikberg.mailverdict.kit.push.CalendarNotificationPlatform
import com.frederikberg.mailverdict.kit.push.CalendarNotificationSettings
import com.frederikberg.mailverdict.kit.push.InMemoryCalendarNotificationChoices
import com.frederikberg.mailverdict.kit.push.InMemoryReminderCenter
import com.frederikberg.mailverdict.kit.push.NotificationPermission
import com.frederikberg.mailverdict.kit.push.PushBannerClock
import com.frederikberg.mailverdict.kit.push.PushPayload
import com.frederikberg.mailverdict.kit.push.PushStatus
import com.frederikberg.mailverdict.kit.push.ReminderCenter
import com.frederikberg.mailverdict.kit.push.ReminderName
import com.frederikberg.mailverdict.kit.push.ReminderPlan
import com.frederikberg.mailverdict.kit.push.ReminderScheduler
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.kit.session.SessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/**
 * The calendar's notifications on this phone: its own alarms for the next 48 hours of reminders, the two
 * device switches and their copy on the server, the push of a reminder or an invitation, and the answer a
 * notification's Accept or Decline opens. The decisions are the kit's ([ReminderScheduler],
 * [CalendarNotificationSettings], `ReminderPlan`); this wires them to the calendar store, the alarms and the
 * shell.
 *
 * It exists only in a build whose calendar switch is on, and acts only while the calendar shows
 * ([calendarShown]): such a phone schedules nothing and sends nothing new to the server otherwise.
 */
class CalendarNotifications(
    private val context: Context,
    private val graph: AppGraph,
) {
    val scope: CoroutineScope get() = graph.appScope
    private val notifier = CalendarNotifier(context)
    private val fixture = graph.fixtureMode
    private val center: ReminderCenter =
        if (fixture) {
            InMemoryReminderCenter()
        } else {
            AlarmReminderCenter(
                context,
                notifier,
            )
        }
    private val scheduler =
        ReminderScheduler(
            center,
            clock = { PushBannerClock(ZoneId.systemDefault(), DateFormat.is24HourFormat(context)) },
            now = graph.calendarClock,
        )

    private val _settings = MutableStateFlow<CalendarNotificationSettings?>(null)

    /** This server's switches; null while signed out. */
    val settings: StateFlow<CalendarNotificationSettings?> = _settings.asStateFlow()

    private val _pendingAnswer = MutableStateFlow<Pair<EventKey, Boolean>?>(null)

    /** Accept (true) or Decline pressed on an invitation's notification, for the event page it opened to take once. */
    val pendingAnswer: StateFlow<Pair<EventKey, Boolean>?> = _pendingAnswer.asStateFlow()

    private var connection: Connection? = null
    private var watching: Job? = null
    private var opened: Connection? = null

    /** The calendar shows on this phone: the areas are reachable. */
    val calendarShown: Boolean get() = graph.shell.state.value.reachable

    /** Follows the session: a sign-in brings its server's switches, a sign-out takes back everything scheduled. */
    fun start() {
        scope.launch {
            var signedIn = false
            graph.session.state.collect { state ->
                val current = (state as? SessionState.SignedIn)?.connection
                if (current != null) {
                    signedIn = true
                    attach(current)
                } else if (signedIn) {
                    signedIn = false
                    signedOut()
                }
            }
        }
    }

    private fun attach(current: Connection) {
        if (connection === current) return
        connection = current
        val made =
            CalendarNotificationSettings(
                choices = choices(current.serverUrl),
                platform = platform,
                subscription = { (graph.push.status.value as? PushStatus.Registered)?.subscription },
                update = graph.push::update,
            )
        made.onChange = { scope.launch { rebuild() } }
        _settings.value = made
        watching?.cancel()
        watching = scope.launch { watch(current, made) }
    }

    private suspend fun signedOut() {
        watching?.cancel()
        _settings.value?.forget()
        _settings.value = null
        connection = null
        opened = null
        _pendingAnswer.value = null
        scheduler.rebuild(null)
        components(false)
    }

    /**
     * Any change to the calendar the phone holds (a read, a live event, a write, the queue), to the switches,
     * to whether the calendar shows, and to the push registration rebuilds the window, folded over a second.
     */
    @OptIn(FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private suspend fun watch(
        current: Connection,
        settings: CalendarNotificationSettings,
    ) {
        graph.shell.state
            .map { it.reachable }
            .distinctUntilChanged()
            .flatMapLatest { shown ->
                if (!shown) {
                    flowOf(null)
                } else {
                    combine(graph.calendarStore(current).state, settings.state, graph.push.status) { calendar, _, _ ->
                        calendar
                    }
                }
            }.debounce(REBUILD_DELAY_MS)
            .collect { calendar ->
                if (calendar == null) takeBackIfScheduled() else rebuild(calendar)
            }
    }

    /** On every foreground, and from the boot receiver and the periodic job, which read the server first. */
    suspend fun refresh(readServer: Boolean) {
        val settings = _settings.value ?: return
        val current = connection ?: return
        settings.refreshState()
        if (!calendarShown) return takeBackIfScheduled()
        settings.syncServer(calendarShown = true)
        val store = graph.calendarStore(current)
        if (settings.state.value.remindersOn && !fixture && (readServer || opened !== current)) {
            opened = current
            store.open()
        }
        rebuild(store.state.value)
    }

    /** Coming to the front: the switches, the zone and the window are brought up to date. */
    fun foreground() {
        scope.launch { refresh(readServer = false) }
    }

    /** A silent push: something changed on the server while the app was away. */
    fun wake() {
        scope.launch { refresh(readServer = true) }
    }

    private suspend fun rebuild(calendar: CalendarState? = connection?.let { graph.calendarStore(it).state.value }) {
        val settings = _settings.value ?: return
        if (calendar == null || !calendarShown) return
        val state = settings.state.value
        val now = graph.calendarClock()
        scheduler.rebuild(
            ReminderScheduler.Input(
                events = events(calendar),
                queue = calendar.queue,
                windowIsKnown = windowIsKnown(calendar, now),
                remindersOn = state.remindersOn,
                mayNotify = state.permission == NotificationPermission.Allowed,
            ),
        )
        components(true, remindersOn = state.remindersOn)
    }

    private suspend fun takeBackIfScheduled() {
        if (center.pending().isEmpty() && center.delivered().isEmpty()) return
        scheduler.rebuild(null)
        components(false)
    }

    private fun components(
        on: Boolean,
        remindersOn: Boolean = false,
    ) {
        if (fixture) return
        AlarmReminderCenter.setComponentsEnabled(context, on)
        ReminderRefreshJob.schedule(context, on && remindersOn)
    }

    // What an alarm, a button or a push asks.

    suspend fun alarmFired(name: String) {
        scheduler.alarmFired(name)?.let { notifier.showReminder(it) }
    }

    /** Remind in 10 min: the notification goes now and comes back in ten minutes under its own name. */
    suspend fun snooze(
        tag: String,
        extras: Map<String, String>,
    ) {
        notifier.cancelReminder(tag)
        scheduler.snooze(extras)
        components(
            true,
            remindersOn =
                _settings.value
                    ?.state
                    ?.value
                    ?.remindersOn == true,
        )
    }

    fun rearm() {
        (center as? AlarmReminderCenter)?.rearm()
    }

    /**
     * A push of a reminder or an invitation, written in the phone's own words. True when it was one; false
     * leaves the payload to be shown as any other alert. A switch turned off on this phone is off at once, also
     * while the server has not been told yet and still sends: a reminder then posts nothing, and an invitation
     * shows as the mail alert it is.
     */
    fun show(payload: PushPayload): Boolean {
        val alertId = payload.tag ?: return false
        // Null until the session's settings are read; the server only sends what it was told was wanted.
        val chosen = _settings.value?.state?.value
        payload.reminderFacts?.let { facts ->
            if (chosen != null && !chosen.remindersOn) return true
            val post = runBlocking { scheduler.pushArrived(facts) }
            if (post) {
                val now = graph.calendarClock()
                val words =
                    ReminderPlan
                        .local(
                            facts,
                            clock(),
                        ).copy(body = facts.body(now, clock()), deliverAtMs = now.toEpochMilli())
                notifier.showReminder(words, alertId)
            }
            return true
        }
        val invitation = payload.invitationFacts ?: return false
        if (chosen != null && !chosen.choice.invitations) return false
        notifier.showInvitation(invitation, alertId, invitation.title, invitation.body(graph.calendarClock(), clock()))
        return true
    }

    /** A name the server withdrew: a reminder's alarm and its notification, or a pushed reminder by its alert id. */
    fun withdraw(name: String) {
        if (ReminderName.isOwn(name)) {
            runBlocking { scheduler.withdraw(name) }
            notifier.cancelReminder(name)
        } else {
            notifier.cancelByAlertId(name)
        }
    }

    fun alertIdsShown(): List<String> = notifier.alertIdsShown()

    fun answerFromNotification(
        key: EventKey,
        accept: Boolean,
    ) {
        _pendingAnswer.value = key to accept
    }

    /** The event page took the answer it was opened for. */
    fun answerTaken() {
        _pendingAnswer.value = null
    }

    private fun clock() = PushBannerClock(ZoneId.systemDefault(), DateFormat.is24HourFormat(context))

    private fun choices(serverUrl: String): CalendarNotificationChoices =
        if (fixture) {
            InMemoryCalendarNotificationChoices()
        } else {
            PreferenceChoices(context, serverUrl)
        }

    private val platform =
        object : CalendarNotificationPlatform {
            override fun notificationsEnabled(): Boolean = fixture || notifier.notificationsAllowed()

            override fun remindersChannelOff(): Boolean =
                !fixture && notifier.channelOff(CalendarNotifier.REMINDERS_CHANNEL)

            override fun invitationsChannelOff(): Boolean =
                !fixture && notifier.channelOff(CalendarNotifier.INVITATIONS_CHANNEL)

            override fun permissionRequestable(): Boolean =
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED

            override fun exactAlarms(): Boolean = fixture || AlarmReminderCenter.exactAlarms(context)

            override fun zone(): ZoneId = ZoneId.systemDefault()
        }

    companion object {
        private const val REBUILD_DELAY_MS = 1_000L

        /** How far after the window a reminder's event can start: the server reads two weeks ahead for reminders. */
        private const val LEAD_DAYS = 14L

        /** Each occurrence once, though a month edge lists it in both months. */
        fun events(calendar: CalendarState): List<EventInstanceOut> =
            calendar.events.values
                .flatten()
                .distinctBy { it.objectId.lowercase() to it.recurrenceId }

        /** Every month a reminder in the window can belong to is read and on the phone. */
        fun windowIsKnown(
            calendar: CalendarState,
            now: Instant,
        ): Boolean {
            val zone = ZoneId.systemDefault()
            var month = YearMonth.from(now.atZone(zone))
            val last = YearMonth.from(now.plusSeconds(ReminderPlan.HORIZON_SECONDS).atZone(zone).plusDays(LEAD_DAYS))
            while (!month.isAfter(last)) {
                if (calendar.status(month) !is MonthStatus.Loaded) return false
                month = month.plusMonths(1)
            }
            return true
        }
    }
}

/** The person's choice for one server, in the app's preferences. */
private class PreferenceChoices(
    context: Context,
    private val serverUrl: String,
) : CalendarNotificationChoices {
    private val prefs = context.getSharedPreferences("calendar-notifications", Context.MODE_PRIVATE)

    override fun read(): CalendarNotificationChoice? =
        prefs.getString(serverUrl, null)?.let {
            runCatching { ContractJson.decodeFromString(CalendarNotificationChoice.serializer(), it) }.getOrNull()
        }

    override fun write(choice: CalendarNotificationChoice) =
        prefs.edit {
            putString(
                serverUrl,
                ContractJson.encodeToString(CalendarNotificationChoice.serializer(), choice),
            )
        }

    override fun clear() = prefs.edit { remove(serverUrl) }
}
