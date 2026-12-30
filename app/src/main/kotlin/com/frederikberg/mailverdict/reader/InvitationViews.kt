package com.frederikberg.mailverdict.reader

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.contract.EventInstanceOut
import com.frederikberg.mailverdict.contract.Partstat
import com.frederikberg.mailverdict.kit.calendar.CalendarClock
import com.frederikberg.mailverdict.kit.calendar.CalendarColor
import com.frederikberg.mailverdict.kit.calendar.CardButton
import com.frederikberg.mailverdict.kit.calendar.EventLinks
import com.frederikberg.mailverdict.kit.calendar.InvitationCard
import com.frederikberg.mailverdict.kit.calendar.InvitationCard.Section
import com.frederikberg.mailverdict.kit.calendar.RecurrenceSentence
import com.frederikberg.mailverdict.kit.calendar.Reply
import com.frederikberg.mailverdict.kit.calendar.ReplyConfirmation
import com.frederikberg.mailverdict.kit.format.MailFormat
import java.time.Instant
import java.time.ZoneId

object InvitationTags {
    const val CARD = "invitation-card"
    const val ADD = "invitation-add"
    const val ALWAYS_USE = "invitation-always-use"
    const val DETAILS = "invitation-details"
    const val NOTE = "invitation-note"
    const val RETRY = "invitation-retry"
    const val SEND_AGAIN = "invitation-send-again"
    const val CONFIRM_CHANGE = "invitation-confirm-change"
    const val SEND_REPLY = "invitation-send-reply"
    const val DONT_SEND = "invitation-dont-send"

    fun answer(reply: Reply) = "invitation-answer:${reply.name}"
}

/** What a tap on the card asks of the screen around it. */
class InvitationCallbacks(
    val onAnswer: (Reply) -> Unit = {},
    val onAdd: () -> Unit = {},
    val onDetails: () -> Unit = {},
    val onNote: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onSendAgain: () -> Unit = {},
    val onConfirmChange: () -> Unit = {},
)

private val danger: Color
    @Composable get() = MaterialTheme.colorScheme.error
private val amber = Color(0xFFB45309)

/** Three answers share the card's width, so each keeps less padding than a button on its own gets. */
private val ANSWER_PADDING = PaddingValues(horizontal = 8.dp, vertical = 8.dp)

/** A message's calendar invitation, with a bar in its calendar's colour; drawn natively, so it needs no script in the page. */
@Composable
fun InvitationCardView(
    card: InvitationCard,
    on: InvitationCallbacks,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val bar =
        when {
            card.cancelled -> colors.error
            card.barColor != null -> Color(CalendarColor.argb(card.barColor!!))
            else -> colors.outline
        }
    Surface(
        color = if (card.cancelled) colors.errorContainer.copy(alpha = 0.3f) else colors.surfaceContainerHigh,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag(InvitationTags.CARD),
    ) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(bar))
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.DateRange, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(card.title, style = MaterialTheme.typography.titleMedium)
                }
                Secondary(card.time)
                card.location?.let { Secondary(it) }
                card.organizer?.let { Secondary(it) }
                card.attendees?.let { Secondary(it) }
                card.sections.forEach { CardSection(it, on) }
            }
        }
    }
}

@Composable
private fun Secondary(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color, modifier = modifier)
}

@Composable
private fun CardSection(
    section: Section,
    on: InvitationCallbacks,
) {
    when (section) {
        is Section.InCalendar ->
            Text(
                buildAnnotatedString {
                    append(section.lead + " ")
                    pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold))
                    append(section.calendar)
                    pop()
                    append(section.version)
                },
                style = MaterialTheme.typography.bodyMedium,
            )
        is Section.Answers -> Answers(section, on)
        is Section.Line ->
            Secondary(
                section.text,
                color =
                    if (section.tone ==
                        InvitationCard.Tone.Danger
                    ) {
                        danger
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
            )
        is Section.Details -> SmallLink(section.label, InvitationTags.DETAILS, on.onDetails)
        is Section.AddToCalendar -> CardAction(section.button, Icons.Default.DateRange, InvitationTags.ADD, on.onAdd)
        is Section.Retry -> CardAction(section.button, Icons.Default.Refresh, InvitationTags.RETRY, on.onRetry)
        is Section.Review -> Review(section, on)
        is Section.Attendees ->
            Column {
                section.rows.forEach { (name, answer) ->
                    Row {
                        Text(name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Secondary(answer)
                    }
                }
            }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Answers(
    section: Section.Answers,
    on: InvitationCallbacks,
) {
    // In large text they take a second line rather than losing their last letters.
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        section.buttons.forEach { (reply, button) ->
            val icon =
                when (reply) {
                    Reply.Accepted -> Icons.Default.Check
                    Reply.Tentative -> null
                    Reply.Declined -> Icons.Default.Close
                }
            CardAction(
                button,
                icon,
                InvitationTags.answer(reply),
                { on.onAnswer(reply) },
                Modifier.weight(1f),
                contentPadding = ANSWER_PADDING,
            )
        }
    }
    section.notes.forEach { Secondary(it) }
    section.sending?.let {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(6.dp))
            Secondary(it)
        }
    }
    section.dead?.let { (text, button) ->
        Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.small) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                )
                CardAction(button, Icons.Default.Refresh, InvitationTags.SEND_AGAIN, on.onSendAgain)
            }
        }
    }
    section.comment?.let {
        Text(
            "“$it”",
            style = MaterialTheme.typography.bodyMedium,
            fontStyle = FontStyle.Italic,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    SmallLink(section.noteLabel, InvitationTags.NOTE, on.onNote, enabled = section.noteEnabled)
}

@Composable
private fun Review(
    section: Section.Review,
    on: InvitationCallbacks,
) {
    Surface(
        color = amber.copy(alpha = 0.12f),
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(section.warning, color = amber, style = MaterialTheme.typography.bodyMedium)
            Secondary(stringResource(R.string.invitation_claimed, section.claimedSender))
            Secondary(stringResource(R.string.invitation_actual, section.actualSender))
            Text(section.consequence, style = MaterialTheme.typography.bodyMedium)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CardAction(
                    section.confirm,
                    null,
                    InvitationTags.CONFIRM_CHANGE,
                    on.onConfirmChange,
                    destructive = section.destructive,
                )
                section.detailsLabel?.let { SmallLink(it, InvitationTags.DETAILS, on.onDetails) }
            }
        }
    }
}

/** One request-sending control: filled when it is the answer given, a spinner in place of its icon while its own request runs. */
@Composable
private fun CardAction(
    button: CardButton,
    icon: ImageVector?,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    destructive: Boolean = false,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
) {
    val content: @Composable () -> Unit = {
        when {
            button.busy -> CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            icon != null -> Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
        }
        if (button.busy || icon != null) Spacer(Modifier.width(6.dp))
        Text(button.label, maxLines = 1)
    }
    if (button.prominent) {
        Button(
            onClick = onClick,
            enabled = button.enabled,
            modifier = modifier.testTag(tag),
            contentPadding = contentPadding,
            colors =
                if (destructive) {
                    ButtonDefaults.buttonColors(
                        containerColor = danger,
                    )
                } else {
                    ButtonDefaults.buttonColors()
                },
        ) { content() }
    } else {
        FilledTonalButton(
            onClick = onClick,
            enabled = button.enabled,
            modifier = modifier.testTag(tag),
            contentPadding = contentPadding,
        ) { content() }
    }
}

@Composable
private fun SmallLink(
    label: String,
    tag: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    TextButton(onClick = onClick, enabled = enabled, modifier = Modifier.testTag(tag)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

/** What an answer mails, shown before it goes out; "Don't send" records the answer without telling the organizer. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReplyConfirmationSheet(
    initialNote: String,
    confirmation: (String) -> ReplyConfirmation?,
    onAnswer: (note: String, sendReply: Boolean) -> Unit,
    /** Closed without answering, by whichever way; the note stays for the next time. */
    onDismiss: (note: String) -> Unit,
) {
    var note by rememberSaveable { mutableStateOf(initialNote) }
    val shown = confirmation(note) ?: return
    ModalBottomSheet(
        onDismissRequest = { onDismiss(note) },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(shown.title, style = MaterialTheme.typography.titleLarge)
            Text(shown.routing, style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.invitation_reply_mail), style = MaterialTheme.typography.labelLarge)
            Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.small) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(shown.subject, style = MaterialTheme.typography.titleSmall)
                    Secondary(shown.text)
                    Secondary(shown.attachmentNote)
                }
            }
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text(stringResource(R.string.invitation_reply_note)) },
                minLines = 2,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                modifier = Modifier.fillMaxWidth(),
            ) {
                TextButton(onClick = { onDismiss(note) }) { Text(stringResource(R.string.invitation_cancel)) }
                TextButton(onClick = { onAnswer(note, false) }, modifier = Modifier.testTag(InvitationTags.DONT_SEND)) {
                    Text(stringResource(R.string.invitation_dont_send))
                }
                Button(onClick = { onAnswer(note, true) }, modifier = Modifier.testTag(InvitationTags.SEND_REPLY)) {
                    Text(stringResource(R.string.invitation_send_reply))
                }
            }
            Secondary(stringResource(R.string.invitation_dont_send_explained))
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** The note sent with the next answer, edited on its own. A tap beside it or Back keeps what was typed; only Cancel drops it. */
@Composable
fun InvitationNoteDialog(
    initial: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = { onSave(text) },
        title = { Text(stringResource(R.string.invitation_note_title)) },
        text = {
            Column {
                Secondary(stringResource(R.string.invitation_note_hint))
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    text,
                    { text = it },
                    label = { Text(stringResource(R.string.invitation_note)) },
                    minLines = 2,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text(stringResource(R.string.invitation_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.invitation_cancel)) } },
    )
}

/** The writable calendars an invitation can be added to, each with its colour. */
@Composable
fun CalendarPickerDialog(
    calendars: List<CalendarResponse>,
    onPick: (CalendarResponse) -> Unit,
    onDismiss: () -> Unit,
    /** The organizer whose later invitations can go to the same calendar; null where that is not offered. */
    alwaysUseFor: String? = null,
    alwaysUse: Boolean = false,
    onToggleAlwaysUse: () -> Unit = {},
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.invitation_add_to)) },
        text = {
            Column {
                calendars.forEach { calendar ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { onPick(calendar) }.padding(vertical = 12.dp),
                    ) {
                        Dot(CalendarColor.resolve(calendar))
                        Spacer(Modifier.width(12.dp))
                        Text(calendar.displayName, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                if (alwaysUseFor != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .toggleable(alwaysUse, role = Role.Switch) { onToggleAlwaysUse() }
                                .padding(vertical = 8.dp)
                                .testTag(InvitationTags.ALWAYS_USE),
                    ) {
                        Secondary(stringResource(R.string.invitation_always, alwaysUseFor), Modifier.weight(1f))
                        Switch(checked = alwaysUse, onCheckedChange = null)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.invitation_cancel)) } },
    )
}

@Composable
private fun Dot(color: String) {
    Box(Modifier.size(12.dp).background(Color(CalendarColor.argb(color)), CircleShape))
}

/** The event an invitation became, read-only: calendar screens are not part of this app, so this sheet is the whole of it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventDetailsSheet(
    load: suspend () -> Result<EventInstanceOut>,
    calendars: List<CalendarResponse>,
    onDismiss: () -> Unit,
) {
    var result by remember { mutableStateOf<Result<EventInstanceOut>?>(null) }
    var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(attempt) { result = load() }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.invitation_event_details),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.invitation_done)) }
            }
            val current = result
            when {
                current == null -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                current.isFailure ->
                    Column {
                        Text(
                            stringResource(
                                R.string.invitation_load_failed,
                                current.exceptionOrNull()?.message.orEmpty(),
                            ),
                        )
                        TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.reader_retry)) }
                    }
                else -> EventDetails(current.getOrThrow(), calendars)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun EventDetails(
    event: EventInstanceOut,
    calendars: List<CalendarResponse>,
) {
    val zone = event.tz?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.systemDefault()
    val uri = LocalUriHandler.current
    Text(event.summary.ifEmpty { "(no title)" }, style = MaterialTheme.typography.titleMedium)
    Field(
        stringResource(R.string.invitation_when),
        InvitationCard.eventTime(
            event.dtstart,
            event.dtend,
            event.allDay,
            CalendarClock(zone, DateFormat.is24HourFormat(LocalContext.current)),
        ),
    )
    if (event.tz != null && !event.allDay) Field(stringResource(R.string.invitation_time_zone), event.tz!!)
    EventLinks.meetingLink(listOf(event.location, event.description))?.let { meeting ->
        Button(onClick = { runCatching { uri.openUri(meeting.url) } }) { Text(meeting.label) }
    }
    event.location?.takeIf { it.isNotEmpty() }?.let { Field(stringResource(R.string.invitation_location), linked(it)) }
    event.organizer?.let {
        Field(stringResource(R.string.invitation_organizer), it.cn?.let { name -> "$name <${it.email}>" } ?: it.email)
    }
    val start = MailFormat.parseInstant(event.dtstart) ?: Instant.EPOCH
    RecurrenceSentence.describe(event.rrule, start, zone)?.let { Secondary("↻ $it") }
    if (event.attendees.isNotEmpty()) {
        HorizontalDivider()
        Text(stringResource(R.string.invitation_attendees), style = MaterialTheme.typography.labelLarge)
        event.attendees.forEach { attendee ->
            val (mark, tint) =
                when (attendee.partstat) {
                    Partstat.Accepted -> "✓" to Color(0xFF16A34A)
                    Partstat.Declined -> "✕" to danger
                    Partstat.Tentative -> "?" to Color(0xFFEA580C)
                    else -> "○" to MaterialTheme.colorScheme.onSurfaceVariant
                }
            Row {
                Text(mark, color = tint, modifier = Modifier.width(24.dp))
                Text(attendee.cn ?: attendee.email, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    calendars.firstOrNull { it.id == event.calendarId }?.let { calendar ->
        HorizontalDivider()
        Text(stringResource(R.string.invitation_calendar), style = MaterialTheme.typography.labelLarge)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dot(CalendarColor.resolve(calendar))
            Spacer(Modifier.width(8.dp))
            Text(calendar.displayName, style = MaterialTheme.typography.bodyMedium)
        }
    }
    event.description?.takeIf { it.isNotEmpty() }?.let {
        HorizontalDivider()
        Text(stringResource(R.string.invitation_notes), style = MaterialTheme.typography.labelLarge)
        SelectionContainer { Text(linked(it), style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
) = Field(label, AnnotatedString(value))

@Composable
private fun Field(
    label: String,
    value: AnnotatedString,
) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Plain text with its web links tappable; the text is never read as markup. */
@Composable
private fun linked(text: String): AnnotatedString {
    val color = MaterialTheme.colorScheme.primary
    return remember(text, color) {
        buildAnnotatedString {
            for (part in EventLinks.split(text)) {
                when (part) {
                    is EventLinks.Part.Text -> append(part.text)
                    is EventLinks.Part.Url ->
                        withLink(
                            LinkAnnotation.Url(
                                part.url,
                                TextLinkStyles(SpanStyle(color = color, textDecoration = TextDecoration.Underline)),
                            ),
                        ) { append(part.url) }
                }
            }
        }
    }
}
