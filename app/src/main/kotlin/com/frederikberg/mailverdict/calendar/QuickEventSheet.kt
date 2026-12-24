package com.frederikberg.mailverdict.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.EventReminder
import com.frederikberg.mailverdict.kit.calendar.CalendarColor
import com.frederikberg.mailverdict.kit.calendar.EventForm
import com.frederikberg.mailverdict.kit.calendar.EventLineReading
import com.frederikberg.mailverdict.kit.calendar.QuickEventStore
import com.frederikberg.mailverdict.kit.calendar.RepeatRule

object QuickSheetTags {
    const val SHEET = "quick-sheet"
    const val LINE = "quick-sheet-line"
    const val ADD = "quick-sheet-add"
    const val PREVIEW = "quick-sheet-preview"
    const val ADDED = "quick-sheet-added"
    const val OPTION_CURRENT = "quick-sheet-option-current"
    const val UNDO = "quick-sheet-undo"
    const val NOTICE = "quick-sheet-notice"
    const val EARLIER = "quick-sheet-earlier"
    const val EARLIER_USE = "quick-sheet-earlier-use"
    const val EARLIER_REMOVE = "quick-sheet-earlier-remove"
    const val INVITE = "quick-sheet-invite"
    const val HIDE_KEYBOARD = "quick-sheet-hide-keyboard"

    fun chip(chip: QuickEventStore.Chip) = "quick-sheet-chip:$chip"

    fun takeBack(text: String) = "quick-sheet-take-back:$text"

    fun option(text: String) = "quick-sheet-option:$text"
}

/** Everything the quick sheet draws at one moment, worked out by the store. */
data class QuickSheetView(
    val state: QuickEventStore.State,
    val form: EventForm,
    val preview: QuickEventStore.Preview?,
    val chips: List<QuickEventStore.ChipState>,
    val readings: List<EventLineReading>,
    val placeholder: String,
    val canAdd: Boolean,
    val writable: List<CalendarResponse>,
    /** Each reminder choice for the event as it is now, in words. */
    val reminders: List<Pair<String, List<EventReminder>>>,
    val repeats: List<RepeatRule.Preset>,
    /** Why the reminder chosen will not ring on this phone; null when nothing keeps it from ringing. */
    val reminderLine: com.frederikberg.mailverdict.kit.calendar.EventPage.ObstacleLine? = null,
) {
    companion object {
        fun of(
            store: QuickEventStore,
            state: QuickEventStore.State,
            /** What the phone's own reminder check answers; null in pictures and fixture runs. */
            obstacle: com.frederikberg.mailverdict.kit.calendar.ReminderObstacle? = null,
            words: (EventReminder, Boolean) -> String,
        ): QuickSheetView {
            val form = store.form(state)
            val reminders =
                listOf("No reminder" to emptyList<EventReminder>()) +
                    com.frederikberg.mailverdict.kit.calendar.ReminderPresets
                        .reminders(form.allDay)
                        .map { words(it, form.allDay) to listOf(it) }
            return QuickSheetView(
                state,
                form,
                store.preview(state),
                store.chips(state),
                store.result(state).readings,
                store.placeholder,
                store.canAdd,
                store.writableCalendars,
                reminders,
                RepeatRule.presets(form.startDay),
                form.reminders.takeIf { it.isNotEmpty() }?.let {
                    com.frederikberg.mailverdict.kit.calendar.EventPage.reminderLine(
                        obstacle,
                        store.writableCalendars.firstOrNull { calendar -> calendar.id == form.calendarId },
                        it.size,
                        inSheet = true,
                    )
                },
            )
        }
    }
}

/** What the quick sheet asks for. */
class QuickSheetCallbacks(
    val onLine: (String) -> Unit = {},
    val onAdd: () -> Unit = {},
    val onTakeBack: (String) -> Unit = {},
    val onChip: (QuickEventStore.Chip) -> Unit = {},
    val onCloseChip: () -> Unit = {},
    val onPickDay: (java.time.LocalDate) -> Unit = {},
    val onPickTime: (Int) -> Unit = {},
    val onPickAllDay: () -> Unit = {},
    val onPickLength: (Int) -> Unit = {},
    val onPickCalendar: (String) -> Unit = {},
    val onPickReminders: (List<EventReminder>) -> Unit = {},
    val onPickRepeat: (String?) -> Unit = {},
    val onInvite: () -> Unit = {},
    val onUseEarlier: () -> Unit = {},
    val onDismissEarlier: () -> Unit = {},
    val onUndoDismissEarlier: () -> Unit = {},
    val onUndo: () -> Unit = {},
    val onMore: () -> Unit = {},
)

/** The lengths offered beside the time: the common ones. */
val QUICK_LENGTHS = listOf(15, 30, 45, 60, 120)

/**
 * The quick sheet's content: what happened to the last line, the line itself with what was understood tinted,
 * the event that will be saved with an x per reading, and the chips for what the line did not say. Return or
 * the round button adds and the sheet stays; the sheet is left by its handle, a tap outside or Back.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickEventContent(
    view: QuickSheetView,
    callbacks: QuickSheetCallbacks,
    colors: CalendarColors,
    clock24: Boolean,
    modifier: Modifier = Modifier,
    /** Raises the keyboard on opening; off in pictures. */
    focusOnOpen: Boolean = true,
) {
    val state = view.state
    val keyboard = LocalSoftwareKeyboardController.current
    val more = view.chips.firstOrNull { it.chip == QuickEventStore.Chip.More }
    // An add said where the empty line stands, when the sheet has no row to spare for it above the line.
    val added = state.added?.takeIf { state.notice == null && state.line.isEmpty() }
    QuickSheetLayout(
        modifier
            .fillMaxWidth()
            .imePadding()
            .navigationBarsPadding()
            .testTag(QuickSheetTags.SHEET),
        addedCanTakeTheLine = added != null,
        top = { addedInLine ->
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                TopLine(state, colors, callbacks, addedInLine)
            }
        },
        line = { addedInLine ->
            Box(Modifier.padding(horizontal = 16.dp)) {
                LineField(view, callbacks, colors, focusOnOpen, added.takeIf { addedInLine })
            }
        },
        preview = {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                view.preview?.let { Preview(it, callbacks) }
                view.reminderLine?.let { ReminderObstacleLine(it, colors) }
            }
        },
        chips = {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Every chip whole, on as many lines as the width and text size need, the way to the full form last.
                FlowRow(
                    Modifier
                        .weight(1f)
                        .padding(start = 16.dp, end = if (WindowInsets.isImeVisible) 0.dp else 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (chip in view.chips) if (chip != more) Chip(chip, view, colors, clock24, callbacks)
                    more?.let { Chip(it, view, colors, clock24, callbacks) }
                }
                if (WindowInsets.isImeVisible) {
                    IconButton(
                        onClick = { keyboard?.hide() },
                        modifier = Modifier.testTag(QuickSheetTags.HIDE_KEYBOARD),
                    ) {
                        Icon(
                            ImageVector.vectorResource(R.drawable.ic_calendar_keyboard_hide),
                            contentDescription = stringResource(R.string.calendar_hide_keyboard),
                        )
                    }
                }
            }
        },
    )
}

/**
 * The sheet's parts top to bottom, on any height: the line being typed and its add button are the last to leave
 * the screen, and what happened to the last line ("Added: ...", a notice) stays beside them. The chips go first when
 * those and the chips do not fit together (a phone on its side with the keyboard up); the preview scrolls in
 * whatever height is left. Where even the line and an "Added: ..." above it do not fit together, the add is said in
 * the empty line itself, with its Undo where the add button stands, until the next letter is typed.
 */
@Composable
private fun QuickSheetLayout(
    modifier: Modifier,
    /** Whether an "Added: ..." is on show that the empty line could carry. */
    addedCanTakeTheLine: Boolean,
    top: @Composable (addedInLine: Boolean) -> Unit,
    line: @Composable (addedInLine: Boolean) -> Unit,
    preview: @Composable () -> Unit,
    chips: @Composable () -> Unit,
) {
    // Heights of the last pass: whether the add goes into the line is decided before either is measured.
    val last = remember { IntArray(2) }
    SubcomposeLayout(modifier) { constraints ->
        val loose = constraints.copy(minHeight = 0)
        val gap = 10.dp.roundToPx()
        val bounded = constraints.hasBoundedHeight
        val addedExpected = maxOf(last[0], ADDED_ROW_MIN.roundToPx())
        val lineExpected = maxOf(last[1], TextFieldDefaults.MinHeight.roundToPx())
        val addedInLine =
            addedCanTakeTheLine && bounded && addedExpected + gap + lineExpected > constraints.maxHeight
        val linePlaced = subcompose(QuickSheetSlot.Line) { line(addedInLine) }.single().measure(loose)
        last[1] = linePlaced.height
        val topMeasurable = subcompose(QuickSheetSlot.Top) { top(addedInLine) }.single()
        val topWanted = if (bounded) topMeasurable.maxIntrinsicHeight(constraints.maxWidth) else 0
        if (addedCanTakeTheLine && !addedInLine) last[0] = topWanted
        val chipsWanted = subcompose(QuickSheetSlot.Chips, chips).single().measure(loose)
        val keepsChips = !bounded || topWanted + linePlaced.height + chipsWanted.height <= constraints.maxHeight
        var room =
            if (bounded) {
                (constraints.maxHeight - linePlaced.height - if (keepsChips) chipsWanted.height else 0)
                    .coerceAtLeast(0)
            } else {
                Constraints.Infinity
            }
        val topPlaced = topMeasurable.measure(loose.copy(maxHeight = room))
        if (bounded) room = (room - topPlaced.height - if (topPlaced.height > 0) gap else 0).coerceAtLeast(0)
        val previewPlaced =
            subcompose(QuickSheetSlot.Preview, preview).single().measure(loose.copy(maxHeight = room))
        val topGap = if (topPlaced.height > 0) gap else 0
        val previewGap = if (previewPlaced.height > 0) gap else 0
        val height =
            topPlaced.height + topGap + linePlaced.height + previewGap + previewPlaced.height +
                if (keepsChips) chipsWanted.height else 0
        layout(constraints.maxWidth, height.coerceAtMost(if (bounded) constraints.maxHeight else height)) {
            var y = 0
            topPlaced.place(0, y)
            y += topPlaced.height + topGap
            linePlaced.place(0, y)
            y += linePlaced.height + previewGap
            previewPlaced.place(0, y)
            y += previewPlaced.height
            if (keepsChips) chipsWanted.place(0, y)
        }
    }
}

private enum class QuickSheetSlot { Top, Line, Preview, Chips }

/** The least an "Added: ..." row takes: its Undo's touch target. */
private val ADDED_ROW_MIN = 48.dp

/** What happened to the last line, or the earlier draft on offer; nothing when neither, or when the line says it. */
@Composable
private fun TopLine(
    state: QuickEventStore.State,
    colors: CalendarColors,
    callbacks: QuickSheetCallbacks,
    /** The add is said in the line instead ([LineField]). */
    addedInLine: Boolean,
) {
    val added = state.added
    val notice = state.notice
    when {
        addedInLine -> Unit
        notice != null ->
            Row(Modifier.testTag(QuickSheetTags.NOTICE), verticalAlignment = Alignment.Top) {
                Icon(Icons.Default.Warning, null, tint = colors.waits, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(notice, style = MaterialTheme.typography.bodyMedium)
            }
        added != null ->
            Row(Modifier.testTag(QuickSheetTags.ADDED), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Check, null, tint = colors.accepted, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    added.message,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (added.canUndo) {
                    TextButton(onClick = callbacks.onUndo, modifier = Modifier.testTag(QuickSheetTags.UNDO)) {
                        Text(stringResource(R.string.calendar_undo))
                    }
                }
            }
        state.dismissedEarlier != null ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.calendar_earlier_draft_removed),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = callbacks.onUndoDismissEarlier) { Text(stringResource(R.string.calendar_undo)) }
            }
        state.earlierDraft != null ->
            Row(Modifier.testTag(QuickSheetTags.EARLIER), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.calendar_earlier_draft, state.earlierDraft?.line.orEmpty()),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(onClick = callbacks.onUseEarlier, modifier = Modifier.testTag(QuickSheetTags.EARLIER_USE)) {
                    Text(stringResource(R.string.calendar_use))
                }
                IconButton(
                    onClick = callbacks.onDismissEarlier,
                    modifier = Modifier.testTag(QuickSheetTags.EARLIER_REMOVE),
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = stringResource(R.string.calendar_earlier_draft_remove),
                    )
                }
            }
    }
}

/**
 * The line, authoritative while it is typed in: every keystroke is written out to the store, and the store's
 * line is read in only when the store changed it itself (an add emptied it, Undo or Use put a draft back, a
 * chip took a word out), so no stale value overwrites a keystroke.
 */
@Composable
private fun LineField(
    view: QuickSheetView,
    callbacks: QuickSheetCallbacks,
    colors: CalendarColors,
    focusOnOpen: Boolean,
    /** The last add, said in the empty line in place of its placeholder, its Undo in place of the add button. */
    added: QuickEventStore.Added?,
) {
    val state = view.state
    var field by remember { mutableStateOf(TextFieldValue(state.line, TextRange(state.line.length))) }
    LaunchedEffect(state.lineRevision) {
        if (field.text != state.line) field = TextFieldValue(state.line, TextRange(state.line.length))
    }
    val focus = remember { FocusRequester() }
    if (focusOnOpen) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val tint = MaterialTheme.colorScheme.primaryContainer
    val onTint = MaterialTheme.colorScheme.onPrimaryContainer
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextField(
            value = field,
            onValueChange = {
                // A pasted line break joins the words, as in every one-line field.
                val line = if ('\n' in it.text) it.copy(text = it.text.replace('\n', ' ')) else it
                field = line
                callbacks.onLine(line.text)
            },
            placeholder = {
                if (added != null) {
                    Row(Modifier.testTag(QuickSheetTags.ADDED), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Check, null, tint = colors.accepted, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            added.message,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Text(view.placeholder)
                }
            },
            visualTransformation = ReadingsTint(view.readings, tint, onTint),
            keyboardOptions =
                KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done,
                ),
            keyboardActions = KeyboardActions(onDone = { callbacks.onAdd() }),
            textStyle = MaterialTheme.typography.titleLarge,
            colors =
                TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
            modifier =
                Modifier
                    .weight(1f)
                    .focusRequester(focus)
                    // A hardware keyboard's Enter adds, as the on-screen keyboard's Done does: the line wraps but
                    // never holds a line break.
                    .onPreviewKeyEvent { event ->
                        val enter = event.key == Key.Enter || event.key == Key.NumPadEnter
                        if (enter && event.type == KeyEventType.KeyDown) callbacks.onAdd()
                        enter
                    }.testTag(QuickSheetTags.LINE),
        )
        if (added?.canUndo == true) {
            TextButton(onClick = callbacks.onUndo, modifier = Modifier.testTag(QuickSheetTags.UNDO)) {
                Text(stringResource(R.string.calendar_undo))
            }
        } else {
            FilledIconButton(
                onClick = callbacks.onAdd,
                enabled = view.canAdd,
                modifier = Modifier.testTag(QuickSheetTags.ADD),
            ) { Icon(Icons.Default.Check, contentDescription = stringResource(R.string.calendar_add_event)) }
        }
    }
}

/** The words the line understood, on a tinted ground: what each reading covers, at its own place in the text. */
private class ReadingsTint(
    private val readings: List<EventLineReading>,
    private val ground: Color,
    private val ink: Color,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val tinted =
            buildAnnotatedString {
                append(text)
                for (reading in readings) {
                    if (reading.start < 0 || reading.end > text.length || reading.start >= reading.end) continue
                    addStyle(SpanStyle(background = ground, color = ink), reading.start, reading.end)
                }
            }
        return TransformedText(tinted, OffsetMapping.Identity)
    }

    override fun equals(other: Any?) = other is ReadingsTint && other.readings == readings && other.ground == ground

    override fun hashCode() = readings.hashCode()
}

/** The event that will be saved: the calendar's colour, the title, when, and what else was read, each reading with its x. */
@Composable
private fun Preview(
    preview: QuickEventStore.Preview,
    callbacks: QuickSheetCallbacks,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().testTag(QuickSheetTags.PREVIEW),
    ) {
        Row(Modifier.padding(12.dp)) {
            Box(
                Modifier
                    .width(4.dp)
                    .height(40.dp)
                    .background(
                        preview.color?.let { Color(CalendarColor.argb(it)) } ?: MaterialTheme.colorScheme.outline,
                        RoundedCornerShape(2.dp),
                    ),
            )
            Spacer(Modifier.width(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(preview.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                PartsRow(ImageVector.vectorResource(R.drawable.ic_calendar_time), preview.time, callbacks)
                for (part in preview.extra) {
                    val icon =
                        when (part.kind) {
                            QuickEventStore.PreviewPart.Kind.Place -> Icons.Default.Place
                            QuickEventStore.PreviewPart.Kind.Repeat ->
                                ImageVector.vectorResource(
                                    R.drawable.ic_calendar_repeat,
                                )
                            else -> null
                        }
                    PartsRow(icon, listOf(part), callbacks, dot = part.color)
                }
                preview.guests?.let { Line(Icons.Default.Person, it) }
                preview.uninvited?.let { uninvited ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Person,
                            null,
                            Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(uninvited, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = callbacks.onInvite, modifier = Modifier.testTag(QuickSheetTags.INVITE)) {
                            Text(stringResource(R.string.calendar_invite))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Line(
    icon: ImageVector,
    text: String,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** One line of parts that wrap where the width ends, each reading with its x right after it. */
@Composable
private fun PartsRow(
    icon: ImageVector?,
    parts: List<QuickEventStore.PreviewPart>,
    callbacks: QuickSheetCallbacks,
    dot: String? = null,
) {
    // The icon stands beside the first line: a line holding a take-back mark is as high as its 48 dp target.
    val iconBox =
        if (parts.any { it.takeBack != null }) {
            Modifier.width(18.dp).height(48.dp)
        } else {
            Modifier.size(18.dp).padding(top = 2.dp)
        }
    Row(verticalAlignment = Alignment.Top) {
        Box(iconBox, contentAlignment = Alignment.Center) {
            if (dot != null) {
                Box(Modifier.size(10.dp).background(Color(CalendarColor.argb(dot)), CircleShape))
            } else if (icon != null) {
                Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(6.dp))
        DottedFlow(parts.size) { index ->
            val part = parts[index]
            // A cross already ends the part before; a dot after it would read as one mark with it.
            if (index > 0 && parts[index - 1].takeBack == null) {
                Text(
                    "·",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            } else {
                Spacer(Modifier)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    part.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color =
                        if (part.isQuiet) {
                            MaterialTheme.colorScheme.outline
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                )
                part.takeBack?.let { text ->
                    // A filled mark that reads as a button, in a target a thumb hits.
                    IconButton(
                        onClick = { callbacks.onTakeBack(text) },
                        modifier = Modifier.size(48.dp).testTag(QuickSheetTags.takeBack(text)),
                    ) {
                        Icon(
                            ImageVector.vectorResource(R.drawable.ic_calendar_take_back),
                            contentDescription = stringResource(R.string.calendar_take_back, text),
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * [count] parts side by side, each [content] call drawing a part's separator and then the part: a part that
 * does not fit the line starts the next one, without its separator, so a line never begins with a "·".
 */
@Composable
private fun DottedFlow(
    count: Int,
    content: @Composable (index: Int) -> Unit,
) {
    Layout(content = { repeat(count) { content(it) } }) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(loose) }
        val separators = placeables.filterIndexed { at, _ -> at % 2 == 0 }
        val parts = placeables.filterIndexed { at, _ -> at % 2 == 1 }
        // Each line as the indices of its parts.
        val lines = mutableListOf(mutableListOf<Int>())
        var x = 0
        for (index in parts.indices) {
            val withSeparator = if (lines.last().isEmpty()) 0 else separators[index].width
            if (lines.last().isNotEmpty() && x + withSeparator + parts[index].width > constraints.maxWidth) {
                lines += mutableListOf<Int>()
                x = 0
            }
            x += (if (lines.last().isEmpty()) 0 else separators[index].width) + parts[index].width
            lines.last() += index
        }
        val heights = lines.map { line -> line.maxOfOrNull { parts[it].height } ?: 0 }
        val width =
            lines.maxOf { line ->
                line.mapIndexed { at, index -> parts[index].width + if (at > 0) separators[index].width else 0 }.sum()
            }
        layout(width.coerceIn(constraints.minWidth, constraints.maxWidth), heights.sum()) {
            var y = 0
            lines.forEachIndexed { row, line ->
                var at = 0
                line.forEachIndexed { position, index ->
                    if (position > 0) {
                        val separator = separators[index]
                        separator.place(at, y + (heights[row] - separator.height) / 2)
                        at += separator.width
                    }
                    parts[index].place(at, y + (heights[row] - parts[index].height) / 2)
                    at += parts[index].width
                }
                y += heights[row]
            }
        }
    }
}

/** One chip, tinted when its value was typed or picked, amber when the day came from the calendar; its picker opens from it. */
@Composable
private fun Chip(
    chip: QuickEventStore.ChipState,
    view: QuickSheetView,
    colors: CalendarColors,
    clock24: Boolean,
    callbacks: QuickSheetCallbacks,
) {
    val active = view.state.activeChip == chip.chip
    val container =
        when {
            chip.isAmber -> colors.waitsContainer
            chip.isSet -> MaterialTheme.colorScheme.primaryContainer
            else -> Color.Transparent
        }
    val label =
        when {
            chip.isAmber -> colors.waits
            chip.isSet -> MaterialTheme.colorScheme.onPrimaryContainer
            chip.isDimmed -> MaterialTheme.colorScheme.outline
            else -> MaterialTheme.colorScheme.onSurface
        }
    Box {
        AssistChip(
            onClick = { callbacks.onChip(chip.chip) },
            label = { Text(chip.text, maxLines = 1) },
            leadingIcon = { ChipIcon(chip) },
            colors =
                AssistChipDefaults.assistChipColors(
                    containerColor = container,
                    labelColor = label,
                    leadingIconContentColor = label,
                ),
            modifier = Modifier.testTag(QuickSheetTags.chip(chip.chip)),
        )
        if (active) ChipPicker(chip.chip, view, clock24, callbacks)
    }
}

@Composable
private fun ChipIcon(chip: QuickEventStore.ChipState) {
    val color = chip.color
    if (color != null) {
        Box(Modifier.size(12.dp).background(Color(CalendarColor.argb(color)), CircleShape))
        return
    }
    val icon =
        when (chip.chip) {
            QuickEventStore.Chip.Day -> Icons.Default.DateRange
            QuickEventStore.Chip.Time -> ImageVector.vectorResource(R.drawable.ic_calendar_time)
            QuickEventStore.Chip.Length -> ImageVector.vectorResource(R.drawable.ic_calendar_length)
            QuickEventStore.Chip.Reminder -> Icons.Default.Notifications
            QuickEventStore.Chip.Repeat -> ImageVector.vectorResource(R.drawable.ic_calendar_repeat)
            QuickEventStore.Chip.Guests -> Icons.Default.Person
            else -> null
        }
    icon?.let { Icon(it, null, Modifier.size(18.dp)) }
}

/** The picker a chip opens: the platform's date and time dialogs, a short menu for the rest. */
@Composable
private fun ChipPicker(
    chip: QuickEventStore.Chip,
    view: QuickSheetView,
    clock24: Boolean,
    callbacks: QuickSheetCallbacks,
) {
    val form = view.form
    when (chip) {
        QuickEventStore.Chip.Day ->
            DayPickerDialog(
                form.startDay,
                { callbacks.onPickDay(it).also { callbacks.onCloseChip() } },
                callbacks.onCloseChip,
            )
        QuickEventStore.Chip.Time ->
            TimePickerDialog(
                minute = form.startMinute,
                clock24 = clock24,
                onPick = { callbacks.onPickTime(it).also { callbacks.onCloseChip() } },
                onDismiss = callbacks.onCloseChip,
                onAllDay = { callbacks.onPickAllDay().also { callbacks.onCloseChip() } },
                lengths =
                    QUICK_LENGTHS.map {
                        it to
                            com.frederikberg.mailverdict.kit.calendar.CalendarRelativeText
                                .duration(it)
                    },
                length = if (form.allDay) null else form.lengthMinutes,
                onLength = callbacks.onPickLength,
            )
        QuickEventStore.Chip.Length ->
            Options(
                QUICK_LENGTHS.map {
                    com.frederikberg.mailverdict.kit.calendar.CalendarRelativeText
                        .duration(it) to it
                },
                form.lengthMinutes.takeIf { !form.allDay },
                callbacks.onCloseChip,
            ) { callbacks.onPickLength(it) }
        QuickEventStore.Chip.Calendar ->
            Options(
                view.writable.map { it.displayName to it.id },
                form.calendarId,
                callbacks.onCloseChip,
            ) { callbacks.onPickCalendar(it) }
        QuickEventStore.Chip.Reminder ->
            Options(
                view.reminders,
                form.reminders,
                callbacks.onCloseChip,
            ) { callbacks.onPickReminders(it) }
        QuickEventStore.Chip.Repeat ->
            Options(
                listOf(stringResource(R.string.calendar_never) to null as String?) +
                    view.repeats.map { it.label to it.rrule },
                form.rrule,
                callbacks.onCloseChip,
            ) { callbacks.onPickRepeat(it) }
        // Guests and More leave the chips: the host shows the guest picker or the form.
        else -> Unit
    }
}

/** A chip's short menu, the value the event has now ticked. */
@Composable
private fun <T> Options(
    options: List<Pair<String, T>>,
    current: T?,
    onDismiss: () -> Unit,
    onPick: (T) -> Unit,
) {
    DropdownMenu(expanded = true, onDismissRequest = onDismiss) {
        for ((label, value) in options) {
            DropdownMenuItem(
                text = { Text(label) },
                trailingIcon = {
                    if (value == current) {
                        Icon(
                            Icons.Default.Check,
                            contentDescription = stringResource(R.string.calendar_option_current),
                            modifier = Modifier.testTag(QuickSheetTags.OPTION_CURRENT),
                        )
                    }
                },
                onClick = {
                    onPick(value)
                    onDismiss()
                },
                modifier = Modifier.testTag(QuickSheetTags.option(label)),
            )
        }
    }
}
