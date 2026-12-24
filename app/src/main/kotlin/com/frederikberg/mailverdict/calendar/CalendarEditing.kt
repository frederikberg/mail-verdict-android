package com.frederikberg.mailverdict.calendar

import android.view.accessibility.AccessibilityManager
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.contacts.showRefusal
import com.frederikberg.mailverdict.kit.calendar.CalendarClock
import com.frederikberg.mailverdict.kit.calendar.CalendarStore
import com.frederikberg.mailverdict.kit.calendar.EventDraftStorage
import com.frederikberg.mailverdict.kit.calendar.EventFormStore
import com.frederikberg.mailverdict.kit.calendar.EventOwnSideStore
import com.frederikberg.mailverdict.kit.calendar.EventPageEditing
import com.frederikberg.mailverdict.kit.calendar.EventPageStore
import com.frederikberg.mailverdict.kit.calendar.FileEventDrafts
import com.frederikberg.mailverdict.kit.calendar.MemoryEventDrafts
import com.frederikberg.mailverdict.kit.calendar.QuickEventStore
import com.frederikberg.mailverdict.kit.calendar.dropQuickLine
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.maillist.serverDirectory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/**
 * Creating and changing events for one sign-in: the quick sheet that is open, the event forms that are open,
 * their drafts, the event pages on the back stack with what the person is answering or changing there, and the
 * sentence a closed sheet or form leaves behind. Kept with the connection, so what the person typed or set
 * outlives a rotation and the screen that showed it, and an answer on its way still lands; the drafts on disk
 * outlive the process.
 */
class CalendarEditing(
    val calendar: CalendarStore,
    val drafts: EventDraftStorage,
    private val scope: CoroutineScope,
    val now: () -> Instant,
) {
    /**
     * One event page on the back stack: what it shows, the answer or own-side change the person is making there, and
     * a deletion on its way with how it ended, so the screen that shows the page when it lands acts on it.
     */
    class PageSession(
        val page: EventPageStore,
        val ownSide: EventOwnSideStore,
    ) {
        val deleting = MutableStateFlow(false)
        val deleted = MutableStateFlow<EventPageEditing.DeleteResult?>(null)
    }

    /** The phone's clock style, as the screen on show last read it from the system. */
    @Volatile
    var clock24: Boolean = true

    val clock: () -> CalendarClock = { CalendarClock(ZoneId.systemDefault(), clock24) }

    /**
     * What a closed sheet or form leaves to say, with Undo for a while counted from [at], when the thing it tells of
     * happened; a [refusal] the person must read stays until they close it, however long it waited.
     */
    data class Message(
        val text: String,
        val at: Instant,
        val undo: (suspend () -> Unit)? = null,
        val refusal: Boolean = false,
        /** Whether [undo] can still take it back; once not (a held delete already sent), the sentence is not said. */
        val undoable: () -> Boolean = { true },
    )

    private val _quick = MutableStateFlow<QuickEventStore?>(null)

    /** The quick sheet on screen; null while none is. */
    val quick: StateFlow<QuickEventStore?> = _quick.asStateFlow()

    private val _message = MutableStateFlow<Message?>(null)

    /** The sentence waiting to be said by the next screen that shows: kept until one takes it. */
    val message: StateFlow<Message?> = _message.asStateFlow()

    /** The screen on show took [message] to say it; false when another screen took it first. */
    fun took(message: Message): Boolean = _message.compareAndSet(message, null)

    /** The screen saying [message] stopped being in front before the person saw it through: it waits again, unless a newer one came. */
    fun giveBack(message: Message) {
        _message.compareAndSet(null, message)
    }

    private val forms = HashMap<String, EventFormStore>()

    private val pages = HashMap<String, PageSession>()

    /** The page of the screen [id], built by [build] on first use and kept until [releasePage]. */
    @Synchronized
    fun page(
        id: String,
        build: (CoroutineScope) -> PageSession,
    ): PageSession = pages.getOrPut(id) { build(scope) }

    /** The page's screen left the back stack. */
    @Synchronized
    fun releasePage(id: String) {
        pages.remove(id)
    }

    /** Opens the quick sheet for [context]; a sheet already open stays as it is. */
    fun openQuick(context: QuickEventStore.Context) {
        if (_quick.value != null) return
        val store = QuickEventStore(context, calendar, drafts, scope, now, clock)
        _quick.value = store
        scope.launch { store.open() }
    }

    /** The sheet closed: its line is written down, and an add it can still take back is said with Undo. */
    fun closeQuick() {
        val store = _quick.value ?: return
        _quick.value = null
        scope.launch {
            store.flushDraft()
            val added = store.state.value.added
            if (added != null && added.canUndo) say(Message(added.message, added.at, undo = { store.undo() }))
        }
    }

    /** The sheet whose line went on to the full form with More: once the form saves, the line's work is done. */
    private var handedToForm: QuickEventStore? = null

    /** More: the sheet closes, its line kept, and the form opens with everything so far. */
    fun handQuickToForm() {
        handedToForm = _quick.value
        closeQuick()
    }

    /**
     * The form opened from the sheet closed without a save: the sheet comes back as it was, line and choices. After
     * the app's process ended no sheet was handed over; a sheet opens anew and its kept draft brings the line back.
     */
    fun backToQuick() {
        val store = handedToForm
        handedToForm = null
        if (_quick.value != null) return
        if (store != null) _quick.value = store else openQuick(QuickEventStore.Context())
    }

    /**
     * The form opened from the sheet was saved, or discarded with its question: the line it came from empties, so
     * the next sheet opens empty. After the app's process ended no sheet holds the line, and its kept draft goes.
     * Returns once that is done, on the connection's scope whatever happens to the caller: a form that closes only
     * then leaves no moment for + to open a sheet that reads the line again.
     */
    suspend fun formFromQuickFinished() {
        val store = handedToForm
        handedToForm = null
        scope
            .launch {
                when {
                    store != null -> store.formFinished()
                    _quick.value == null -> drafts.dropQuickLine()
                }
            }.join()
    }

    /**
     * The form for the screen [id], built on first use and kept until [releaseForm]; [resumed] when the screen came
     * back after the process ended, so the form's own draft is what it shows.
     */
    @Synchronized
    fun form(
        id: String,
        mode: EventFormStore.Mode,
        resumed: Boolean = false,
    ): EventFormStore =
        forms.getOrPut(id) {
            EventFormStore(mode, calendar, drafts, scope, now, clock, resumed = resumed).also {
                scope.launch { it.open() }
            }
        }

    /** The form left the screen for good: saved, discarded, or the screen gone from the back stack. */
    @Synchronized
    fun releaseForm(id: String) {
        forms.remove(id)?.let { form -> scope.launch { form.flushDraft() } }
    }

    /** Runs [write] on the connection's scope: a write started on a screen lands whatever happens to that screen. */
    fun launchWrite(write: suspend () -> Unit) {
        scope.launch { write() }
    }

    fun say(message: Message) {
        _message.value = message
    }

    /**
     * Delete without a question (an event outside a series that mails nobody): the event leaves every view at once
     * and "Deleted: <event>" is said with Undo for [windowMs]; the delete reaches the server once that time is over
     * and no Undo came, or as soon as the app leaves the front, and a refusal then brings the event back and is said
     * ([CalendarStore.deleteRefusals]). False where Delete asks first.
     */
    fun deleteWithUndo(
        editing: EventPageEditing,
        windowMs: Long,
    ): Boolean {
        val objectId = editing.objectId ?: return false
        val words = editing.deleteWithUndo(windowMs) ?: return false
        say(
            Message(
                words,
                now(),
                undo = { calendar.undoDelete(objectId) },
                undoable = { calendar.canUndoDelete(objectId) },
            ),
        )
        return true
    }

    init {
        scope.launch { calendar.deleteRefusals.collect(::sayRefusal) }
    }

    /** A refusal from a calendar write, kept for the calendar screen that shows next, which says it until it is closed. */
    fun sayRefusal(refusal: String?) {
        refusal?.let { say(Message(it, now(), refusal = true)) }
    }
}

/** The editing of [connection]'s calendar; its drafts live beside the calendar's copy and go with it on sign-out, a fixture run keeps them in memory. */
fun AppGraph.calendarEditing(connection: Connection): CalendarEditing =
    connectionStores.get(connection, CalendarEditing::class) { scope ->
        val drafts =
            if (fixtureMode) {
                MemoryEventDrafts()
            } else {
                FileEventDrafts(File(File(calendarRoot, serverDirectory(connection.serverUrl)), "drafts"))
            }
        CalendarEditing(calendarStore(connection), drafts, scope, calendarClock)
    }

/**
 * Says the editing's waiting sentence on [host] while this screen shows: once, with Undo where it can still be
 * taken back, and an Undo pressed runs on the connection's scope.
 */
@Composable
fun CalendarMessages(
    editing: CalendarEditing,
    host: SnackbarHostState,
    undoLabel: String,
    /** False while the screen is leaving: what it leaves to say is for the screen below. */
    enabled: Boolean = true,
) {
    val message by editing.message.collectAsState()
    val window = rememberUndoWindowMs()
    CalendarMessages(message, { editing.took(it) }, editing::giveBack, { it.refusal }, enabled) { shown ->
        val undo = shown.undo
        // Its Undo already out of reach (a held delete sent when the app left the front): nothing left to offer.
        if (undo != null && !shown.undoable()) return@CalendarMessages
        val left = window - Duration.between(shown.at, editing.now()).toMillis()
        if (host.sayCalendarMessage(shown.text, undo?.let { undoLabel }, shown.refusal, left) && undo != null) {
            editing.launchWrite { undo() }
        }
    }
}

/**
 * How long an Undo is offered, counted from the change it takes back: a long snackbar's ten seconds, three times
 * that while TalkBack explores the screen by touch (reaching the button by swiping takes far longer than a tap, the
 * iPhone's rule under VoiceOver), and stretched further where the system's accessibility timeout asks for more. The
 * snackbar itself is a polite live region, so TalkBack reads the sentence and its Undo as it appears.
 */
@Composable
fun rememberUndoWindowMs(): Long {
    val accessibility = LocalAccessibilityManager.current
    val exploring = rememberTouchExploration()
    return remember(accessibility, exploring) {
        val base = if (exploring) UNDO_WINDOW_MS * ASSISTIVE_STRETCH else UNDO_WINDOW_MS
        accessibility?.calculateRecommendedTimeoutMillis(
            base,
            containsIcons = true,
            containsText = true,
            containsControls = true,
        ) ?: base
    }
}

/** Whether a screen reader explores the screen by touch now (TalkBack), followed as it is turned on or off. */
@Composable
private fun rememberTouchExploration(): Boolean {
    val manager = LocalContext.current.getSystemService(AccessibilityManager::class.java) ?: return false
    var exploring by remember(manager) { mutableStateOf(manager.isTouchExplorationEnabled) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { exploring = it }
        manager.addTouchExplorationStateChangeListener(listener)
        exploring = manager.isTouchExplorationEnabled
        onDispose { manager.removeTouchExplorationStateChangeListener(listener) }
    }
    return exploring
}

private const val UNDO_WINDOW_MS = 10_000L

/** How many times longer an Undo stands while TalkBack explores by touch. */
private const val ASSISTIVE_STRETCH = 3

/**
 * Says each [message] once, while this screen is the one in front (its lifecycle resumed: a screen leaving or still
 * arriving says nothing, so the sentence is for the one that shows) and [enabled]: [take] takes it out of where it
 * waits and [say] shows it to its end. Taking it does not cut it short. A newer message replaces one on show,
 * except that a message the person must close ([mustBeClosed], a refusal) is not replaced by one that need not be:
 * that one waits until it is closed. A message cut short because this screen stopped being in front (rotated,
 * left, the phone asleep) goes back to wait through [giveBack], so the screen in front next says it again.
 * Every calendar screen that tells the person what a tap did says it through this.
 */
@Composable
fun <T : Any> CalendarMessages(
    message: T?,
    take: (T) -> Unit,
    giveBack: (T) -> Unit,
    mustBeClosed: (T) -> Boolean,
    enabled: Boolean = true,
    say: suspend (T) -> Unit,
) {
    val current by rememberUpdatedState(message)
    val taking by rememberUpdatedState(take)
    val givingBack by rememberUpdatedState(giveBack)
    val closing by rememberUpdatedState(mustBeClosed)
    val saying by rememberUpdatedState(say)
    val stage by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val inFront = enabled && stage.isAtLeast(Lifecycle.State.RESUMED)
    // Bumped when a message on show ends, so one that waited behind it is looked at again.
    val ended = remember { mutableIntStateOf(0) }
    // Keyed on whether this screen may speak, never on the message: keyed on the message, taking it would end the
    // effect, and the snackbar with it, a frame after it showed.
    LaunchedEffect(inFront) {
        if (!inFront) return@LaunchedEffect
        var onShow: Pair<T, Job>? = null
        var replaced: T? = null
        snapshotFlow { current to ended.intValue }.collect { (next, _) ->
            // Until the next recomposition [current] can still be the message this screen already took.
            if (next == null || next === onShow?.first) return@collect
            onShow?.let { (shown, job) ->
                if (job.isActive) {
                    if (closing(shown) && !closing(next)) return@collect
                    replaced = shown
                    job.cancelAndJoin()
                }
            }
            taking(next)
            val job =
                launch {
                    try {
                        saying(next)
                    } catch (e: CancellationException) {
                        // A newer message cancels this one on purpose; anything else is this screen leaving the front.
                        if (replaced !== next) givingBack(next)
                        throw e
                    }
                    ended.intValue++
                }
            onShow = next to job
        }
    }
}

/**
 * Shows one calendar sentence on this host and answers whether its Undo was pressed: with Undo it stays, with its X,
 * for the [undoLeftMs] left of its window and is not said at all once that has passed (whatever it took back is
 * then past taking back); a [refusal] the person must read stays until closed; anything else goes by itself.
 */
suspend fun SnackbarHostState.sayCalendarMessage(
    text: String,
    undoLabel: String?,
    refusal: Boolean = false,
    undoLeftMs: Long = 0,
): Boolean {
    if (refusal) {
        showRefusal(text)
        return false
    }
    if (undoLabel == null) {
        showSnackbar(text, withDismissAction = true, duration = SnackbarDuration.Short)
        return false
    }
    if (undoLeftMs <= 0) return false
    val result =
        withTimeoutOrNull(undoLeftMs) {
            showSnackbar(
                text,
                actionLabel = undoLabel,
                withDismissAction = true,
                duration = SnackbarDuration.Indefinite,
            )
        }
    return result == SnackbarResult.ActionPerformed
}
