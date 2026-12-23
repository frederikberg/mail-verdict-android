package com.frederikberg.mailverdict.calendar

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.EventReminder
import com.frederikberg.mailverdict.kit.actions.IntentRequest
import com.frederikberg.mailverdict.kit.actions.TriageAction
import com.frederikberg.mailverdict.kit.api.getMessage
import com.frederikberg.mailverdict.kit.calendar.CalendarClock
import com.frederikberg.mailverdict.kit.calendar.EventForm
import com.frederikberg.mailverdict.kit.calendar.EventKey
import com.frederikberg.mailverdict.kit.calendar.EventOwnSideStore
import com.frederikberg.mailverdict.kit.calendar.EventPage
import com.frederikberg.mailverdict.kit.calendar.EventPageEditing
import com.frederikberg.mailverdict.kit.calendar.EventPageStore
import com.frederikberg.mailverdict.kit.calendar.EventPageSubject
import com.frederikberg.mailverdict.kit.calendar.InvitationMail
import com.frederikberg.mailverdict.kit.calendar.ReminderObstacle
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.maillist.mailArea
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/** Where the page hands the person on to. */
class EventPageNavigation(
    val onBack: () -> Unit,
    /** The List, on [LocalDate]. */
    val onShowInCalendar: (LocalDate) -> Unit,
    val onOpenPerson: (email: String, name: String?) -> Unit,
    /** A new mail to these addresses, with this subject. */
    val onMail: (to: List<String>, subject: String?) -> Unit,
    val onOpenMessage: (messageId: String) -> Unit,
    /** The form over this event. */
    val onEdit: (EventKey) -> Unit = {},
    /** The form for a new event filled with [EventForm]; [replacesQueued] names a refused event made on this phone it replaces. */
    val onNewEvent: (form: EventForm, replacesQueued: String?) -> Unit = { _, _ -> },
)

/**
 * The event page for [key], wired to the calendar kept for [connection]. [reminderObstacle] is what the
 * phone's own reminder check answers; the check comes with reminder notifications, so until then
 * nothing is said.
 */
@Composable
fun EventPageRoute(
    graph: AppGraph,
    connection: Connection,
    key: EventKey,
    navigation: EventPageNavigation,
    reminderObstacle: ReminderObstacle? = null,
) {
    val calendar = remember(connection) { graph.calendarStore(connection) }
    val scope = rememberCoroutineScope()
    val zone = remember { ZoneId.systemDefault() }
    val store =
        remember(key) {
            EventPageStore(key, calendar, graph.calendarBackend(connection), scope, { zone }) {
                graph.calendarClock().toEpochMilli()
            }
        }
    LaunchedEffect(store) {
        // Opened without the List before it (the back stack restored after the process ended): the copy first.
        if (calendar.state.value.calendars == null) calendar.open()
        store.follow()
    }
    val phase by store.phase.collectAsState(EventPageStore.Phase.Loading)
    val now = rememberNow(graph.calendarClock)
    val context = LocalContext.current
    val clock24 =
        android.text.format.DateFormat
            .is24HourFormat(context)
    val clock = remember(zone, clock24) { CalendarClock(zone, clock24) }
    val ownSide =
        remember(store) {
            EventOwnSideStore(
                store,
                calendar,
                graph.calendarWrites(connection),
                invitationMail(graph, connection),
                now = graph.calendarClock,
                clock = { clock },
            )
        }
    val own by ownSide.state.collectAsState()
    val editing = remember(store) { EventPageEditing(store, calendar, graph.calendarClock) { clock } }
    val editingHolder = remember(connection) { graph.calendarEditing(connection) }
    val pageSnackbar = remember { androidx.compose.material3.SnackbarHostState() }
    var leaving by remember { mutableStateOf(false) }
    CalendarMessages(editingHolder, pageSnackbar, stringResource(R.string.calendar_undo), enabled = !leaving)
    var deleteAsked by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var deleteFailure by remember { mutableStateOf<String?>(null) }
    // The title the page showed, so the words after a deletion can name it.
    var shownTitle by rememberSaveable { mutableStateOf<String?>(null) }
    (phase as? EventPageStore.Phase.Shown)?.let { shown ->
        val title =
            when (val subject = shown.subject) {
                is EventPageSubject.Event -> EventPage.title(subject.event.summary)
                is EventPageSubject.Queued -> EventPage.title(subject.entry.request.summary)
            }
        if (title != shownTitle) shownTitle = title
    }
    // The invitation's mail, once the event is on the page: whether it is still unread, which the confirmation asks about.
    val sourceMessage =
        (phase as? EventPageStore.Phase.Shown)?.subject?.let {
            (it as? EventPageSubject.Event)?.event?.sourceMessageId
        }
    LaunchedEffect(sourceMessage) { if (sourceMessage != null) ownSide.readMailState() }
    // Read with the phase and the own side's state, so the line under the bar follows both.
    val status = remember(phase, own, now) { ownSide.status() }
    val view =
        when (val current = phase) {
            EventPageStore.Phase.Loading -> EventPageView.Loading
            EventPageStore.Phase.Deleted -> EventPageView.Deleted
            is EventPageStore.Phase.Unavailable -> EventPageView.Unavailable(current.failure)
            is EventPageStore.Phase.Shown ->
                EventPageView.Shown(
                    EventPage.build(current.input(now, clock, reminderObstacle)).withReply(status),
                )
        }
    val colors = rememberCalendarColors()
    var showsReminders by rememberSaveable { mutableStateOf(false) }
    var showsMove by rememberSaveable { mutableStateOf(false) }

    /** A refusal of a change the person made here, in the server's words. */
    fun report(refusal: String?) {
        refusal?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }
    val clipboard = LocalClipboardManager.current
    val noApp = stringResource(R.string.calendar_event_no_app)
    var discarding by rememberSaveable { mutableStateOf<String?>(null) }

    fun open(uri: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, noApp, Toast.LENGTH_SHORT).show()
        }
    }

    EventPageScreen(
        view,
        EventPageCallbacks(
            onBack = navigation.onBack,
            onAction = { action ->
                when (action) {
                    is EventPage.Action.Join -> open(action.url)
                    is EventPage.Action.OpenLink -> open(action.url)
                    is EventPage.Action.Directions -> open(action.mapsUri)
                    is EventPage.Action.MailGuests -> navigation.onMail(action.addresses, action.subject)
                    is EventPage.Action.SourceMail -> navigation.onOpenMessage(action.messageId)
                }
            },
            onOpenPlace = { open(it.mapsUri) },
            onCopyPlace = { place ->
                clipboard.setText(AnnotatedString(listOfNotNull(place.title, place.detail).joinToString(", ")))
            },
            onOpenPerson = { navigation.onOpenPerson(it.email, it.shownName) },
            onOpenNotesLink = { url ->
                if (url.startsWith(
                        "mailto:",
                    )
                ) {
                    navigation.onMail(listOf(url.removePrefix("mailto:")), null)
                } else {
                    open(url)
                }
            },
            onStatusAction = { action ->
                when (action) {
                    is EventPage.StatusAction.DiscardQueued -> discarding = action.uid
                    is EventPage.StatusAction.EditQueued ->
                        editing.refusedQueuedPrefill(action.uid)?.let { navigation.onNewEvent(it, action.uid) }
                    EventPage.StatusAction.ShowDeclined -> store.showDeclined(true)
                    EventPage.StatusAction.HideDeclined -> store.showDeclined(false)
                    EventPage.StatusAction.SendAgain -> ownSide.sendAgain()
                }
            },
            onMenu = { kind ->
                val page = (view as? EventPageView.Shown)?.page
                when (kind) {
                    EventPage.MenuEntry.Kind.ShowInCalendar -> page?.let { navigation.onShowInCalendar(it.firstDay) }
                    EventPage.MenuEntry.Kind.ShareAsText ->
                        page?.let {
                            val send =
                                Intent(
                                    Intent.ACTION_SEND,
                                ).setType("text/plain").putExtra(Intent.EXTRA_TEXT, it.shareText)
                            context.startActivity(Intent.createChooser(send, null))
                        }
                    EventPage.MenuEntry.Kind.MoveToCalendar -> showsMove = true
                    EventPage.MenuEntry.Kind.ShowAsFree -> scope.launch { report(ownSide.setFree(true)) }
                    EventPage.MenuEntry.Kind.ShowAsBusy -> scope.launch { report(ownSide.setFree(false)) }
                    EventPage.MenuEntry.Kind.Duplicate ->
                        editing.duplicatePrefill?.let {
                            navigation.onNewEvent(
                                it,
                                null,
                            )
                        }
                    EventPage.MenuEntry.Kind.Delete -> {
                        deleteFailure = null
                        deleteAsked = true
                    }
                    // Left out of the menu until its action exists.
                    EventPage.MenuEntry.Kind.RemoveFromCalendar -> Unit
                }
            },
            onTurnOnNotifications = {
                val settings =
                    Intent(
                        Settings.ACTION_APP_NOTIFICATION_SETTINGS,
                    ).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                try {
                    context.startActivity(settings)
                } catch (e: ActivityNotFoundException) {
                    Toast.makeText(context, noApp, Toast.LENGTH_SHORT).show()
                }
            },
            onRetry = { scope.launch { store.refresh() } },
            onAnswer = { reply, wholeSeries -> scope.launch { report(ownSide.answer(reply, wholeSeries)) } },
            onSendAgain = ownSide::sendAgain,
            onSendOne = ownSide::sendLate,
            onChangeReminders = { showsReminders = true },
            onEdit = { navigation.onEdit(key) },
        ),
        EventAnswerState(status, own.answering),
        deletedTitle = shownTitle,
        snackbar = pageSnackbar,
    )
    val question = if (deleteAsked) editing.deleteQuestion else null
    question?.let {
        EventQuestionDialog(
            it,
            busy = deleting,
            failure = deleteFailure,
            onAnswer = { mail, wholeSeries ->
                deleting = true
                scope.launch {
                    when (val result = editing.delete(mail, wholeSeries)) {
                        is EventPageEditing.DeleteResult.Deleted -> {
                            deleteAsked = false
                            leaving = true
                            editingHolder.say(CalendarEditing.Message(result.message))
                            navigation.onBack()
                        }
                        is EventPageEditing.DeleteResult.Failed -> deleteFailure = result.message
                    }
                    deleting = false
                }
            },
            onCancel = { deleteAsked = false },
        )
    }

    own.asking?.let { asking ->
        ReplyConfirmationSheet(
            ReplySheetState(asking.confirmation, asking.wholeSeries, own.answering, ownSide.isOffline, own.failure),
            initialNote = ownSide.note,
            colors = colors,
            callbacks =
                ReplySheetCallbacks(
                    onWholeSeries = ownSide::setWholeSeries,
                    onNote = { ownSide.note = it },
                    onSend = { reminder, sendReply, markRead ->
                        scope.launch { ownSide.confirm(reminder, sendReply, markRead) }
                    },
                    onCancel = ownSide::cancel,
                ),
        )
    }
    val event = ownSide.event
    if (showsReminders && event != null) {
        RemindersSheet(
            initial = event.reminders,
            allDay = event.allDay,
            wholeSeries = event.isRecurring,
            words = { EventPage.reminderText(it, clock, now.atZone(zone).toLocalDate(), event.allDay) },
            onDone = { reminders ->
                showsReminders = false
                scope.launch { report(ownSide.setReminders(reminders)) }
            },
            onCancel = { showsReminders = false },
        )
    }
    if (showsMove && event != null) {
        MovePickerDialog(
            calendars = ownSide.moveTargets,
            current = event.calendarId,
            onPick = { target ->
                showsMove = false
                scope.launch { report(ownSide.move(target.id)) }
            },
            onDismiss = { showsMove = false },
        )
    }

    discarding?.let { uid ->
        AlertDialog(
            onDismissRequest = { discarding = null },
            title = { Text(stringResource(R.string.calendar_event_discard_title)) },
            text = { Text(stringResource(R.string.calendar_event_discard_body)) },
            confirmButton = {
                TextButton(onClick = {
                    discarding = null
                    scope.launch {
                        store.discardQueued(uid)
                        navigation.onBack()
                    }
                }) { Text(stringResource(R.string.calendar_event_discard)) }
            },
            dismissButton = {
                TextButton(onClick = { discarding = null }) { Text(stringResource(R.string.calendar_event_keep)) }
            },
        )
    }
}

/** The reply confirmation over the page, full height: it stays until the server took the answer, and a swipe down while the answer is on its way is held back. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReplyConfirmationSheet(
    state: ReplySheetState,
    initialNote: String,
    colors: CalendarColors,
    callbacks: ReplySheetCallbacks,
) {
    val sheet =
        rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { it != SheetValue.Hidden || !state.busy },
        )
    ModalBottomSheet(onDismissRequest = callbacks.onCancel, sheetState = sheet) {
        ReplyConfirmationContent(state, initialNote, colors, callbacks)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RemindersSheet(
    initial: List<EventReminder>,
    allDay: Boolean,
    wholeSeries: Boolean,
    words: (EventReminder) -> String,
    onDone: (List<EventReminder>) -> Unit,
    onCancel: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onCancel) {
        RemindersContent(initial, allDay, wholeSeries, words, onDone, onCancel, Modifier.padding(bottom = 24.dp))
    }
}

/** The invitation's mail as answering needs it: read for whether it is unread, marked read through the mail actions' one queue. */
private fun invitationMail(
    graph: AppGraph,
    connection: Connection,
): InvitationMail =
    InvitationMail(
        state = { messageId ->
            try {
                connection.api.getMessage(messageId).let { InvitationMail.MailState(it.id, it.accountId, it.isSeen) }
            } catch (e: ApiError) {
                null
            }
        },
        markRead = { mail ->
            graph.mailArea(connection).actions.enqueue(
                IntentRequest(mail.accountId, TriageAction.MarkRead, listOf(mail.messageId)),
            )
        },
    )
