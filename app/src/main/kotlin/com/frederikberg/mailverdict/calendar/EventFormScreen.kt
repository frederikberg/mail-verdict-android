package com.frederikberg.mailverdict.calendar

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreInterceptKeyBeforeSoftKeyboard
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.EventReminder
import com.frederikberg.mailverdict.kit.calendar.CalendarColor
import com.frederikberg.mailverdict.kit.calendar.EventForm
import com.frederikberg.mailverdict.kit.calendar.EventFormStore
import com.frederikberg.mailverdict.kit.calendar.EventPage
import com.frederikberg.mailverdict.kit.calendar.ReminderPresets
import com.frederikberg.mailverdict.kit.calendar.RepeatRule
import com.frederikberg.mailverdict.ui.KeyboardLeavesTheWindowInPlace
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

object EventFormTags {
    const val SCREEN = "event-form"
    const val CLOSE = "event-form-close"
    const val SAVE = "event-form-save"
    const val TITLE = "event-form-title"
    const val ALL_DAY = "event-form-all-day"
    const val START_DAY = "event-form-start-day"
    const val START_TIME = "event-form-start-time"
    const val END_DAY = "event-form-end-day"
    const val END_TIME = "event-form-end-time"
    const val ENDS_BEFORE = "event-form-ends-before"
    const val REPEAT = "event-form-repeat"
    const val CALENDAR = "event-form-calendar"
    const val PLACE = "event-form-place"
    const val GUESTS = "event-form-guests"
    const val ADD_REMINDER = "event-form-add-reminder"
    const val SHOW_AS = "event-form-show-as"
    const val NOTES = "event-form-notes"
    const val BOTTOM_LINE = "event-form-bottom-line"
    const val BOTTOM_UNDO = "event-form-bottom-undo"
    const val RESTORED = "event-form-restored"
    const val RESTORED_DISCARD = "event-form-restored-discard"
    const val EARLIER = "event-form-earlier"
    const val EARLIER_USE = "event-form-earlier-use"
    const val EARLIER_REMOVE = "event-form-earlier-remove"
    const val DISCARD_QUESTION = "event-form-discard-question"
    const val DISCARD = "event-form-discard"
    const val CUSTOM_REPEAT = "event-form-custom-repeat"

    fun reminder(index: Int) = "event-form-reminder:$index"

    fun removeReminder(index: Int) = "event-form-remove-reminder:$index"

    fun option(text: String) = "event-form-option:$text"
}

/** Everything the form draws at one moment. */
data class EventFormView(
    val state: EventFormStore.State,
    val title: String,
    val isNew: Boolean,
    val whenText: EventFormStore.WhenText,
    val repeatText: String,
    val keepsUnknownRule: Boolean,
    val repeats: List<RepeatRule.Preset>,
    val calendars: List<CalendarResponse>,
    val calendar: CalendarResponse?,
    /** Each reminder of the event, in words. */
    val reminderLines: List<String>,
    /** The reminders to add, in words. */
    val reminderChoices: List<Pair<String, EventReminder>>,
    /** Any reminder of this event in words, as the form lists it: what a custom one will read. */
    val reminderWords: (EventReminder) -> String,
    val guestsBlockReason: String?,
    val otherZone: String?,
    val saveBlockReason: String?,
    val canSave: Boolean,
    val clock24: Boolean,
    /** Why the event's reminders will not ring on this phone; null when nothing keeps them from ringing. */
    val reminderLine: EventPage.ObstacleLine? = null,
    /** A day as the form writes it ("Wed 24 Mar 2027"): Starts, Ends and a repeat's last day alike. */
    val dayText: (LocalDate) -> String = { it.toString() },
) {
    companion object {
        /** What [store] shows with [state], its words in [clock]'s style on [today]. */
        fun of(
            store: EventFormStore,
            state: EventFormStore.State,
            @Suppress("UNUSED_PARAMETER") calendar: com.frederikberg.mailverdict.kit.calendar.CalendarState,
            clock: com.frederikberg.mailverdict.kit.calendar.CalendarClock,
            today: LocalDate,
            clock24: Boolean,
            /** What the phone's own reminder check answers; null in pictures and fixture runs. */
            obstacle: com.frederikberg.mailverdict.kit.calendar.ReminderObstacle? = null,
        ): EventFormView {
            val form = state.form
            val zone = clock.zone
            return EventFormView(
                state = state,
                title = store.title,
                isNew = store.isNew,
                whenText = store.whenText(form),
                repeatText = form.repeatText(zone),
                keepsUnknownRule = form.keepsUnknownRule(zone),
                repeats = RepeatRule.presets(form.startDay),
                calendars = store.calendarChoices,
                calendar = store.calendar(form.calendarId),
                reminderLines = form.reminders.map { EventPage.reminderText(it, clock, today, form.allDay) },
                reminderChoices =
                    ReminderPresets
                        .reminders(form.allDay)
                        .filter { it !in form.reminders }
                        .map { EventPage.reminderText(it, clock, today, form.allDay) to it },
                reminderWords = { EventPage.reminderText(it, clock, today, form.allDay) },
                guestsBlockReason = store.guestsBlockReason,
                otherZone = store.otherZoneName,
                saveBlockReason = store.saveBlockReason,
                canSave = store.canSave,
                clock24 = clock24,
                reminderLine =
                    form.reminders.takeIf { it.isNotEmpty() }?.let {
                        EventPage.reminderLine(obstacle, store.calendar(form.calendarId), it.size)
                    },
                dayText = { clock.shortDay(it, today) },
            )
        }
    }
}

/** What the form asks for. */
class EventFormCallbacks(
    val onClose: () -> Unit = {},
    val onSave: () -> Unit = {},
    val onTitle: (String) -> Boolean = { false },
    val onPlace: (String) -> Boolean = { false },
    val onNotes: (String) -> Unit = {},
    val onAllDay: (Boolean) -> Unit = {},
    val onStart: (LocalDate, Int) -> Unit = { _, _ -> },
    val onEnd: (LocalDate, Int) -> Unit = { _, _ -> },
    val onRepeat: (String?) -> Unit = {},
    val onCalendar: (String) -> Unit = {},
    val onFree: (Boolean) -> Unit = {},
    val onAddReminder: (EventReminder) -> Unit = {},
    val onRemoveReminder: (Int) -> Unit = {},
    val onRemoveGuest: (EventForm.Guest) -> Unit = {},
    val onUndoRemoval: () -> Unit = {},
    /** Discard in the question that closing with changes asks; null closes as [onClose] does. */
    val onDiscard: (() -> Unit)? = null,
    val onDiscardRestored: () -> Unit = {},
    val onUseEarlier: () -> Unit = {},
    val onDismissEarlier: () -> Unit = {},
    val onUndoDismissEarlier: () -> Unit = {},
)

private enum class FormPage { Form, Guests, CustomRepeat, CustomReminder }

/**
 * The full event form, a page of its own: a close X and the title at the top, the fields in the design's order,
 * and at the bottom, above the keyboard, the line that says what just happened or why Save waits, and Save
 * filled. Closing with changes asks first; the page's state is the connection's, so nothing typed is lost to a
 * rotation, and its draft brings it back after the process ended.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventFormScreen(
    view: EventFormView,
    callbacks: EventFormCallbacks,
    guestsPage: @Composable (onBack: () -> Unit) -> Unit = {},
    /** Opened from the quick sheet with More: the line typed there stays in the sheet, which closing returns to. */
    fromQuick: Boolean = false,
) {
    var page by rememberSaveable { mutableStateOf(FormPage.Form) }
    // Above the pages, so the form is where it was when a page of its own (Guests, Custom) returns to it.
    val formScroll = rememberScrollState()
    var asksDiscard by rememberSaveable { mutableStateOf(false) }
    KeyboardLeavesTheWindowInPlace()
    val close = { if (view.state.isDirty) asksDiscard = true else callbacks.onClose() }
    BackHandler(enabled = page == FormPage.Form) { close() }
    // Back with a field in focus asks at once, before the keyboard takes the key, as the contact form does: a first
    // Back that only hid the keyboard read as a Back that did nothing.
    val backAsks = { event: KeyEvent ->
        val asks = view.state.isDirty && event.key == Key.Back
        if (asks && event.type == KeyEventType.KeyUp) asksDiscard = true
        asks
    }
    when (page) {
        FormPage.Guests -> {
            // A page of the form's own, drawn like the form: on its surface, below the status bar and above the
            // keyboard, its suggestions scrolling. Inside the quick sheet the sheet supplies all of that itself.
            Surface(Modifier.fillMaxSize()) {
                Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState())) {
                    guestsPage { page = FormPage.Form }
                }
            }
            return
        }
        FormPage.CustomRepeat -> {
            CustomRepeatPage(view, callbacks.onRepeat) { page = FormPage.Form }
            return
        }
        FormPage.CustomReminder -> {
            CustomReminderPage(
                allDay = view.state.form.allDay,
                clock24 = view.clock24,
                words = view.reminderWords,
                onAdd = {
                    callbacks.onAddReminder(it)
                    page = FormPage.Form
                },
            ) { page = FormPage.Form }
            return
        }
        FormPage.Form -> Unit
    }
    Scaffold(
        modifier =
            Modifier
                .onPreInterceptKeyBeforeSoftKeyboard(backAsks)
                .onPreviewKeyEvent(backAsks)
                .testTag(EventFormTags.SCREEN),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = close, modifier = Modifier.testTag(EventFormTags.CLOSE)) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.calendar_close))
                    }
                },
                title = { Text(view.title) },
            )
        },
        bottomBar = { BottomLine(view, callbacks) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            // Under the bar, outside the scrolling form: a note that comes with a restored form is never scrolled
            // half under the bar by the place the form had kept.
            Column(Modifier.padding(horizontal = 16.dp)) { TopNotes(view.state, callbacks) }
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(formScroll)
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TitleField(view.state, callbacks.onTitle)
                WhenCard(view, callbacks) { page = FormPage.CustomRepeat }
                WhereCard(view, callbacks) { page = FormPage.Guests }
                RemindersCard(view, callbacks) { page = FormPage.CustomReminder }
                NotesField(view.state, callbacks.onNotes)
            }
        }
    }
    if (asksDiscard) {
        AlertDialog(
            onDismissRequest = { asksDiscard = false },
            modifier = Modifier.testTag(EventFormTags.DISCARD_QUESTION),
            title = { Text(stringResource(R.string.calendar_discard_title)) },
            text = {
                Text(
                    stringResource(
                        if (fromQuick) R.string.calendar_discard_body_from_quick else R.string.calendar_discard_body,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        asksDiscard = false
                        (callbacks.onDiscard ?: callbacks.onClose)()
                    },
                    modifier = Modifier.testTag(EventFormTags.DISCARD),
                ) { Text(stringResource(R.string.calendar_discard)) }
            },
            dismissButton = {
                TextButton(onClick = { asksDiscard = false }) { Text(stringResource(R.string.calendar_keep_editing)) }
            },
        )
    }
}

/** The restored draft or the earlier one on offer, above the title. */
@Composable
private fun TopNotes(
    state: EventFormStore.State,
    callbacks: EventFormCallbacks,
) {
    state.restoredLine?.let { line ->
        Note(line, EventFormTags.RESTORED) {
            TextButton(
                onClick = callbacks.onDiscardRestored,
                modifier = Modifier.testTag(EventFormTags.RESTORED_DISCARD),
            ) {
                Text(stringResource(R.string.calendar_discard))
            }
        }
    }
    val earlier = state.earlierDraftTitle
    if (earlier != null) {
        Note(stringResource(R.string.calendar_earlier_draft, earlier), EventFormTags.EARLIER) {
            TextButton(onClick = callbacks.onUseEarlier, modifier = Modifier.testTag(EventFormTags.EARLIER_USE)) {
                Text(stringResource(R.string.calendar_use))
            }
            IconButton(
                onClick = callbacks.onDismissEarlier,
                modifier = Modifier.testTag(EventFormTags.EARLIER_REMOVE),
            ) {
                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.calendar_earlier_draft_remove))
            }
        }
    } else if (state.dismissedEarlier != null) {
        Note(stringResource(R.string.calendar_earlier_draft_removed), null) {
            TextButton(onClick = callbacks.onUndoDismissEarlier) { Text(stringResource(R.string.calendar_undo)) }
        }
    }
}

@Composable
private fun Note(
    text: String,
    tag: String?,
    actions: @Composable () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier =
            Modifier
                .padding(bottom = 8.dp)
                .fillMaxWidth()
                .then(if (tag != null) Modifier.testTag(tag) else Modifier),
    ) {
        Row(
            Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            actions()
        }
    }
}

/**
 * A field authoritative while it is typed in: each keystroke goes out to the store, and the store's text comes in
 * only when the store replaced it ([EventFormStore.State.revision]).
 */
@Composable
private fun rememberField(
    text: String,
    revision: Int,
): androidx.compose.runtime.MutableState<TextFieldValue> {
    val field = remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    LaunchedEffect(revision) {
        if (field.value.text != text) field.value = TextFieldValue(text, TextRange(text.length))
    }
    return field
}

@Composable
private fun TitleField(
    state: EventFormStore.State,
    onTitle: (String) -> Boolean,
) {
    var field by rememberField(state.form.title, state.revision)
    val focus = LocalFocusManager.current
    TextField(
        value = field,
        onValueChange = {
            // Return confirms the title: the line break is not kept and the keyboard goes.
            val confirmed = onTitle(it.text)
            field = if (confirmed) it.copy(text = it.text.replace("\n", "")) else it
            if (confirmed) focus.clearFocus()
        },
        placeholder = {
            Text(
                stringResource(R.string.calendar_title_hint),
                style = MaterialTheme.typography.headlineSmall,
            )
        },
        textStyle = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        keyboardOptions =
            KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Next,
            ),
        colors = transparentField(),
        modifier = Modifier.fillMaxWidth().testTag(EventFormTags.TITLE),
    )
}

@Composable
private fun transparentField() =
    TextFieldDefaults.colors(
        focusedContainerColor = Color.Transparent,
        unfocusedContainerColor = Color.Transparent,
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
    )

@Composable
private fun Card(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) { Column { content() } }
}

@Composable
private fun RowLine(
    icon: ImageVector?,
    tag: String? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(24.dp)) { icon?.let { Icon(it, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) } }
        Spacer(Modifier.width(16.dp))
        Box(Modifier.weight(1f)) { content() }
    }
}

@Composable
private fun WhenCard(
    view: EventFormView,
    callbacks: EventFormCallbacks,
    onCustomRepeat: () -> Unit,
) {
    val form = view.state.form
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    Card {
        RowLine(ImageVector.vectorResource(R.drawable.ic_calendar_time)) {
            // The whole row toggles, the words as well as the switch.
            Row(
                Modifier
                    .toggleable(form.allDay, role = Role.Switch, onValueChange = callbacks.onAllDay)
                    .testTag(EventFormTags.ALL_DAY),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.calendar_all_day_switch),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Switch(form.allDay, onCheckedChange = null)
            }
        }
        HorizontalDivider(Modifier.padding(start = 56.dp))
        Box(Modifier.padding(start = 56.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)) {
            WhenRows(
                startLabel = {
                    Text(
                        stringResource(R.string.calendar_starts),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                },
                startChips = {
                    DayTimeChips(
                        view.whenText.startDay,
                        view.whenText.startTime,
                        EventFormTags.START_DAY,
                        EventFormTags.START_TIME,
                    ) {
                        picking = it
                    }
                },
                endLabel = { Text(stringResource(R.string.calendar_ends), style = MaterialTheme.typography.bodyLarge) },
                endChips = {
                    DayTimeChips(
                        view.whenText.endDay,
                        view.whenText.endTime,
                        EventFormTags.END_DAY,
                        EventFormTags.END_TIME,
                    ) {
                        picking = "end-$it"
                    }
                },
            )
        }
        if (form.endsBeforeStart) {
            Text(
                stringResource(R.string.calendar_ends_before_start),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = 56.dp, bottom = 8.dp).testTag(EventFormTags.ENDS_BEFORE),
            )
        }
        view.otherZone?.let {
            Text(
                stringResource(R.string.calendar_other_zone, it),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 56.dp, end = 16.dp, bottom = 8.dp),
            )
        }
        HorizontalDivider(Modifier.padding(start = 56.dp))
        RepeatRow(view, callbacks.onRepeat, onCustomRepeat)
    }
    when (picking) {
        "day" ->
            DayPickerDialog(form.startDay, { callbacks.onStart(it, form.startMinute).also { picking = null } }) {
                picking =
                    null
            }
        "time" ->
            TimePickerDialog(form.startMinute, view.clock24, {
                callbacks.onStart(form.startDay, it).also {
                    picking =
                        null
                }
            }, {
                picking = null
            })
        "end-day" ->
            DayPickerDialog(form.endDay, { callbacks.onEnd(it, form.endMinute).also { picking = null } }) {
                picking =
                    null
            }
        "end-time" ->
            TimePickerDialog(form.endMinute, view.clock24, {
                callbacks
                    .onEnd(
                        form.endDay,
                        it,
                    ).also { picking = null }
            }, {
                picking = null
            })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayTimeChips(
    day: String,
    time: String?,
    dayTag: String,
    timeTag: String,
    onPick: (String) -> Unit,
) {
    // The time goes under the day where both do not fit beside each other.
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { onPick("day") }, modifier = Modifier.testTag(dayTag)) { Text(day, maxLines = 1) }
        time?.let {
            OutlinedButton(
                onClick = { onPick("time") },
                modifier = Modifier.testTag(timeTag),
            ) { Text(it, maxLines = 1) }
        }
    }
}

/**
 * Starts and Ends, each a label and its chips: beside each other where both rows' widest pair fits the width,
 * else every label above its chips. Decided once for both rows, by measuring, whatever the text size.
 */
@Composable
private fun WhenRows(
    startLabel: @Composable () -> Unit,
    startChips: @Composable () -> Unit,
    endLabel: @Composable () -> Unit,
    endChips: @Composable () -> Unit,
) {
    Layout(contents = listOf(startLabel, startChips, endLabel, endChips)) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val width = constraints.maxWidth
        val gap = 12.dp.roundToPx()
        val rowGap = 8.dp.roundToPx()
        val labelWidth = maxOf(measurables[0][0].maxIntrinsicWidth(0), measurables[2][0].maxIntrinsicWidth(0))
        val chipsWidth = maxOf(measurables[1][0].maxIntrinsicWidth(0), measurables[3][0].maxIntrinsicWidth(0))
        val beside = labelWidth + gap + chipsWidth <= width
        val labels = listOf(measurables[0][0].measure(loose), measurables[2][0].measure(loose))
        val chipsConstraints =
            if (beside) {
                loose.copy(
                    maxWidth = width - labelWidth - gap,
                )
            } else {
                loose.copy(maxWidth = width)
            }
        val chips = listOf(measurables[1][0].measure(chipsConstraints), measurables[3][0].measure(chipsConstraints))
        val rowHeights =
            (0..1).map {
                if (beside) {
                    maxOf(labels[it].height, chips[it].height)
                } else {
                    labels[it].height +
                        chips[it].height
                }
            }
        val height = rowHeights.sum() + rowGap
        // Both rows' chips start at one edge, so the day chips stand one above the other and so do the times.
        val chipsX = width - maxOf(chips[0].width, chips[1].width)
        layout(width, height) {
            var y = 0
            for (row in 0..1) {
                if (beside) {
                    labels[row].place(0, y + (rowHeights[row] - labels[row].height) / 2)
                    chips[row].place(chipsX, y + (rowHeights[row] - chips[row].height) / 2)
                } else {
                    labels[row].place(0, y)
                    chips[row].place(0, y + labels[row].height)
                }
                y += rowHeights[row] + rowGap
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RepeatRow(
    view: EventFormView,
    onRepeat: (String?) -> Unit,
    onCustom: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        RowLine(ImageVector.vectorResource(R.drawable.ic_calendar_repeat), EventFormTags.REPEAT, { open = true }) {
            // The rule goes under the word where the two do not fit on one line.
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.Center,
                // The rule beside the word sits on its line, as the other rows' values do.
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.calendar_repeat), style = MaterialTheme.typography.bodyLarge)
                Text(
                    view.repeatText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val current = view.state.form.rrule
            if (view.keepsUnknownRule) {
                Option(stringResource(R.string.calendar_keep_rule, view.repeatText), true) { open = false }
            }
            Option(stringResource(R.string.calendar_never), current == null) {
                open = false
                onRepeat(null)
            }
            for (preset in view.repeats) {
                Option(preset.label, current == preset.rrule) {
                    open = false
                    onRepeat(preset.rrule)
                }
            }
            Option(stringResource(R.string.calendar_custom), false) {
                open = false
                onCustom()
            }
        }
    }
}

@Composable
private fun Option(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(label, fontWeight = if (selected) FontWeight.SemiBold else null) },
        onClick = onClick,
        modifier = Modifier.testTag(EventFormTags.option(label)),
    )
}

@Composable
private fun WhereCard(
    view: EventFormView,
    callbacks: EventFormCallbacks,
    onGuests: () -> Unit,
) {
    val form = view.state.form
    var calendars by remember { mutableStateOf(false) }
    Card {
        Box {
            RowLine(Icons.Default.DateRange, EventFormTags.CALENDAR, { calendars = true }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.calendar_calendar),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    view.calendar?.let { calendar ->
                        Box(
                            Modifier
                                .size(10.dp)
                                .background(Color(CalendarColor.argb(CalendarColor.resolve(calendar))), CircleShape),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(calendar.displayName, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            DropdownMenu(expanded = calendars, onDismissRequest = { calendars = false }) {
                for (calendar in view.calendars) {
                    Option(calendar.displayName, calendar.id == form.calendarId) {
                        calendars = false
                        callbacks.onCalendar(calendar.id)
                    }
                }
            }
        }
        HorizontalDivider(Modifier.padding(start = 56.dp))
        RowLine(Icons.Default.Place) { PlaceField(view.state, callbacks.onPlace) }
        HorizontalDivider(Modifier.padding(start = 56.dp))
        val blocked = view.guestsBlockReason
        RowLine(Icons.Default.Person, EventFormTags.GUESTS, if (blocked == null) onGuests else null) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.calendar_guests),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        when (form.guests.size) {
                            0 -> stringResource(R.string.calendar_guests_none)
                            else ->
                                pluralStringResource(
                                    R.plurals.calendar_guests_count,
                                    form.guests.size,
                                    form.guests.size,
                                )
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                blocked?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        for (guest in form.guests) {
            Row(
                // The remove mark in the same place as a reminder's, one column for every line the form takes out.
                Modifier.fillMaxWidth().padding(start = 56.dp, end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(guest.shown, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                IconButton(onClick = { callbacks.onRemoveGuest(guest) }) {
                    Icon(
                        ImageVector.vectorResource(R.drawable.ic_contact_remove),
                        contentDescription = stringResource(R.string.calendar_remove_guest, guest.shown),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaceField(
    state: EventFormStore.State,
    onPlace: (String) -> Boolean,
) {
    var field by rememberField(state.form.place, state.revision)
    val focus = LocalFocusManager.current
    val style = MaterialTheme.typography.bodyLarge
    // A bare field, so its words start where the other rows' labels do rather than behind a text field's own padding.
    BasicTextField(
        value = field,
        onValueChange = {
            val confirmed = onPlace(it.text)
            field = if (confirmed) it.copy(text = it.text.replace("\n", "")) else it
            if (confirmed) focus.clearFocus()
        },
        textStyle = style.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        decorationBox = { inner ->
            Box {
                if (field.text.isEmpty()) {
                    Text(
                        stringResource(R.string.calendar_place),
                        style = style,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                inner()
            }
        },
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag(EventFormTags.PLACE),
    )
}

@Composable
private fun RemindersCard(
    view: EventFormView,
    callbacks: EventFormCallbacks,
    onCustom: () -> Unit,
) {
    var adding by remember { mutableStateOf(false) }
    var showAs by remember { mutableStateOf(false) }
    Card {
        view.reminderLines.forEachIndexed { index, line ->
            RowLine(if (index == 0) Icons.Default.Notifications else null, EventFormTags.reminder(index)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(line, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    IconButton(onClick = {
                        callbacks.onRemoveReminder(index)
                    }, modifier = Modifier.testTag(EventFormTags.removeReminder(index))) {
                        Icon(
                            ImageVector.vectorResource(R.drawable.ic_contact_remove),
                            contentDescription = stringResource(R.string.calendar_remove_reminder, line),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            HorizontalDivider(Modifier.padding(start = 56.dp))
        }
        view.reminderLine?.let {
            Box(Modifier.padding(start = 56.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)) {
                ReminderObstacleLine(it, rememberCalendarColors())
            }
        }
        Box {
            val bell = if (view.reminderLines.isEmpty()) Icons.Default.Notifications else null
            RowLine(bell, EventFormTags.ADD_REMINDER, { adding = true }) {
                Text(
                    stringResource(R.string.calendar_add_reminder),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            DropdownMenu(expanded = adding, onDismissRequest = { adding = false }) {
                for ((label, reminder) in view.reminderChoices) {
                    Option(label, false) {
                        adding = false
                        callbacks.onAddReminder(reminder)
                    }
                }
                Option(stringResource(R.string.calendar_custom), false) {
                    adding = false
                    onCustom()
                }
            }
        }
        HorizontalDivider(Modifier.padding(start = 56.dp))
        Box {
            RowLine(ImageVector.vectorResource(R.drawable.ic_calendar_busy), EventFormTags.SHOW_AS, { showAs = true }) {
                Row {
                    Text(
                        stringResource(R.string.calendar_show_as),
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        stringResource(
                            if (view.state.form.free) R.string.calendar_free_word else R.string.calendar_busy,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            DropdownMenu(expanded = showAs, onDismissRequest = { showAs = false }) {
                Option(stringResource(R.string.calendar_busy), !view.state.form.free) {
                    showAs = false
                    callbacks.onFree(false)
                }
                Option(stringResource(R.string.calendar_free_word), view.state.form.free) {
                    showAs = false
                    callbacks.onFree(true)
                }
            }
        }
    }
}

@Composable
private fun NotesField(
    state: EventFormStore.State,
    onNotes: (String) -> Unit,
) {
    var field by rememberField(state.form.notes, state.revision)
    Card {
        Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.Top) {
            Icon(
                ImageVector.vectorResource(R.drawable.ic_calendar_notes),
                null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 16.dp),
            )
            TextField(
                value = field,
                onValueChange = {
                    field = it
                    onNotes(it.text)
                },
                placeholder = { Text(stringResource(R.string.calendar_notes_hint)) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                colors = transparentField(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp).testTag(EventFormTags.NOTES),
            )
        }
    }
}

/** Under the fields, above the keyboard: what just happened (with Undo), why the save failed, or why Save waits; then Save. */
@Composable
private fun BottomLine(
    view: EventFormView,
    callbacks: EventFormCallbacks,
) {
    val state = view.state
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            val removal = state.removal
            val failure = state.saveFailure
            val reason = view.saveBlockReason
            when {
                removal != null ->
                    Row(Modifier.testTag(EventFormTags.BOTTOM_LINE), verticalAlignment = Alignment.CenterVertically) {
                        Text(removal.message, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        TextButton(
                            onClick = callbacks.onUndoRemoval,
                            modifier = Modifier.testTag(EventFormTags.BOTTOM_UNDO),
                        ) {
                            Text(stringResource(R.string.calendar_undo))
                        }
                    }
                failure != null ->
                    Text(
                        failure,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 6.dp).testTag(EventFormTags.BOTTOM_LINE),
                    )
                reason != null && state.isOpen ->
                    Row(
                        Modifier.padding(vertical = 6.dp).testTag(EventFormTags.BOTTOM_LINE),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Default.Info,
                            null,
                            Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.calendar_cannot_save, reason),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                state.openFailure != null ->
                    Text(
                        state.openFailure.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 6.dp).testTag(EventFormTags.BOTTOM_LINE),
                    )
            }
            Button(
                onClick = callbacks.onSave,
                enabled = view.canSave,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(EventFormTags.SAVE),
            ) {
                if (state.isSaving) {
                    androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text(stringResource(R.string.calendar_save))
            }
        }
    }
}

/**
 * Custom repeat: every n days, weeks on chosen weekdays, months on a day or an nth weekday, or years; ending
 * never, on a day or after a number of times. Each change goes to the form at once, so Back keeps it.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CustomRepeatPage(
    view: EventFormView,
    onRepeat: (String?) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val form = view.state.form
    val zone = java.time.ZoneId.systemDefault()
    val rule =
        form.rrule?.let { RepeatRule.parse(it, zone) }
            ?: RepeatRule(RepeatRule.Frequency.WEEKLY, weekdays = listOf(form.startDay.dayOfWeek))
    val set = { next: RepeatRule -> onRepeat(next.rrule(form.allDay, zone)) }
    // Custom chosen on an event that does not repeat: the rule the page shows is the event's at once, so the heading,
    // the form's Repeat row and what Save writes all say what the page shows.
    LaunchedEffect(Unit) { if (form.rrule == null) set(rule) }
    var picksEnd by remember { mutableStateOf(false) }
    Scaffold(
        modifier = Modifier.testTag(EventFormTags.CUSTOM_REPEAT),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.calendar_event_back),
                        )
                    }
                },
                title = { Text(stringResource(R.string.calendar_custom_repeat)) },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(view.repeatText, style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.calendar_repeat_every), Modifier.weight(1f))
                IconButton(onClick = {
                    if (rule.interval >
                        1
                    ) {
                        set(rule.copy(interval = rule.interval - 1))
                    }
                }) { Text("−") }
                Text("${rule.interval}", style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = { set(rule.copy(interval = rule.interval + 1)) }) { Text("+") }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val units =
                    listOf(
                        RepeatRule.Frequency.DAILY to R.string.calendar_repeat_daily,
                        RepeatRule.Frequency.WEEKLY to R.string.calendar_repeat_weekly,
                        RepeatRule.Frequency.MONTHLY to R.string.calendar_repeat_monthly,
                        RepeatRule.Frequency.YEARLY to R.string.calendar_repeat_yearly,
                    )
                for ((frequency, label) in units) {
                    FilterChip(
                        selected = rule.frequency == frequency,
                        onClick = {
                            set(
                                RepeatRule(
                                    frequency,
                                    rule.interval,
                                    if (frequency ==
                                        RepeatRule.Frequency.WEEKLY
                                    ) {
                                        listOf(form.startDay.dayOfWeek)
                                    } else {
                                        emptyList()
                                    },
                                    end = rule.end,
                                ),
                            )
                        },
                        label = { Text(stringResource(label)) },
                    )
                }
            }
            if (rule.frequency == RepeatRule.Frequency.WEEKLY) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (day in DayOfWeek.entries) {
                        val on = day in rule.weekdays
                        FilterChip(
                            selected = on,
                            onClick = {
                                val next = if (on) rule.weekdays - day else rule.weekdays + day
                                if (next.isNotEmpty()) set(rule.copy(weekdays = next))
                            },
                            label = { Text(day.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)) },
                        )
                    }
                }
            }
            if (rule.frequency == RepeatRule.Frequency.MONTHLY) {
                val nth = (form.startDay.dayOfMonth - 1) / 7 + 1
                val byDay = rule.monthly !is RepeatRule.Monthly.Weekday
                Choice(stringResource(R.string.calendar_repeat_on_day, form.startDay.dayOfMonth), byDay) {
                    set(rule.copy(monthly = RepeatRule.Monthly.Day(form.startDay.dayOfMonth)))
                }
                if (nth <= 4) {
                    val label =
                        "${listOf(
                            "first",
                            "second",
                            "third",
                            "fourth",
                        )[nth - 1]} ${form.startDay.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}"
                    Choice(stringResource(R.string.calendar_repeat_on_weekday, label), !byDay) {
                        set(rule.copy(monthly = RepeatRule.Monthly.Weekday(nth, form.startDay.dayOfWeek)))
                    }
                }
            }
            HorizontalDivider()
            val end = rule.end
            Choice(stringResource(R.string.calendar_repeat_ends_never), end == RepeatRule.End.Never) {
                set(rule.copy(end = RepeatRule.End.Never))
            }
            val until = (end as? RepeatRule.End.Until)?.day ?: form.startDay.plusMonths(3)
            Choice(stringResource(R.string.calendar_repeat_ends_on, view.dayText(until)), end is RepeatRule.End.Until) {
                picksEnd =
                    true
            }
            val count = (end as? RepeatRule.End.Count)?.n ?: 10
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    Choice(
                        pluralStringResource(R.plurals.calendar_repeat_ends_after, count, count),
                        end is RepeatRule.End.Count,
                    ) {
                        set(rule.copy(end = RepeatRule.End.Count(count)))
                    }
                }
                if (end is RepeatRule.End.Count) {
                    IconButton(onClick = {
                        if (count >
                            1
                        ) {
                            set(rule.copy(end = RepeatRule.End.Count(count - 1)))
                        }
                    }) { Text("−") }
                    IconButton(onClick = { set(rule.copy(end = RepeatRule.End.Count(count + 1))) }) { Text("+") }
                }
            }
        }
    }
    if (picksEnd) {
        DayPickerDialog(
            (rule.end as? RepeatRule.End.Until)?.day ?: form.startDay.plusMonths(3),
            {
                picksEnd = false
                set(rule.copy(end = RepeatRule.End.Until(it)))
            },
        ) { picksEnd = false }
    }
}

@Composable
private fun Choice(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}
