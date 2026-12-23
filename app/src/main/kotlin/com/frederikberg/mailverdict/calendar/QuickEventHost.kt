package com.frederikberg.mailverdict.calendar

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.compose.composeArea
import com.frederikberg.mailverdict.contacts.contactStore
import com.frederikberg.mailverdict.kit.calendar.CalendarClock
import com.frederikberg.mailverdict.kit.calendar.EventForm
import com.frederikberg.mailverdict.kit.calendar.EventPage
import com.frederikberg.mailverdict.kit.calendar.GuestPicker
import com.frederikberg.mailverdict.kit.calendar.QuickEventStore
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.push.rememberReminderObstacle
import java.time.ZoneId

/**
 * The quick sheet over whatever is on screen, once for the whole app: opened from the calendar's create button,
 * a person's page, a mail, the launcher. Its store is the connection's, so a rotation finds the sheet with
 * everything typed; a sheet open when the process ended comes back on the next start with its line.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickEventSheetHost(
    graph: AppGraph,
    connection: Connection,
    /** More: the full form with everything so far, and the mail it is made from. */
    onMore: (EventForm, sourceMessageId: String?) -> Unit,
) {
    val editing = remember(connection) { graph.calendarEditing(connection) }
    val context = LocalContext.current
    editing.clock24 = DateFormat.is24HourFormat(context)
    val store by editing.quick.collectAsState()
    var wasOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(store) { if (store != null) wasOpen = true }
    LaunchedEffect(Unit) { if (wasOpen && editing.quick.value == null) editing.openQuick(QuickEventStore.Context()) }
    val shown = store ?: return
    val close = {
        wasOpen = false
        editing.closeQuick()
    }
    // Opened whole, never at half the window: on a phone on its side half the window is less than the line needs.
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = close, sheetState = sheet) {
        QuickSheet(graph, connection, editing, shown, editing.clock(), editing.clock24) {
            onMore(shown.prefill, shown.state.value.context.sourceMessageId)
            wasOpen = false
            editing.handQuickToForm()
        }
    }
}

/** The sheet's content wired to [store]; Guests shows the picker in its place. */
@Composable
private fun QuickSheet(
    graph: AppGraph,
    connection: Connection,
    editing: CalendarEditing,
    store: QuickEventStore,
    clock: CalendarClock,
    clock24: Boolean,
    onMore: () -> Unit,
) {
    val state by store.state.collectAsState()
    val calendar by graph.calendarStore(connection).state.collectAsState()
    val today = graph.calendarClock().atZone(ZoneId.systemDefault()).toLocalDate()
    val obstacle = rememberReminderObstacle(graph)
    val view =
        remember(state, calendar, obstacle) {
            QuickSheetView.of(
                store,
                state,
                obstacle,
            ) { reminder, allDay -> EventPage.reminderText(reminder, clock, today, allDay) }
        }
    var guests by rememberSaveable { mutableStateOf(false) }
    if (guests) {
        val picker = remember { GuestPicker(view.form.guests) { store.setGuests(it) } }
        val pickerState by picker.state.collectAsState()
        var query by rememberSaveable { mutableStateOf("") }
        val calendarId = view.form.calendarId
        GuestPickerContent(
            picker,
            pickerState,
            query,
            { query = it },
            rememberGuestSuggestions(graph, connection, query),
            store.invitationsFrom,
            calendarId?.let { calendar.calendar(it)?.displayName },
            onBack = { guests = false },
            modifier = Modifier.padding(bottom = 16.dp),
        )
        return
    }
    BackHandler(enabled = state.activeChip != null) { store.closeChip() }
    QuickEventContent(
        view,
        QuickSheetCallbacks(
            onLine = store::setLine,
            // Writes run on the connection's scope: an add under way lands whatever happens to the sheet.
            onAdd = { editing.launchWrite { store.add() } },
            onTakeBack = store::takeBack,
            onChip = { chip ->
                when (chip) {
                    QuickEventStore.Chip.Guests -> guests = true
                    QuickEventStore.Chip.More -> onMore()
                    else -> store.toggleChip(chip)
                }
            },
            onCloseChip = store::closeChip,
            onPickDay = store::pickDay,
            onPickTime = store::pickTime,
            onPickAllDay = store::pickAllDay,
            onPickLength = store::pickLength,
            onPickCalendar = store::pickCalendar,
            onPickReminders = store::pickReminders,
            onPickRepeat = store::pickRepeat,
            onInvite = store::invitePerson,
            onUseEarlier = store::useEarlierDraft,
            onDismissEarlier = store::dismissEarlierDraft,
            onUndoDismissEarlier = store::undoDismissEarlier,
            onUndo = { editing.launchWrite { store.undo() } },
        ),
        rememberCalendarColors(),
        clock24,
    )
    state.question?.let { question ->
        EventQuestionDialog(
            question,
            busy = state.isAdding,
            failure = null,
            onAnswer = { mail, _ -> editing.launchWrite { store.answer(mail) } },
            onCancel = store::cancelQuestion,
        )
    }
}

/**
 * Who a guest field suggests for [query]: the person's contacts first, then people from their mail, through the
 * composer's own recipient search.
 */
@Composable
fun rememberGuestSuggestions(
    graph: AppGraph,
    connection: Connection,
    query: String,
): List<GuestSuggestion> {
    val scope = rememberCoroutineScope()
    val search = remember(connection) { graph.composeArea(connection).suggestions(scope) }
    val hits by search.hits.collectAsState()
    LaunchedEffect(query) { search.query(query) }
    val contacts = remember(connection) { graph.contactStore(connection) }
    LaunchedEffect(contacts) { contacts.start() }
    val book by contacts.state.collectAsState()
    return remember(query, hits, book) {
        val contacts =
            if (query.isBlank()) {
                emptyList()
            } else {
                book.book
                    .search(query)
                    .flatMap { match ->
                        match.contact.emails.map { GuestSuggestion(match.contact.summary, it.email, true) }
                    }.take(6)
            }
        val known = contacts.map { it.email.lowercase() }.toSet()
        contacts +
            hits.filter { it.email.lowercase() !in known }.map {
                GuestSuggestion(
                    it.name.ifEmpty { null },
                    it.email,
                    false,
                )
            }
    }
}
