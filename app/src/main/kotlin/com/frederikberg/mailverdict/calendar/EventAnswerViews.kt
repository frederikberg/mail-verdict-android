package com.frederikberg.mailverdict.calendar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contacts.addressLines
import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.EventReminder
import com.frederikberg.mailverdict.contract.Partstat
import com.frederikberg.mailverdict.kit.calendar.AnswerStatus
import com.frederikberg.mailverdict.kit.calendar.CalendarColor
import com.frederikberg.mailverdict.kit.calendar.EventPage
import com.frederikberg.mailverdict.kit.calendar.EventReplyConfirmation
import com.frederikberg.mailverdict.kit.calendar.ReminderPresets
import com.frederikberg.mailverdict.kit.calendar.Reply

object EventAnswerTags {
    const val SHEET = "reply-confirmation"
    const val SEND = "reply-confirmation-send"
    const val SILENT = "reply-confirmation-silent"
    const val CLOSE = "reply-confirmation-close"
    const val NOTE = "reply-confirmation-note"
    const val REMINDER = "reply-confirmation-reminder"
    const val SCOPE = "reply-confirmation-scope"
    const val MARK_READ = "reply-confirmation-mark-read"
    const val BLOCKING = "reply-confirmation-blocking"
    const val REMINDERS = "reminders-list"
    const val REMINDERS_ADD = "reminders-add"
    const val REMINDERS_DONE = "reminders-done"
    const val REMINDERS_CLOSE = "reminders-close"
    const val REMINDERS_FAILURE = "reminders-failure"
    const val MOVE = "move-picker"

    fun reminderOption(index: Int) = "reply-confirmation-reminder:$index"

    fun reminderRow(index: Int) = "reminders-row:$index"

    fun reminderRemove(index: Int) = "reminders-remove:$index"

    fun moveTarget(id: String) = "move-target:$id"
}

/** The gap between the three answers. */
private val ANSWER_GAP = 8.dp

/** An answer button's room beside its words: the padding at both ends and the outline. */
private val ANSWER_CHROME = 6.dp * 2 + 2.dp

/** An answer's icon and its gap, which the button leaves out before it gives up standing beside the others. */
private val ANSWER_ICON = 18.dp + 4.dp

/** A segment's room beside its words: the check of the chosen one and its gap, the padding at both ends, the outline. */
private val SEGMENT_CHROME = 18.dp + 8.dp + 12.dp * 2 + 2.dp

/** Whether each of [labels] fits one of [count] places side by side in [width], [chrome] beside its words, at the text size in use. */
@Composable
internal fun fitsSideBySide(
    labels: List<String>,
    count: Int,
    width: Dp,
    chrome: Dp,
    gap: Dp = 0.dp,
): Boolean {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelLarge
    val density = LocalDensity.current
    val widest = labels.maxOf { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width }
    return with(density) { widest.toDp() } + chrome <= (width - gap * (count - 1)) / count
}

/**
 * The answer bar at the bottom of an invitation: whom a tap tells and as whom, the three answers with the
 * current one filled, and under them what became of the reply. A tap opens the reply confirmation, where the
 * person also picks which events the answer is for; nothing is mailed from here. The three answers stand side
 * by side where each one's words fit a third of the bar, at the width and text size in use, with their icons where
 * those fit too; else one button opens them.
 */
@Composable
internal fun EventAnswerBar(
    bar: EventPage.AnswerBar,
    status: AnswerStatus?,
    busy: Boolean,
    colors: CalendarColors,
    callbacks: EventPageCallbacks,
) {
    Surface(tonalElevation = 3.dp, shadowElevation = 3.dp, modifier = Modifier.testTag(EventPageTags.ANSWER_BAR)) {
        Column(
            Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                bar.header,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val labels = Reply.entries.map { it.label }
                val count = Reply.entries.size
                val withIcons = fitsSideBySide(labels, count, maxWidth, ANSWER_CHROME + ANSWER_ICON, ANSWER_GAP)
                if (withIcons || fitsSideBySide(labels, count, maxWidth, ANSWER_CHROME, ANSWER_GAP)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(ANSWER_GAP)) {
                        for (reply in Reply.entries) {
                            AnswerButton(reply, bar.current, busy, colors, withIcons, Modifier.weight(1f)) {
                                callbacks.onAnswer(reply)
                            }
                        }
                    }
                } else {
                    AnswerMenu(bar.current, busy, colors, callbacks.onAnswer)
                }
            }
            status?.let { AnswerStatusLine(it, colors, callbacks) }
        }
    }
}

/**
 * The confirmation's "Applies to": this event or the whole series, the chosen one ticked. Two segments where
 * each one's words fit half the width at the text size in use; else the two one under the other.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeriesSwitch(
    wholeSeries: Boolean,
    modifier: Modifier,
    onChange: (Boolean) -> Unit,
) = BoxWithConstraints(modifier) {
    val choices = listOf(false to R.string.calendar_event_this_event, true to R.string.calendar_event_whole_series)
    val labels = choices.map { stringResource(it.second) }
    if (!fitsSideBySide(labels, choices.size, maxWidth, SEGMENT_CHROME)) {
        // One under the other, both in sight, rather than behind a menu.
        Column(Modifier.selectableGroup()) {
            choices.forEachIndexed { index, (series, _) ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .selectable(selected = wholeSeries == series, role = Role.RadioButton) { onChange(series) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = wholeSeries == series, onClick = null)
                    Spacer(Modifier.width(12.dp))
                    Text(labels[index], style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        return@BoxWithConstraints
    }
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        choices.forEachIndexed { index, (series, label) ->
            SegmentedButton(
                selected = wholeSeries == series,
                onClick = { onChange(series) },
                shape = SegmentedButtonDefaults.itemShape(index, choices.size),
            ) { Text(stringResource(label), maxLines = 1) }
        }
    }
}

internal fun Reply.color(colors: CalendarColors, error: Color): Color =
    when (this) {
        Reply.Accepted -> colors.accepted
        Reply.Tentative -> colors.waits
        Reply.Declined -> error
    }

@Composable
private fun Reply.icon(): ImageVector =
    when (this) {
        Reply.Accepted -> Icons.Default.Check
        Reply.Tentative -> ImageVector.vectorResource(R.drawable.ic_calendar_tentative)
        Reply.Declined -> Icons.Default.Close
    }

/** One answer, outlined in its colour; the current one filled. [icon] where there is room for it beside the words. */
@Composable
private fun AnswerButton(
    reply: Reply,
    current: Partstat?,
    busy: Boolean,
    colors: CalendarColors,
    icon: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val color = reply.color(colors, MaterialTheme.colorScheme.error)
    val padding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)
    val content: @Composable () -> Unit = {
        if (icon) {
            Icon(reply.icon(), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(reply.label, maxLines = 1, softWrap = false, textAlign = TextAlign.Center)
    }
    val tagged =
        modifier
            .testTag(
                EventPageTags.answer(reply.partstat),
            ).semantics { selected = reply.partstat == current }
    if (reply.partstat == current) {
        Button(
            onClick = onClick,
            enabled = !busy,
            contentPadding = padding,
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = color,
                    contentColor = MaterialTheme.colorScheme.surface,
                ),
            modifier = tagged,
        ) { content() }
    } else {
        OutlinedButton(
            onClick = onClick,
            enabled = !busy,
            contentPadding = padding,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = color),
            border = BorderStroke(1.dp, color.copy(alpha = if (busy) 0.3f else 0.6f)),
            modifier = tagged,
        ) { content() }
    }
}

/** At a large text size: one button that opens the three, in the colour of the answer it shows, so the colour that says it stays. */
@Composable
private fun AnswerMenu(
    current: Partstat?,
    busy: Boolean,
    colors: CalendarColors,
    onAnswer: (Reply) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val reply = EventReplyConfirmation.reply(current)
    val color = reply?.color(colors, MaterialTheme.colorScheme.error) ?: MaterialTheme.colorScheme.primary
    Box {
        Button(
            onClick = { open = true },
            enabled = !busy,
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = color,
                    contentColor = MaterialTheme.colorScheme.surface,
                ),
            modifier = Modifier.fillMaxWidth().testTag(EventPageTags.ANSWER_MENU),
        ) {
            reply?.let { Icon(it.icon(), contentDescription = null, modifier = Modifier.size(18.dp)) }
            Spacer(Modifier.width(6.dp))
            Text(
                reply?.let { EventReplyConfirmation.answerWord(it) }
                    ?: stringResource(R.string.calendar_event_answer_menu),
            )
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (choice in Reply.entries) {
                DropdownMenuItem(
                    text = { Text(choice.label) },
                    leadingIcon = {
                        Icon(
                            choice.icon(),
                            contentDescription = null,
                            tint = choice.color(colors, MaterialTheme.colorScheme.error),
                        )
                    },
                    trailingIcon = { if (choice == reply) Icon(Icons.Default.Check, contentDescription = null) },
                    onClick = {
                        open = false
                        onAnswer(choice)
                    },
                    modifier = Modifier.testTag(EventPageTags.answer(choice.partstat)),
                )
            }
        }
    }
}

/**
 * "Reply sent to Mira Klein 14:03", "Sending to Mira Klein…", the amber "Your answer was not sent to Mira
 * Klein." with Send again, or "No reply to Mira Klein was mailed from MailVerdict." with Send one, each button
 * only while the server can be reached.
 */
@Composable
private fun AnswerStatusLine(
    status: AnswerStatus,
    colors: CalendarColors,
    callbacks: EventPageCallbacks,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag(EventPageTags.ANSWER_STATUS)) {
        if (status.waits) {
            Icon(Icons.Default.Warning, contentDescription = null, tint = colors.waits, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            status.text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (status.waits) FontWeight.SemiBold else FontWeight.Normal,
            color = if (status.waits) colors.waits else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        val action =
            when {
                status.offersSendAgain -> R.string.calendar_event_send_again to callbacks.onSendAgain
                status.offersSendOne -> R.string.calendar_event_send_one to callbacks.onSendOne
                else -> null
            }
        action?.let { (label, onClick) ->
            TextButton(onClick = onClick, modifier = Modifier.testTag(EventPageTags.ANSWER_STATUS_ACTION)) {
                Text(stringResource(label))
            }
        }
    }
}

/** What the reply confirmation holds while it is open: the person's choices, and what keeps the answer from going. */
data class ReplySheetState(
    val confirmation: EventReplyConfirmation,
    val wholeSeries: Boolean,
    val busy: Boolean,
    val offline: Boolean,
    val failure: String?,
    /** Why the reminder chosen here will not ring on this phone; null when nothing keeps it from ringing. */
    val reminderLine: EventPage.ObstacleLine? = null,
)

class ReplySheetCallbacks(
    val onWholeSeries: (Boolean) -> Unit,
    /** Every keystroke of the note, so it is kept wherever the sheet goes. */
    val onNote: (String) -> Unit,
    val onSend: (reminder: EventReplyConfirmation.ReminderChoice?, sendReply: Boolean, markRead: Boolean) -> Unit,
    val onCancel: () -> Unit,
)

/**
 * The reply confirmation's content: which event, the overlap, whom it tells and from which address, which
 * events it applies to, the reminder, a note and the invitation mail; Send reply and the silent answer pinned
 * at its bottom over a hairline, above the keyboard too, so the question and its answer are always on one
 * screen, while the form keeps a usable height above them. A refusal, or no connection, is said over Send reply
 * with everything still in place.
 */
@Composable
fun ReplyConfirmationContent(
    state: ReplySheetState,
    initialNote: String,
    colors: CalendarColors,
    callbacks: ReplySheetCallbacks,
    modifier: Modifier = Modifier,
) {
    val confirmation = state.confirmation
    // The field is authoritative while it is open; every change is written out to where the note is kept.
    var note by rememberSaveable { mutableStateOf(initialNote) }
    var reminderIndex by rememberSaveable {
        mutableIntStateOf(
            confirmation.reminderOptions.indexOfFirst { it.choice == confirmation.reminder }.coerceAtLeast(0),
        )
    }
    var markRead by rememberSaveable { mutableStateOf(true) }
    val reminder = confirmation.reminderOptions.getOrNull(reminderIndex)?.choice
    val marksRead = confirmation.offersMarkRead && markRead
    val footer: @Composable (Modifier) -> Unit = { footerModifier ->
        ReplyButtons(state, confirmation, colors, note.isNotBlank(), footerModifier) { sendReply ->
            callbacks.onSend(reminder, sendReply, marksRead)
        }
    }
    // The buttons stay pinned under the form only while the form keeps a usable height above them (a phone on its
    // side, the keyboard up); otherwise they end the one scrolling column, so what is typed stays in sight.
    BoxWithConstraints(modifier.fillMaxSize().imePadding().testTag(EventAnswerTags.SHEET)) {
        val density = LocalDensity.current
        var headerHeight by remember { mutableIntStateOf(0) }
        var footerHeight by remember { mutableIntStateOf(0) }
        val room = with(density) { maxHeight - (headerHeight + footerHeight).toDp() }
        val pinned = footerHeight == 0 || room >= MIN_FORM_ROOM
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.onSizeChanged { headerHeight = it.height }) {
                SheetHeader(
                    confirmation.title,
                    enabled = !state.busy,
                    closeTag = EventAnswerTags.CLOSE,
                    onClose = callbacks.onCancel,
                )
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Column(
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ReplyForm(state, confirmation, colors, callbacks, note, { note = it }, reminderIndex, {
                        reminderIndex = it
                    }, markRead) { markRead = !markRead }
                }
                if (!pinned) footer(Modifier.onSizeChanged { footerHeight = it.height })
            }
            if (pinned) footer(Modifier.onSizeChanged { footerHeight = it.height })
        }
    }
}

/** The reply confirmation's fields, top to bottom, in the one scrolling column. */
@Composable
private fun ReplyForm(
    state: ReplySheetState,
    confirmation: EventReplyConfirmation,
    colors: CalendarColors,
    callbacks: ReplySheetCallbacks,
    note: String,
    onNote: (String) -> Unit,
    reminderIndex: Int,
    onReminder: (Int) -> Unit,
    markRead: Boolean,
    onMarkRead: () -> Unit,
) {
    EventCard(confirmation, colors)
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
            Fact(stringResource(R.string.calendar_reply_to), confirmation.recipient)
            HorizontalDivider()
            Fact(stringResource(R.string.calendar_reply_from), confirmation.fromAddress)
            if (confirmation.offersSeriesChoice) {
                HorizontalDivider()
                Column(Modifier.padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        stringResource(R.string.calendar_reply_applies_to),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    SeriesSwitch(
                        state.wholeSeries,
                        Modifier.fillMaxWidth().testTag(EventAnswerTags.SCOPE),
                        callbacks.onWholeSeries,
                    )
                }
            }
            confirmation.scopeLine?.let {
                HorizontalDivider()
                Text(
                    it,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
            if (confirmation.reminderOptions.isNotEmpty()) {
                HorizontalDivider()
                ReminderChoiceRow(confirmation, reminderIndex, onReminder)
                state.reminderLine?.let {
                    Box(Modifier.padding(bottom = 8.dp)) { ReminderObstacleLine(it, colors) }
                }
            }
            HorizontalDivider()
            OutlinedTextField(
                value = note,
                onValueChange = {
                    onNote(it)
                    callbacks.onNote(it)
                },
                placeholder = { Text(confirmation.notePlaceholder) },
                minLines = 1,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag(EventAnswerTags.NOTE),
            )
        }
    }
    if (confirmation.offersMarkRead) {
        Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Switch, onClick = onMarkRead)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .testTag(EventAnswerTags.MARK_READ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.calendar_reply_mark_read),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = markRead, onCheckedChange = null)
            }
        }
    }
}

/**
 * Send reply and the silent answer over a hairline, which says the form goes on above them; a refusal, or no
 * connection, is said over Send reply with everything still in place.
 */
@Composable
private fun ReplyButtons(
    state: ReplySheetState,
    confirmation: EventReplyConfirmation,
    colors: CalendarColors,
    hasNote: Boolean,
    modifier: Modifier,
    onSend: (sendReply: Boolean) -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        HorizontalDivider()
        Column(
            Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = 20.dp,
                ).padding(top = 10.dp, bottom = 8.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val blocking = if (state.offline) EventReplyConfirmation.NEEDS_CONNECTION else state.failure
            blocking?.let {
                Row(Modifier.padding(bottom = 6.dp).testTag(EventAnswerTags.BLOCKING)) {
                    val tint = if (state.offline) colors.waits else MaterialTheme.colorScheme.error
                    Icon(Icons.Default.Warning, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = tint)
                }
            }
            Button(
                onClick = { onSend(true) },
                enabled = !state.busy && !state.offline,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(EventAnswerTags.SEND),
            ) {
                if (state.busy) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(EventReplyConfirmation.SEND_TITLE)
            }
            confirmation.silentTitle?.let { title ->
                TextButton(
                    onClick = { onSend(false) },
                    enabled = !state.busy && !state.offline,
                    modifier = Modifier.fillMaxWidth().testTag(EventAnswerTags.SILENT),
                ) { Text(title, textAlign = TextAlign.Center) }
                if (hasNote) {
                    Text(
                        EventReplyConfirmation.SILENT_NOTE_LINE,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/** The least height a sheet's form keeps above buttons pinned under it; with less, the buttons scroll with it. */
private val MIN_FORM_ROOM = 240.dp

/** The event answered, at the top: for the answer on record what goes out to whom, then its name, when, how it repeats, and what it overlaps. */
@Composable
private fun EventCard(
    confirmation: EventReplyConfirmation,
    colors: CalendarColors,
) {
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                confirmation.recordLine?.let {
                    Text(it, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                }
                Text(
                    confirmation.eventTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(confirmation.eventTime, style = MaterialTheme.typography.bodyMedium)
                confirmation.repeatSentence?.let {
                    Hanging(
                        ImageVector.vectorResource(R.drawable.ic_calendar_repeat),
                        MaterialTheme.colorScheme.onSurfaceVariant,
                    ) {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            confirmation.overlap?.let { overlap ->
                Surface(color = colors.waitsContainer, modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.padding(14.dp)) {
                        Hanging(Icons.Default.Warning, colors.waits) {
                            Text(
                                buildAnnotatedString { appendEmphasized(overlap, confirmation.overlapTitles) },
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A line whose wrapped words hang beside its symbol instead of running back under it. */
@Composable
private fun Hanging(
    icon: ImageVector,
    tint: Color,
    text: @Composable () -> Unit,
) {
    Row {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.padding(top = 1.dp).size(18.dp))
        Spacer(Modifier.width(8.dp))
        text()
    }
}

@Composable
private fun Fact(
    label: String,
    value: String,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.width(12.dp))
        // An address too long for its room breaks after its "@", never inside a name.
        BoxWithConstraints(Modifier.weight(1f)) {
            val style = MaterialTheme.typography.bodyLarge
            Text(
                if ('@' in value) addressLines(value, style, maxWidth) else value,
                style = style,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReminderChoiceRow(
    confirmation: EventReplyConfirmation,
    index: Int,
    onPick: (Int) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        // The choice at the row's end, under the other rows' values; under the words where the two do not fit one line.
        FlowRow(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.DropdownList) { open = true }
                .padding(vertical = 12.dp)
                .testTag(EventAnswerTags.REMINDER),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.calendar_reply_reminder), style = MaterialTheme.typography.bodyLarge)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    confirmation.reminderOptions
                        .getOrNull(index)
                        ?.title
                        .orEmpty(),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            confirmation.reminderOptions.forEachIndexed { at, option ->
                DropdownMenuItem(
                    text = { Text(option.title) },
                    trailingIcon = { if (at == index) Icon(Icons.Default.Check, contentDescription = null) },
                    onClick = {
                        open = false
                        onPick(at)
                    },
                    modifier = Modifier.testTag(EventAnswerTags.reminderOption(at)),
                )
            }
        }
    }
}

/** A sheet's top: the close X, then its title at the start, as a Material sheet has it; its confirming button is at its bottom. */
@Composable
private fun SheetHeader(
    title: String,
    enabled: Boolean,
    closeTag: String,
    onClose: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose, enabled = enabled, modifier = Modifier.testTag(closeTag)) {
            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.calendar_close))
        }
        Spacer(Modifier.width(4.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    }
}

/** The reminders' Change list as the person left it, and what keeps it from being taken. */
data class RemindersSheetState(
    val reminders: List<EventReminder>,
    val allDay: Boolean,
    val wholeSeries: Boolean,
    /** The list is on its way to the server. */
    val busy: Boolean,
    /** Why the last Done was not taken, in the server's words. */
    val failure: String?,
)

/**
 * The reminders' Change list: this event's reminders, each with a remove button and opening the times to
 * replace it in one step, and Add reminder with the presets that fit the event. Done, filled at the bottom,
 * saves at once without the form and without mailing anyone; a refusal is said over it with the list as it was.
 */
@Composable
fun RemindersContent(
    state: RemindersSheetState,
    words: (EventReminder) -> String,
    onChange: (List<EventReminder>) -> Unit,
    onDone: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reminders = state.reminders

    // In the order the page lists them: the nearest reminder first.
    fun sorted(list: List<EventReminder>) = list.sortedByDescending { it.offsetMinutes ?: Int.MIN_VALUE }
    val available =
        ReminderPresets.reminders(state.allDay).filter { preset ->
            reminders.none { it.offsetMinutes == preset.offsetMinutes && it.at == null }
        }
    // One scrolling column: on a short window the list and Done scroll rather than fall off the sheet.
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).testTag(EventAnswerTags.REMINDERS)) {
        SheetHeader(
            stringResource(R.string.calendar_reminders_title),
            enabled = !state.busy,
            closeTag = EventAnswerTags.REMINDERS_CLOSE,
            onClose = onClose,
        )
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Column {
                reminders.forEachIndexed { index, reminder ->
                    ReminderRow(index, words(reminder), available.map { it to words(it) }, onRemove = {
                        onChange(reminders.filterIndexed { at, _ -> at != index })
                    }) { preset ->
                        onChange(sorted(reminders.filterIndexed { at, _ -> at != index } + preset))
                    }
                    HorizontalDivider(Modifier.padding(start = 16.dp))
                }
                PresetMenu(available.map { it to words(it) }, enabled = available.isNotEmpty()) { preset ->
                    onChange(sorted(reminders + preset))
                }
            }
        }
        Text(
            stringResource(
                if (state.wholeSeries) R.string.calendar_reminders_series else R.string.calendar_reminders_own,
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 30.dp, vertical = 4.dp),
        )
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            state.failure?.let {
                Row(Modifier.testTag(EventAnswerTags.REMINDERS_FAILURE)) {
                    val tint = MaterialTheme.colorScheme.error
                    Icon(Icons.Default.Warning, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = tint)
                }
            }
            Button(
                onClick = onDone,
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(EventAnswerTags.REMINDERS_DONE),
            ) {
                if (state.busy) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text(stringResource(R.string.calendar_reminders_done))
            }
        }
    }
}

@Composable
private fun ReminderRow(
    index: Int,
    text: String,
    presets: List<Pair<EventReminder, String>>,
    onRemove: () -> Unit,
    onReplace: (EventReminder) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val remove = stringResource(R.string.calendar_reminders_remove, text)
    // As the form lists a reminder: its words first, the mark that takes it out at the row's end.
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.testTag(EventAnswerTags.reminderRow(index)),
    ) {
        // The words and the arrow open the times, and the one picked takes its place: "1 h before" becomes "30 min before" in one step.
        Box(Modifier.weight(1f)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.DropdownList) { open = true }
                    .padding(start = 16.dp, top = 14.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Icon(
                    Icons.Default.ArrowDropDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                for ((preset, words) in presets) {
                    DropdownMenuItem(text = { Text(words) }, onClick = {
                        open = false
                        onReplace(preset)
                    })
                }
            }
        }
        IconButton(
            onClick = onRemove,
            modifier =
                Modifier
                    .padding(end = 4.dp)
                    .testTag(
                        EventAnswerTags.reminderRemove(index),
                    ).semantics { contentDescription = remove },
        ) {
            // The form's mark for taking a line out, not a cross: the sheet's own X closes it.
            Icon(
                ImageVector.vectorResource(R.drawable.ic_contact_remove),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PresetMenu(
    presets: List<Pair<EventReminder, String>>,
    enabled: Boolean,
    onPick: (EventReminder) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(
            onClick = { open = true },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp).testTag(EventAnswerTags.REMINDERS_ADD),
        ) {
            Text(stringResource(R.string.calendar_reminders_add), modifier = Modifier.weight(1f))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for ((preset, words) in presets) {
                DropdownMenuItem(text = { Text(words) }, onClick = {
                    open = false
                    onPick(preset)
                })
            }
        }
    }
}

/** "Move to another calendar": the writable calendars, the current one ticked. */
@Composable
fun MovePickerDialog(
    calendars: List<CalendarResponse>,
    current: String?,
    onPick: (CalendarResponse) -> Unit,
    onDismiss: () -> Unit,
) {
    val currentWord = stringResource(R.string.calendar_move_current)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.calendar_move_title)) },
        text = {
            Column(Modifier.testTag(EventAnswerTags.MOVE)) {
                for (calendar in calendars) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onPick(calendar) }
                            .padding(vertical = 12.dp)
                            .testTag(EventAnswerTags.moveTarget(calendar.id)),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color(CalendarColor.argb(CalendarColor.resolve(calendar))),
                            modifier = Modifier.size(12.dp),
                        ) {}
                        Spacer(Modifier.width(12.dp))
                        Text(
                            calendar.displayName,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                        if (calendar.id == current) {
                            Icon(
                                Icons.Default.Check,
                                contentDescription = currentWord,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.calendar_reply_cancel)) } },
    )
}
