package com.frederikberg.mailverdict.push

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.calendar.calendarStore
import com.frederikberg.mailverdict.calendar.rememberCalendarColors
import com.frederikberg.mailverdict.contract.CalendarUpdateRequest
import com.frederikberg.mailverdict.kit.api.updateCalendar
import com.frederikberg.mailverdict.kit.calendar.EventKey
import com.frederikberg.mailverdict.kit.calendar.EventOwnSideStore
import com.frederikberg.mailverdict.kit.calendar.EventPage
import com.frederikberg.mailverdict.kit.calendar.ReminderObstacle
import com.frederikberg.mailverdict.kit.calendar.Reply
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.push.CalendarNotificationSection
import com.frederikberg.mailverdict.kit.push.CalendarNotificationSettings
import com.frederikberg.mailverdict.kit.push.NotificationPermission
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.kit.shell.RootArea
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

object CalendarNotificationTags {
    const val SCREEN = "calendar-notifications-screen"
    const val REMINDERS = "calendar-notifications-reminders"
    const val INVITATIONS = "calendar-notifications-invitations"
    const val WARNING = "calendar-notifications-warning"
    const val WARNING_ACTION = "calendar-notifications-warning-action"
    const val NOTICE = "calendar-notifications-notice"
    const val QUESTION = "calendar-reminder-question"
    const val QUESTION_YES = "calendar-reminder-question-yes"
    const val QUESTION_NO = "calendar-reminder-question-no"
    const val SETTINGS_ROW = "push-calendar-notifications"
}

/** What the switches and the warning's action do; the route wires them to the settings and the system. */
class CalendarNotificationCallbacks(
    val onReminders: (Boolean) -> Unit,
    val onInvitations: (Boolean) -> Unit,
    val onWarningAction: (CalendarNotificationSection.Warning.Action) -> Unit,
)

/**
 * This phone's two calendar switches, Event reminders and Invitations, each with the line that says what it
 * does or, amber, that it is on and nothing it promises can show; then what the server could not be told.
 * The section Calendar settings embeds under "This phone".
 */
@Composable
fun CalendarNotificationsSection(
    state: CalendarNotificationSettings.State,
    callbacks: CalendarNotificationCallbacks,
    modifier: Modifier = Modifier,
) {
    val section = state.section
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SwitchRow(section.reminders, CalendarNotificationTags.REMINDERS, callbacks.onReminders)
        SwitchRow(section.invitations, CalendarNotificationTags.INVITATIONS, callbacks.onInvitations)
        state.notice?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag(CalendarNotificationTags.NOTICE),
            )
        }
    }
}

@Composable
private fun SwitchRow(
    row: CalendarNotificationSection.Row,
    tag: String,
    onChange: (Boolean) -> Unit,
) {
    val colors = rememberCalendarColors()
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(row.title, style = MaterialTheme.typography.bodyLarge)
            Text(
                row.line,
                style = MaterialTheme.typography.bodyMedium,
                color = if (row.lineIsWarning) colors.waits else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = row.isOn, onCheckedChange = onChange, modifier = Modifier.testTag(tag))
    }
}

/** The amber card for the top of Calendar settings when something keeps reminders or invitations from showing; nothing otherwise. */
@Composable
fun CalendarNotificationsWarning(
    state: CalendarNotificationSettings.State,
    onAction: (CalendarNotificationSection.Warning.Action) -> Unit,
    modifier: Modifier = Modifier,
) {
    val warning = state.section.warning ?: return
    val colors = rememberCalendarColors()
    Surface(
        color = colors.waitsContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth().testTag(CalendarNotificationTags.WARNING),
    ) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(
                Icons.Default.Notifications,
                contentDescription = null,
                tint = colors.waits,
                modifier = Modifier.size(22.dp),
            )
            Column {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(warning.lead) }
                        append(" ")
                        append(warning.text)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                // The button's text starts where the sentence above it does.
                TextButton(
                    onClick = { onAction(warning.action) },
                    contentPadding = PaddingValues(vertical = 8.dp),
                    modifier = Modifier.testTag(CalendarNotificationTags.WARNING_ACTION),
                ) { Text(warning.actionTitle) }
            }
        }
    }
}

/**
 * The two switches on a screen of their own, with the warning on top: reached from the phone's notification
 * settings until Calendar settings embeds the section.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarNotificationsScreen(
    state: CalendarNotificationSettings.State,
    callbacks: CalendarNotificationCallbacks,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.notify_screen_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
        modifier = Modifier.testTag(CalendarNotificationTags.SCREEN),
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            CalendarNotificationsWarning(state, callbacks.onWarningAction)
            Text(
                stringResource(R.string.notify_section_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            CalendarNotificationsSection(state, callbacks)
        }
    }
}

/** The settings' state while signed in, with the switches wired to them, the permission dialog and the system's settings. */
@Composable
fun rememberCalendarNotifications(
    graph: AppGraph,
    onOpenPushSettings: () -> Unit,
): Pair<CalendarNotificationSettings.State, CalendarNotificationCallbacks>? {
    val calendar = graph.calendarNotifications ?: return null
    val settings by calendar.settings.collectAsState()
    val current = settings ?: return null
    val state by current.state.collectAsState()
    val ask = rememberPermissionAsk(current)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { current.refreshState() }
    val callbacks =
        remember(current) {
            CalendarNotificationCallbacks(
                onReminders = { on ->
                    current.clearNotice()
                    scope.launch { current.setReminders(on) }
                    if (on) ask()
                },
                onInvitations = { on ->
                    current.clearNotice()
                    scope.launch { current.setInvitations(on) }
                    if (on) ask()
                },
                onWarningAction = { action ->
                    when (action) {
                        CalendarNotificationSection.Warning.Action.SystemSettings ->
                            context.startActivity(
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                            )
                        CalendarNotificationSection.Warning.Action.PushSettings -> onOpenPushSettings()
                    }
                },
            )
        }
    return state to callbacks
}

/** Asks for the system's notification permission once, where it was never asked here; after the answer the settings read it again. */
@Composable
private fun rememberPermissionAsk(settings: CalendarNotificationSettings?): () -> Unit {
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            settings?.permissionAnswered()
        }
    return {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            settings?.state?.value?.permission == NotificationPermission.NotAsked
        ) {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

@Composable
fun CalendarNotificationsRoute(
    graph: AppGraph,
    onBack: () -> Unit,
    onOpenPushSettings: () -> Unit,
) {
    val (state, callbacks) = rememberCalendarNotifications(graph, onOpenPushSettings) ?: return
    CalendarNotificationsScreen(state, callbacks, onBack)
}

/**
 * The question the first time the calendar shows: whether this phone reminds at all. The answers stay pinned
 * under the words, so they are on screen at every text size; what the words do not fit scrolls above them.
 */
@Composable
fun ReminderQuestionContent(
    onAnswer: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.testTag(CalendarNotificationTags.QUESTION)) {
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.size(56.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Default.Notifications,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
            Text(stringResource(R.string.notify_question_title), style = MaterialTheme.typography.headlineSmall)
            Text(
                stringResource(R.string.notify_question_body),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(R.string.notify_question_twice),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(R.string.notify_question_footnote),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        HorizontalDivider()
        Column(
            Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = { onAnswer(true) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(CalendarNotificationTags.QUESTION_YES),
            ) { Text(stringResource(R.string.notify_question_yes)) }
            FilledTonalButton(
                onClick = { onAnswer(false) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(CalendarNotificationTags.QUESTION_NO),
            ) { Text(stringResource(R.string.notify_question_no)) }
        }
    }
}

/** Asked once per launch until it is answered; a swipe down leaves it for the next launch. */
private var askedThisLaunch = false

/**
 * The first-open question as a sheet over the calendar, while the calendar shows and the person has not
 * answered it. Nothing reminds before the answer. A fixture run never asks: its pictures draw the question
 * itself.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarReminderQuestionHost(
    graph: AppGraph,
    currentArea: RootArea,
) {
    val calendar = graph.calendarNotifications ?: return
    if (graph.fixtureMode) return
    val settings by calendar.settings.collectAsState()
    val current = settings ?: return
    val state by current.state.collectAsState()
    val shell by graph.shell.state.collectAsState()
    var asking by remember { mutableStateOf(false) }
    LaunchedEffect(currentArea, shell.reachable, state.asksQuestion) {
        if (!askedThisLaunch && currentArea == RootArea.Calendar && shell.reachable && state.asksQuestion) {
            askedThisLaunch = true
            asking = true
        }
    }
    if (!asking) return
    val ask = rememberPermissionAsk(current)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = { asking = false },
        sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded)),
    ) {
        ReminderQuestionContent(
            onAnswer = { remind ->
                asking = false
                scope.launch { current.answer(remind) }
                if (remind) ask()
            },
            modifier = Modifier.navigationBarsPadding(),
        )
    }
}

/**
 * What the phone's own check says about showing an event's reminders, for the event page: null when nothing
 * keeps them from showing, and in a fixture run, whose pages draw a chosen obstacle themselves.
 */
@Composable
fun rememberReminderObstacle(graph: AppGraph): ReminderObstacle? {
    val calendar = graph.calendarNotifications ?: return null
    if (graph.fixtureMode) return null
    val settings by calendar.settings.collectAsState()
    val current = settings ?: return null
    val state by current.state.collectAsState()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { current.refreshState() }
    return state.obstacle
}

/**
 * Accept or Decline pressed on an invitation's notification, for the event page it opened: once the page can
 * answer (its calendar's address arrives after the event, up to ten seconds), its reply confirmation opens for
 * that answer; when it cannot, the page says why. Nothing is sent from the notification itself.
 */
@Composable
fun AnswerFromNotification(
    graph: AppGraph,
    key: EventKey,
    ownSide: EventOwnSideStore,
    wholeSeries: () -> Boolean,
    report: (String?) -> Unit,
) {
    val calendar = graph.calendarNotifications ?: return
    val pending by calendar.pendingAnswer.collectAsState()
    val offline = stringResource(R.string.notify_answer_offline)
    val unanswerable = stringResource(R.string.notify_answer_unanswerable)
    LaunchedEffect(pending) {
        val (target, accept) = pending ?: return@LaunchedEffect
        if (target != key) return@LaunchedEffect
        calendar.answerTaken()
        withTimeoutOrNull(ANSWER_WAIT_MS) { while (!ownSide.canAnswer) delay(ANSWER_POLL_MS) }
        if (!ownSide.canAnswer) return@LaunchedEffect report(if (ownSide.isOffline) offline else unanswerable)
        report(ownSide.answer(if (accept) Reply.Accepted else Reply.Declined, wholeSeries()))
    }
}

private const val ANSWER_WAIT_MS = 10_000L
private const val ANSWER_POLL_MS = 50L

/**
 * A reminder line's Turn on, for what its sentence names: the system's notification settings for the app, this
 * phone's Event reminders (with the system's permission asked for where it never was), or the reminders of the
 * event's calendar ([calendarId]) on the server. What cannot be done is handed to [report].
 */
@Composable
fun rememberReminderTurnOn(
    graph: AppGraph,
    connection: Connection,
    report: (String?) -> Unit,
): (EventPage.TurnOn, String?) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings =
        graph.calendarNotifications
            ?.settings
            ?.collectAsState()
            ?.value
    val ask = rememberPermissionAsk(settings)
    val noApp = stringResource(R.string.calendar_event_no_app)
    return { target, calendarId ->
        when (target) {
            EventPage.TurnOn.SystemSettings ->
                try {
                    context.startActivity(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                    )
                } catch (_: ActivityNotFoundException) {
                    report(noApp)
                }
            EventPage.TurnOn.ThisPhone ->
                settings?.let {
                    scope.launch { it.setReminders(true) }
                    ask()
                }
            EventPage.TurnOn.Calendar ->
                calendarId?.let { id ->
                    scope.launch {
                        try {
                            val request = CalendarUpdateRequest(notifyReminders = CalendarUpdateRequest.notify(true))
                            connection.api.updateCalendar(id, request)
                            graph.calendarStore(connection).refresh()
                        } catch (e: ApiError) {
                            report(e.userMessage)
                        }
                    }
                }
        }
    }
}
