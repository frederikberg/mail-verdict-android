package com.frederikberg.mailverdict.calendar

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import com.frederikberg.mailverdict.contacts.showRefusal
import com.frederikberg.mailverdict.kit.actions.IntentRequest
import com.frederikberg.mailverdict.kit.actions.TriageAction
import com.frederikberg.mailverdict.kit.api.getMessage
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
import com.frederikberg.mailverdict.push.AnswerFromNotification
import com.frederikberg.mailverdict.push.rememberReminderObstacle
import com.frederikberg.mailverdict.push.rememberReminderTurnOn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/** Where the page hands the person on to. */
class EventPageNavigation(
    val onBack: () -> Unit,
    /** The List on [LocalDate], with the event under [EventKey] brought into view there. */
    val onShowInCalendar: (LocalDate, EventKey) -> Unit,
    val onOpenPerson: (email: String, name: String?) -> Unit,
    /** A new mail to these addresses, with this subject. */
    val onMail: (to: List<String>, subject: String?) -> Unit,
    /** The mail an event came from, in the reader; answers why it cannot be opened, or null once it is. */
    val onOpenMessage: suspend (messageId: String) -> String?,
    /** The form over this event. */
    val onEdit: (EventKey) -> Unit = {},
    /** The form for a new event filled with [EventForm]; [replacesQueued] names a refused event made on this phone it replaces. */
    val onNewEvent: (form: EventForm, replacesQueued: String?) -> Unit = { _, _ -> },
    /** The invitations list, with what waits for the event [String] (its object id) in view. */
    val onOpenInvitations: (objectId: String) -> Unit = {},
    /** The phone's notification settings, which say why reminders may come late. */
    val onOpenPushSettings: () -> Unit = {},
)

/**
 * The event page for [key] on the screen [id], wired to the calendar kept for [connection]. What the page shows
 * and what the person answers or changes there are the connection's ([CalendarEditing.page]), so a sheet the
 * person is working in, and an answer on its way, outlive a rotation. [reminderObstacle] is what the phone's
 * own reminder check answers ([rememberReminderObstacle]); Accept or Decline pressed on an invitation's
 * notification opens the page's reply confirmation for that answer ([AnswerFromNotification]); a reminder line's
 * Turn on turns on what it names ([rememberReminderTurnOn]).
 */
@Composable
fun EventPageRoute(
    graph: AppGraph,
    connection: Connection,
    id: String,
    key: EventKey,
    navigation: EventPageNavigation,
    reminderObstacle: ReminderObstacle? = rememberReminderObstacle(graph),
) {
    val calendar = remember(connection) { graph.calendarStore(connection) }
    val calendarState by calendar.state.collectAsState()
    val scope = rememberCoroutineScope()
    val zone = remember { ZoneId.systemDefault() }
    val context = LocalContext.current
    val editingHolder = remember(connection) { graph.calendarEditing(connection) }
    editingHolder.clock24 = DateFormat.is24HourFormat(context)
    val session =
        remember(id) {
            editingHolder.page(id) { pageScope ->
                val page =
                    EventPageStore(key, calendar, graph.calendarBackend(connection), pageScope, ZoneId::systemDefault) {
                        graph.calendarClock().toEpochMilli()
                    }
                CalendarEditing.PageSession(
                    page,
                    EventOwnSideStore(
                        page,
                        calendar,
                        graph.calendarWrites(connection),
                        invitationMail(graph, connection),
                        now = graph.calendarClock,
                        clock = editingHolder.clock,
                    ),
                )
            }
        }
    val store = session.page
    val ownSide = session.ownSide
    LaunchedEffect(store) {
        // Opened without the List before it (the back stack restored after the process ended): the copy first.
        if (calendar.state.value.calendars == null) calendar.open()
        store.follow()
    }
    val phase by store.phase.collectAsState(EventPageStore.Phase.Loading)
    val now = rememberNow(graph.calendarClock)
    val clock = remember(zone, editingHolder.clock24) { editingHolder.clock() }
    val own by ownSide.state.collectAsState()
    val editing = remember(store) { EventPageEditing(store, calendar, graph.calendarClock, editingHolder.clock) }
    val pageSnackbar = remember { SnackbarHostState() }
    var leaving by remember { mutableStateOf(false) }
    CalendarMessages(editingHolder, pageSnackbar, stringResource(R.string.calendar_undo), enabled = !leaving)
    var deleteAsked by rememberSaveable { mutableStateOf(false) }
    val deleting by session.deleting.collectAsState()
    val deleted by session.deleted.collectAsState()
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
    var showsMove by rememberSaveable { mutableStateOf(false) }
    val undoWindow = rememberUndoWindowMs()
    // The page this screen deleted leaves with its words on the screen below; the store dropping the event first must
    // not flash "no longer in your calendars", which is for an event that went elsewhere.
    var lastShown by remember { mutableStateOf<EventPageView.Shown?>(null) }
    (view as? EventPageView.Shown)?.let { if (it != lastShown) lastShown = it }
    val ownDelete = deleting || deleted is EventPageEditing.DeleteResult.Deleted || leaving
    val drawn = if (view == EventPageView.Deleted && ownDelete) lastShown ?: view else view

    /**
     * What could not be done here, said on the page in its whole sentence (the server's words for a refused
     * change) and kept until the person closes it.
     */
    fun report(refusal: String?) {
        refusal?.let {
            scope.launch { pageSnackbar.showRefusal(it) }
        }
    }

    /** A change of the person's own side, on the connection's scope; a refusal is said by the screen on show when it lands. */
    fun ownSideWrite(write: suspend () -> String?) {
        editingHolder.launchWrite { editingHolder.sayRefusal(write()) }
    }
    val turnOn = rememberReminderTurnOn(graph, connection, navigation.onOpenPushSettings) { report(it) }
    AnswerFromNotification(
        graph,
        key,
        ownSide,
        wholeSeries = { (view as? EventPageView.Shown)?.page?.answersWholeSeriesFirst ?: true },
    ) { report(it) }
    val clipboard = LocalClipboardManager.current
    val noApp = stringResource(R.string.calendar_event_no_app)
    var discarding by rememberSaveable { mutableStateOf<String?>(null) }

    fun open(uri: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)))
        } catch (e: ActivityNotFoundException) {
            report(noApp)
        }
    }

    EventPageScreen(
        drawn,
        EventPageCallbacks(
            onBack = navigation.onBack,
            onAction = { action ->
                when (action) {
                    is EventPage.Action.Join -> open(action.url)
                    is EventPage.Action.OpenLink -> open(action.url)
                    is EventPage.Action.Directions -> open(action.mapsUri)
                    is EventPage.Action.MailGuests -> navigation.onMail(action.addresses, action.subject)
                    is EventPage.Action.SourceMail ->
                        scope.launch {
                            report(
                                navigation.onOpenMessage(action.messageId),
                            )
                        }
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
                    is EventPage.StatusAction.OpenInvitations -> navigation.onOpenInvitations(action.objectId)
                }
            },
            onMenu = { kind ->
                val page = (view as? EventPageView.Shown)?.page
                when (kind) {
                    EventPage.MenuEntry.Kind.ShowInCalendar ->
                        page?.let {
                            val shown = (phase as? EventPageStore.Phase.Shown)?.subject as? EventPageSubject.Event
                            navigation.onShowInCalendar(it.firstDay, shown?.event?.let(EventKey::of) ?: key)
                        }
                    EventPage.MenuEntry.Kind.ShareAsText ->
                        page?.let {
                            val send =
                                Intent(
                                    Intent.ACTION_SEND,
                                ).setType("text/plain").putExtra(Intent.EXTRA_TEXT, it.shareText)
                            context.startActivity(Intent.createChooser(send, null))
                        }
                    EventPage.MenuEntry.Kind.MoveToCalendar -> showsMove = true
                    EventPage.MenuEntry.Kind.ShowAsFree -> ownSideWrite { ownSide.setFree(true) }
                    EventPage.MenuEntry.Kind.ShowAsBusy -> ownSideWrite { ownSide.setFree(false) }
                    EventPage.MenuEntry.Kind.Duplicate ->
                        editing.duplicatePrefill?.let {
                            navigation.onNewEvent(
                                it,
                                null,
                            )
                        }
                    EventPage.MenuEntry.Kind.Delete -> {
                        session.deleted.value = null
                        if (editingHolder.deleteWithUndo(editing, undoWindow)) {
                            leaving = true
                            navigation.onBack()
                        } else {
                            deleteAsked = true
                        }
                    }
                    // Left out of the menu until its action exists.
                    EventPage.MenuEntry.Kind.RemoveFromCalendar -> Unit
                }
            },
            onTurnOnNotifications = { target ->
                val shown = (phase as? EventPageStore.Phase.Shown)?.subject as? EventPageSubject.Event
                turnOn(target, shown?.event?.calendarId)
            },
            onRetry = { scope.launch { store.refresh() } },
            onAnswer = { reply ->
                // Which events the answer is for is the confirmation's to choose; it starts where the page says.
                val wholeSeries = (view as? EventPageView.Shown)?.page?.answersWholeSeriesFirst ?: true
                ownSideWrite { ownSide.answer(reply, wholeSeries) }
            },
            onSendAgain = ownSide::sendAgain,
            onSendOne = ownSide::sendLate,
            onChangeReminders = ownSide::editReminders,
            onEdit = { navigation.onEdit(key) },
        ),
        EventAnswerState(status, own.answering),
        deletedTitle = shownTitle,
        snackbar = pageSnackbar,
    )
    // A deletion lands on the connection's scope; whichever screen shows the page then leaves it and says so.
    LaunchedEffect(deleted) {
        val done = deleted as? EventPageEditing.DeleteResult.Deleted ?: return@LaunchedEffect
        session.deleted.value = null
        deleteAsked = false
        leaving = true
        editingHolder.say(CalendarEditing.Message(done.message, editingHolder.now()))
        navigation.onBack()
    }
    val question = if (deleteAsked) editing.deleteQuestion else null
    question?.let {
        EventQuestionDialog(
            it,
            busy = deleting,
            failure = (deleted as? EventPageEditing.DeleteResult.Failed)?.message,
            onAnswer = { mail, wholeSeries ->
                if (!session.deleting.value) {
                    session.deleting.value = true
                    session.deleted.value = null
                    editingHolder.launchWrite {
                        try {
                            session.deleted.value = editing.delete(mail, wholeSeries)
                        } finally {
                            session.deleting.value = false
                        }
                    }
                }
            },
            onCancel = { deleteAsked = false },
        )
    }

    own.asking?.let { asking ->
        ReplyConfirmationSheet(
            ReplySheetState(
                asking.confirmation,
                asking.wholeSeries,
                own.answering,
                ownSide.isOffline,
                own.failure,
                EventPage.reminderLine(
                    reminderObstacle,
                    ownSide.event?.let { calendarState.calendar(it.calendarId) },
                    1,
                    inSheet = true,
                ),
            ),
            initialNote = ownSide.note,
            colors = colors,
            callbacks =
                ReplySheetCallbacks(
                    onWholeSeries = ownSide::setWholeSeries,
                    onNote = { ownSide.note = it },
                    // On the connection's scope: an answer on its way lands whatever happens to this screen.
                    onSend = { reminder, sendReply, markRead ->
                        editingHolder.launchWrite { ownSide.confirm(reminder, sendReply, markRead) }
                    },
                    onCancel = ownSide::cancel,
                ),
        )
    }
    val event = ownSide.event
    val remindersEdit = own.reminders
    if (remindersEdit != null && event != null) {
        RemindersSheet(
            RemindersSheetState(
                remindersEdit.reminders,
                event.allDay,
                event.isRecurring,
                own.saving,
                remindersEdit.failure,
            ),
            words = { EventPage.reminderText(it, clock, now.atZone(zone).toLocalDate(), event.allDay) },
            onChange = ownSide::changeReminders,
            onDone = { editingHolder.launchWrite { ownSide.saveReminders() } },
            onClose = ownSide::closeReminders,
        )
    }
    if (showsMove && event != null) {
        MovePickerDialog(
            calendars = ownSide.moveTargets,
            current = event.calendarId,
            onPick = { target ->
                showsMove = false
                ownSideWrite { ownSide.move(target.id) }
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
                    // Only the phone's own queue changes, so the page can leave at once.
                    editingHolder.launchWrite { store.discardQueued(uid) }
                    navigation.onBack()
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
internal fun ReplyConfirmationSheet(
    state: ReplySheetState,
    initialNote: String,
    colors: CalendarColors,
    callbacks: ReplySheetCallbacks,
) {
    val sheet = rememberHeldSheetState(state.busy, setOf(SheetValue.Hidden, SheetValue.Expanded))
    ModalBottomSheet(onDismissRequest = callbacks.onCancel, sheetState = sheet) {
        ReplyConfirmationContent(state, initialNote, colors, callbacks)
    }
}

/** The reminders' Change list over the page: it closes once the server took the list, and is held while it is on its way. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RemindersSheet(
    state: RemindersSheetState,
    words: (com.frederikberg.mailverdict.contract.EventReminder) -> String,
    onChange: (List<com.frederikberg.mailverdict.contract.EventReminder>) -> Unit,
    onDone: () -> Unit,
    onClose: () -> Unit,
) {
    val sheet =
        rememberHeldSheetState(state.busy, setOf(SheetValue.Hidden, SheetValue.PartiallyExpanded, SheetValue.Expanded))
    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheet) {
        RemindersContent(state, words, onChange, onDone, onClose, Modifier.padding(bottom = 8.dp))
    }
}

/**
 * A sheet that cannot be swiped away while [busy]. The state is made once for the sheet's life: one that read
 * [busy] through a new lambda on every recomposition would be made again each time, and the platform sheet's scrim
 * keeps following the first one, so after a rotation the page behind showed undimmed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun rememberHeldSheetState(
    busy: Boolean,
    enabledValues: Set<SheetValue>,
): SheetState {
    val held by rememberUpdatedState(busy)
    val confirm = remember { { value: SheetValue -> value != SheetValue.Hidden || !held } }
    return rememberBottomSheetState(SheetValue.Hidden, enabledValues, confirm)
}

/** The invitation's mail as answering needs it: read for whether it is unread, marked read through the mail actions' one queue. */
internal fun invitationMail(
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
