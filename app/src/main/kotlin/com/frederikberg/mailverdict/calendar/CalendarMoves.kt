package com.frederikberg.mailverdict.calendar

import android.content.Context
import androidx.core.content.edit
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.kit.calendar.ApiCalendarMoveBackend
import com.frederikberg.mailverdict.kit.calendar.CalendarMoveBackend
import com.frederikberg.mailverdict.kit.calendar.CalendarMoveOutcome
import com.frederikberg.mailverdict.kit.calendar.CalendarMoveStore
import com.frederikberg.mailverdict.kit.calendar.CalendarViewChoice
import com.frederikberg.mailverdict.kit.calendar.CalendarViewMemory
import com.frederikberg.mailverdict.kit.calendar.EventKey
import com.frederikberg.mailverdict.kit.calendar.EventQuestion
import com.frederikberg.mailverdict.kit.session.Connection
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.Instant

/** The view chosen last, kept on this phone; a fixture run starts from the List every time. */
class AndroidCalendarViewMemory(
    context: Context,
    fixtureMode: Boolean,
) : CalendarViewMemory {
    private val prefs =
        context.getSharedPreferences(if (fixtureMode) FIXTURE_FILE else FILE, Context.MODE_PRIVATE).also {
            if (fixtureMode) it.edit { clear() }
        }

    override fun read(): Pair<String?, String?> = prefs.getString(VIEW, null) to prefs.getString(DAY_VIEW, null)

    override fun write(
        view: String,
        dayView: String,
    ) {
        prefs.edit {
            putString(VIEW, view)
            putString(DAY_VIEW, dayView)
        }
    }

    private companion object {
        const val FILE = "calendar_views"
        const val FIXTURE_FILE = "calendar_views-fixture"
        const val VIEW = "view"
        const val DAY_VIEW = "day_view"
    }
}

/** Which view [connection]'s calendar shows; kept with the connection, so a rotation keeps a step into a day. */
fun AppGraph.calendarViews(
    connection: Connection,
    context: Context,
): CalendarViewChoice =
    connectionStores.get(connection, CalendarViewChoice::class) {
        CalendarViewChoice(AndroidCalendarViewMemory(context.applicationContext, fixtureMode))
    }

/**
 * Moving events in a connection's grids: the drop, the one question it may ask (kept here, so a rotation keeps it
 * open), and the words after it, said on the calendar's screen with Undo while the move can be taken back. Every
 * write (the move, the answered question, Undo) runs through [CalendarEditing.launchWrite], on the connection's scope,
 * so a move under way lands whatever happens to the screen, and the screen reads its outcome from this state.
 */
class CalendarMoves(
    val store: CalendarMoveStore,
    private val editing: CalendarEditing,
) {
    /** A drop waiting for the person's answer to its question; [busy] while the answer is on its way. */
    data class Asking(
        val event: EventInstanceOut,
        val start: Instant,
        val end: Instant,
        val question: EventQuestion,
        val busy: Boolean = false,
        val failure: String? = null,
    )

    private val _asking = MutableStateFlow<Asking?>(null)
    val asking: StateFlow<Asking?> = _asking.asStateFlow()

    /** What the question still open will be answered with: true once the move is taken, false on Cancel. */
    private var answered: CompletableDeferred<Boolean>? = null

    /**
     * [event] dropped at [start]: saved at once, or asked about first. Returns whether the move is made: at once true,
     * after a question once it is answered (true) or cancelled (false).
     */
    suspend fun drop(
        event: EventInstanceOut,
        start: Instant,
        end: Instant,
    ): Boolean {
        val question = store.question(event, start, end)
        if (question == null) {
            editing.launchWrite { say(store.move(event, start, end)) }
            return true
        }
        val waiting = CompletableDeferred<Boolean>()
        answered = waiting
        _asking.value = Asking(event, start, end, question)
        return waiting.await()
    }

    /** The question answered: it stays, busy, until the server took the move, and says a refusal in itself. */
    fun answer(
        mail: Boolean,
        wholeSeries: Boolean,
    ) {
        val asking = _asking.value ?: return
        if (asking.busy) return
        _asking.value = asking.copy(busy = true, failure = null)
        editing.launchWrite {
            val outcome = store.move(asking.event, asking.start, asking.end, asking.question, mail, wholeSeries)
            if (outcome.failed) {
                _asking.value = asking.copy(busy = false, failure = outcome.message)
            } else {
                _asking.value = null
                answered?.complete(true)
                say(outcome)
            }
        }
    }

    /** Cancel on the question: the event goes back where it was, nothing is sent. */
    fun cancel() {
        val asking = _asking.value ?: return
        if (asking.busy) return
        store.withdraw(EventKey.of(asking.event))
        _asking.value = null
        answered?.complete(false)
    }

    /** Why a lift did not happen: nothing failed and nothing was lost, so the sentence goes by itself. */
    fun refuse(text: String) {
        editing.say(CalendarEditing.Message(text, editing.now()))
    }

    private fun say(outcome: CalendarMoveOutcome) {
        val record = outcome.undo
        editing.say(
            CalendarEditing.Message(
                outcome.message,
                editing.now(),
                undo = record?.let { moved -> suspend { editing.launchWrite { say(store.undo(moved)) } } },
                refusal = outcome.failed,
            ),
        )
    }
}

fun AppGraph.calendarMoves(connection: Connection): CalendarMoves =
    connectionStores.get(connection, CalendarMoves::class) {
        val editing = calendarEditing(connection)
        val backend = calendarBackend(connection) as? CalendarMoveBackend ?: ApiCalendarMoveBackend(connection.api)
        val store = CalendarMoveStore(calendarStore(connection), backend, editing.clock, calendarClock)
        CalendarMoves(store, editing)
    }
