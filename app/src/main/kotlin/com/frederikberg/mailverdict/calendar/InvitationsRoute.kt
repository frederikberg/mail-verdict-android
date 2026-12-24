package com.frederikberg.mailverdict.calendar

import android.text.format.DateFormat
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contacts.showRefusal
import com.frederikberg.mailverdict.kit.calendar.EventKey
import com.frederikberg.mailverdict.kit.calendar.EventPage
import com.frederikberg.mailverdict.kit.calendar.InvitationRow
import com.frederikberg.mailverdict.kit.calendar.InvitationsList
import com.frederikberg.mailverdict.kit.calendar.InvitationsStore
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.push.rememberReminderObstacle
import kotlinx.coroutines.launch
import java.time.ZoneId

/**
 * The invitations list of [connection]: the store and the answering are the connection's, so a write started here
 * lands whatever happens to the screen, and what it did is said by the screen that shows next.
 */
@Composable
fun InvitationsRoute(
    graph: AppGraph,
    connection: Connection,
    onBack: () -> Unit,
    onOpenEvent: (EventKey) -> Unit,
    /** The mail an invitation came in, in the reader; answers why it cannot be opened, or null once it is. */
    onOpenMessage: suspend (messageId: String) -> String?,
) {
    val store = remember(connection) { graph.invitationsStore(connection) }
    val calendar = remember(connection) { graph.calendarStore(connection) }
    val answers = remember(connection) { graph.invitationAnswers(connection) }
    val editing = remember(connection) { graph.calendarEditing(connection) }
    val context = LocalContext.current
    editing.clock24 = DateFormat.is24HourFormat(context)
    LaunchedEffect(store) {
        if (calendar.state.value.calendars == null) calendar.open()
        store.load()
    }
    val state by store.state.collectAsState()
    val calendarState by calendar.state.collectAsState()
    val answering by answers.answering.collectAsState()
    // Why a reminder chosen in the reply confirmation would not ring on this phone, as the event page says it.
    val reminderObstacle = rememberReminderObstacle(graph)
    val zone = remember { ZoneId.systemDefault() }
    val now = rememberNow(graph.calendarClock)
    val today = now.atZone(zone).toLocalDate()
    val format = rememberCalendarFormat(zone, today)
    val clock = remember(editing.clock24) { editing.clock() }
    val sections =
        remember(state.items, calendarState.calendars, calendarState.events, now, clock) {
            InvitationsList.sections(
                state.items,
                calendarState.calendars.orEmpty(),
                InvitationsList.places(calendarState.events.values.flatten()),
                now,
                clock,
            )
        }
    val saved = state.savedAtMs?.let(format::savedAt)
    val screen =
        InvitationsScreenState(
            phase =
                when {
                    state.hasList -> InvitationsScreenState.Phase.Shown
                    state.reading || state.failure == null -> InvitationsScreenState.Phase.Loading
                    else ->
                        InvitationsScreenState.Phase.Unavailable(
                            unreachable = state.failure == InvitationsStore.Failure.Unreachable,
                            message = (state.failure as? InvitationsStore.Failure.Failed)?.message,
                        )
                },
            sections = sections,
            offlineLine = saved?.takeIf { state.isOffline }?.let { stringResource(R.string.invitations_offline, it) },
            failedLine =
                saved?.takeIf { state.refreshFailed }?.let {
                    stringResource(
                        R.string.invitations_refresh_failed,
                        it,
                    )
                },
            unsupported = state.unsupported,
            offline = state.isOffline,
            busy = state.working + listOfNotNull(answering?.item?.item),
            pressed = answering?.let { it.item.item to it.reply.label },
            target = state.targetRow?.item,
            calendars = calendarState.calendars.orEmpty(),
        )
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val undoLabel = stringResource(R.string.invitations_undo)
    // What a write did, said once by this screen: Undo while it can be taken back; a refusal stays until closed.
    val window = rememberUndoWindowMs()
    CalendarMessages(state.message, store::took, store::giveBack, { it.failed }) { change ->
        val undoes = change.undo != null && !change.failed
        val left = window - (store.clockMs() - (change.atMs ?: store.clockMs()))
        if (snackbar.sayCalendarMessage(change.text, undoLabel.takeIf { undoes }, change.failed, left) && undoes) {
            store.launch { undo(change) }
        }
    }
    InvitationsScreen(
        screen,
        InvitationsCallbacks(
            onBack = onBack,
            onButton = { row, button ->
                when (button) {
                    is InvitationRow.Button.Answer -> answers.start(row.item, button.reply)
                    InvitationRow.Button.AcceptChange, InvitationRow.Button.ConfirmCancellation ->
                        store.launch { confirm(row.item) }
                    is InvitationRow.Button.OpenMail -> scope.launch { open(onOpenMessage, button.messageId, snackbar) }
                    InvitationRow.Button.NotNow -> store.launch { setAside(row.item) }
                    InvitationRow.Button.BringBack -> store.launch { setAside(row.item, false) }
                    // Asked in the screen's own calendar picker first.
                    InvitationRow.Button.AddToCalendar -> Unit
                }
            },
            onOpen = { row ->
                when (val opens = row.opens) {
                    is InvitationRow.Opens.Event -> onOpenEvent(opens.key)
                    is InvitationRow.Opens.Mail -> scope.launch { open(onOpenMessage, opens.messageId, snackbar) }
                    InvitationRow.Opens.Nothing -> Unit
                }
            },
            onSetAllAside = { store.launch { setAllAside() } },
            onBringAllBack = { store.launch { bringAllBack() } },
            onRetry = {
                store.launch {
                    refresh()
                    null
                }
            },
            onAddTo = { row, target -> store.launch { add(row.item, target.id, target.displayName) } },
            onTargetShown = store::targetShown,
        ),
        snackbar = snackbar,
    )
    val current = answering ?: return
    val own by current.ownSide.state.collectAsState()
    val asking = own.asking ?: return
    ReplyConfirmationSheet(
        ReplySheetState(
            asking.confirmation,
            asking.wholeSeries,
            own.answering,
            current.ownSide.isOffline,
            own.failure,
            EventPage.reminderLine(
                reminderObstacle,
                current.ownSide.event?.let { calendarState.calendar(it.calendarId) },
                1,
                inSheet = true,
            ),
        ),
        initialNote = current.ownSide.note,
        colors = rememberCalendarColors(),
        callbacks =
            ReplySheetCallbacks(
                onWholeSeries = current.ownSide::setWholeSeries,
                onNote = { current.ownSide.note = it },
                onSend = { reminder, sendReply, markRead ->
                    answers.confirm(current) { it.confirm(reminder, sendReply, markRead) }
                },
                onCancel = { answers.cancel(current) },
            ),
    )
}

private suspend fun open(
    onOpenMessage: suspend (String) -> String?,
    messageId: String,
    snackbar: SnackbarHostState,
) {
    onOpenMessage(messageId)?.let { snackbar.showRefusal(it) }
}
