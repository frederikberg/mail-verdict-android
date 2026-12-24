package com.frederikberg.mailverdict.contacts

import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.calendar.CalendarEditing
import com.frederikberg.mailverdict.calendar.CalendarMessages
import com.frederikberg.mailverdict.calendar.rememberUndoWindowMs
import com.frederikberg.mailverdict.calendar.sayCalendarMessage
import com.frederikberg.mailverdict.kit.session.Connection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant

/**
 * What a contacts write leaves to say ("Added to Climbing", with Undo), kept with the connection as the calendar's
 * sentences are: the write and its Undo run on the connection's scope, and the sentence waits for the contacts
 * screen in front, so a rotation or a screen left and come back to says it again for what is left of its window.
 */
class ContactMessages(
    private val scope: CoroutineScope,
    val now: () -> Instant,
) {
    private val _message = MutableStateFlow<CalendarEditing.Message?>(null)

    /** The sentence waiting to be said by the next contacts screen that shows: kept until one takes it. */
    val message: StateFlow<CalendarEditing.Message?> = _message.asStateFlow()

    fun say(message: CalendarEditing.Message) {
        _message.value = message
    }

    fun took(message: CalendarEditing.Message): Boolean = _message.compareAndSet(message, null)

    /** The screen saying [message] left the front before the person saw it through: it waits again, unless a newer one came. */
    fun giveBack(message: CalendarEditing.Message) {
        _message.compareAndSet(null, message)
    }

    /** Runs [write] on the connection's scope: a write started on a screen lands, and is said, whatever happens to that screen. */
    fun launchWrite(write: suspend () -> Unit) {
        scope.launch { write() }
    }
}

/** The contacts sentences of [connection]. */
fun AppGraph.contactMessages(connection: Connection): ContactMessages =
    connectionStores.get(connection, ContactMessages::class) { scope -> ContactMessages(scope, Instant::now) }

/**
 * Says [messages]' waiting sentence on [host] while this screen shows, through the calendar's one rule: an Undo for
 * what is left of its window counted from the write, a refusal until closed (with its Undo, when the write reached
 * some contacts: the person reads which kept their old state before taking the rest back).
 */
@Composable
fun ContactMessages(
    messages: ContactMessages,
    host: SnackbarHostState,
    undoLabel: String,
) {
    val message by messages.message.collectAsState()
    val window = rememberUndoWindowMs()
    CalendarMessages(message, { messages.took(it) }, messages::giveBack, { it.refusal }) { shown ->
        val undo = shown.undo
        val pressed =
            if (shown.refusal) {
                host.showRefusal(shown.text, undo?.let { undoLabel }) == SnackbarResult.ActionPerformed
            } else {
                val left = window - Duration.between(shown.at, messages.now()).toMillis()
                host.sayCalendarMessage(shown.text, undo?.let { undoLabel }, undoLeftMs = left)
            }
        if (pressed && undo != null) messages.launchWrite { undo() }
    }
}
