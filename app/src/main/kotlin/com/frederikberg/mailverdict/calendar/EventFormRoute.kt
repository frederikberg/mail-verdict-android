package com.frederikberg.mailverdict.calendar

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.kit.calendar.EventFormStore
import com.frederikberg.mailverdict.kit.calendar.GuestPicker
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.push.rememberReminderObstacle
import kotlinx.coroutines.launch
import java.time.ZoneId

/**
 * The event form of the screen [id], wired to the connection's editing: the store outlives a rotation, its
 * draft the process. A save runs on the connection's scope, so it lands whatever happens to this screen, and the
 * screen that shows the form when it lands closes it ([EventFormStore.State.outcome]); the save leaves its sentence
 * for the screen below, and a form opened from the quick sheet empties the line it came from, as Discard does.
 * Closed with nothing changed, a form opened from the quick sheet goes back to the sheet with its line.
 */
@Composable
fun EventFormRoute(
    graph: AppGraph,
    connection: Connection,
    id: String,
    mode: EventFormStore.Mode,
    fromQuick: Boolean,
    onClose: () -> Unit,
) {
    val editing = remember(connection) { graph.calendarEditing(connection) }
    editing.clock24 = DateFormat.is24HourFormat(LocalContext.current)
    // Saved with the screen: true when this screen was shown before, so a form built anew for it (the process ended
    // in between) is the same form coming back. A rotation finds its store still held by the editing.
    var shownBefore by rememberSaveable { mutableStateOf(false) }
    val store = remember(id) { editing.form(id, mode, resumed = shownBefore) }
    LaunchedEffect(Unit) { shownBefore = true }
    val state by store.state.collectAsState()
    val calendar by graph.calendarStore(connection).state.collectAsState()
    val scope = rememberCoroutineScope()
    val clock = editing.clock()
    val today = graph.calendarClock().atZone(ZoneId.systemDefault()).toLocalDate()
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { scope.launch { store.flushDraft() } }
    val finish = { message: String? ->
        editing.releaseForm(id)
        message?.let { editing.say(CalendarEditing.Message(it, editing.now())) }
        onClose()
    }
    LaunchedEffect(state.outcome) {
        val outcome = state.outcome ?: return@LaunchedEffect
        if (fromQuick) editing.formFromQuickFinished()
        editing.releaseForm(id)
        // A new event is said as the quick sheet says it, with its Undo while nobody was mailed about it.
        val undo: (suspend () -> Unit)? = if (outcome.canUndo) ({ store.undoAdded(outcome) }) else null
        editing.say(CalendarEditing.Message(outcome.message, editing.now(), undo = undo))
        onClose()
    }
    val form = state.form
    val view =
        EventFormView.of(store, state, calendar, clock, today, editing.clock24, rememberReminderObstacle(graph))
    EventFormScreen(
        view,
        EventFormCallbacks(
            onClose = {
                scope.launch {
                    store.discard()
                    finish(null)
                    if (fromQuick) editing.backToQuick()
                }
            },
            // Discard in the form's question: what was typed goes, and so does the line it came from.
            onDiscard = {
                scope.launch {
                    store.discard()
                    finish(null)
                    if (fromQuick) editing.formFromQuickFinished()
                }
            },
            onSave = { editing.launchWrite { store.save() } },
            onTitle = store::setTitle,
            onPlace = store::setPlace,
            onNotes = { text -> store.update { it.copy(notes = text) } },
            onAllDay = store::setAllDay,
            onStart = { day, minute -> store.update { it.withStart(day, minute) } },
            onEnd = { day, minute -> store.update { it.withEnd(day, minute) } },
            onRepeat = { rule -> store.update { it.copy(rrule = rule) } },
            onCalendar = store::setCalendar,
            onFree = { free -> store.update { it.copy(free = free) } },
            // A reminder the event has already is not listed twice, however it was picked.
            onAddReminder = { reminder ->
                store.update { if (reminder in it.reminders) it else it.copy(reminders = it.reminders + reminder) }
            },
            onRemoveReminder = store::removeReminder,
            onRemoveGuest = store::removeGuest,
            onUndoRemoval = store::undoRemoval,
            onDiscardRestored = store::discardRestored,
            onUseEarlier = { scope.launch { store.useEarlierDraft() } },
            onDismissEarlier = { scope.launch { store.dismissEarlierDraft() } },
            onUndoDismissEarlier = { scope.launch { store.undoDismissEarlier() } },
        ),
        guestsPage = { onBack ->
            val picker = remember { GuestPicker(form.guests) { guests -> store.update { it.copy(guests = guests) } } }
            val pickerState by picker.state.collectAsState()
            var query by rememberSaveable { mutableStateOf("") }
            GuestPickerContent(
                picker,
                pickerState,
                query,
                { query = it },
                rememberGuestSuggestions(graph, connection, query),
                store.invitationsFrom,
                store.calendar(form.calendarId)?.displayName,
                onBack,
            )
        },
        fromQuick = fromQuick,
    )
    state.question?.let { question ->
        EventQuestionDialog(
            question,
            busy = state.isSaving,
            failure = null,
            onAnswer = { mail, wholeSeries -> editing.launchWrite { store.answer(mail, wholeSeries) } },
            onCancel = store::cancelQuestion,
        )
    }
}
