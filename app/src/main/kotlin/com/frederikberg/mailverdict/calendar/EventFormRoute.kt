package com.frederikberg.mailverdict.calendar

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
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
import kotlinx.coroutines.launch
import java.time.ZoneId

/**
 * The event form of the screen [id], wired to the connection's editing: the store outlives a rotation, its
 * draft the process. A save or a confirmed Discard closes the form; a save leaves its sentence for the screen
 * below, and a form opened from the quick sheet empties the line it came from.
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
    val store = remember(id) { editing.form(id, mode) }
    val state by store.state.collectAsState()
    val calendar by graph.calendarStore(connection).state.collectAsState()
    val scope = rememberCoroutineScope()
    val clock = editing.clock()
    val today = graph.calendarClock().atZone(ZoneId.systemDefault()).toLocalDate()
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { scope.launch { store.flushDraft() } }
    val finish = { message: String? ->
        editing.releaseForm(id)
        message?.let { editing.say(CalendarEditing.Message(it)) }
        onClose()
    }
    val form = state.form
    val view = EventFormView.of(store, state, calendar, clock, today, editing.clock24)
    EventFormScreen(
        view,
        EventFormCallbacks(
            onClose = {
                scope.launch {
                    store.discard()
                    finish(null)
                }
            },
            onSave = {
                scope.launch {
                    store.save()?.let { outcome ->
                        if (fromQuick) editing.formFromQuickSaved()
                        finish(outcome.message)
                    }
                }
            },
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
    )
    state.question?.let { question ->
        EventQuestionDialog(
            question,
            busy = state.isSaving,
            failure = null,
            onAnswer = { mail, wholeSeries ->
                scope.launch {
                    store.answer(mail, wholeSeries)?.let { outcome ->
                        if (fromQuick) editing.formFromQuickSaved()
                        finish(outcome.message)
                    }
                }
            },
            onCancel = store::cancelQuestion,
        )
    }
}
