package com.frederikberg.mailverdict.calendar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MailOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.Partstat
import com.frederikberg.mailverdict.kit.calendar.AnswerStatus
import com.frederikberg.mailverdict.kit.calendar.CalendarColor
import com.frederikberg.mailverdict.kit.calendar.EventNotes
import com.frederikberg.mailverdict.kit.calendar.EventPage
import com.frederikberg.mailverdict.kit.calendar.EventPageStore
import com.frederikberg.mailverdict.kit.calendar.Reply
import com.frederikberg.mailverdict.ui.Avatar

object EventPageTags {
    const val SCREEN = "event-page"
    const val MENU = "event-page-menu"
    const val LOADING = "event-page-loading"
    const val DELETED = "event-page-deleted"
    const val UNAVAILABLE = "event-page-unavailable"
    const val BACK = "event-page-back"
    const val PLACE = "event-page-place"
    const val ANSWER_BAR = "event-page-answer-bar"
    const val OBSTACLE = "event-page-obstacle"
    const val STAND_IN_BUTTON = "event-page-stand-in-button"

    fun status(kind: EventPage.StatusLine.Kind) = "event-page-status:$kind"

    fun action(title: String) = "event-page-action:$title"

    fun person(email: String) = "event-page-person:$email"

    fun menu(kind: EventPage.MenuEntry.Kind) = "event-page-menu:$kind"

    fun answer(answer: Partstat) = "event-page-answer:${answer.raw}"

    const val ANSWER_MENU = "event-page-answer-menu"
    const val ANSWER_STATUS = "event-page-answer-status"
    const val ANSWER_STATUS_ACTION = "event-page-answer-status-action"
    const val EDIT = "event-page-edit"
    const val CHANGE_REMINDERS = "event-page-change-reminders"
    const val CALENDAR_CHIP = "event-page-calendar-chip"
}

/** What the page draws: the page itself, or the state that stands in for it. */
sealed interface EventPageView {
    data object Loading : EventPageView

    data class Shown(
        val page: EventPage,
    ) : EventPageView

    data object Deleted : EventPageView

    data class Unavailable(
        val failure: EventPageStore.Failure,
    ) : EventPageView
}

/** What the page asks for. Each hands off: nothing here writes to the event. */
class EventPageCallbacks(
    val onBack: () -> Unit,
    val onAction: (EventPage.Action) -> Unit,
    val onOpenPlace: (EventPage.Place) -> Unit,
    val onCopyPlace: (EventPage.Place) -> Unit,
    val onOpenPerson: (EventPage.Person) -> Unit,
    /** A link, address or number tapped in the notes: the `https:`, `mailto:` or `tel:` it opens. */
    val onOpenNotesLink: (String) -> Unit,
    val onStatusAction: (EventPage.StatusAction) -> Unit,
    val onMenu: (EventPage.MenuEntry.Kind) -> Unit,
    /** A reminder line's Turn on, for what it names. */
    val onTurnOnNotifications: (EventPage.TurnOn) -> Unit,
    val onRetry: () -> Unit,
    /** Accept, Tentative or Decline on the bar: the reply confirmation, which asks which events it is for. */
    val onAnswer: (Reply) -> Unit = {},
    /** "Send again" under the bar: the answer on record, through its confirmation once more. */
    val onSendAgain: () -> Unit = {},
    /** "Send one" under the bar: the answer on record, mailed now, where none was. */
    val onSendOne: () -> Unit = {},
    /** Change or Add beside the reminders: their list. */
    val onChangeReminders: () -> Unit = {},
    /** Edit in the top bar, on an event the person owns or organizes; null where the form cannot open. */
    val onEdit: (() -> Unit)? = null,
)

/** What the answer bar says about the answer in flight and the reply: the line under it, and whether its buttons wait. */
data class EventAnswerState(
    val status: AnswerStatus? = null,
    val busy: Boolean = false,
)

/**
 * An event's page, pushed from the row that was tapped: the calendar, title and time first, then the status
 * cards in their fixed order, one paragraph each; the buttons that hand the event on, place and reminders,
 * who is invited, notes. An invitation has the answer bar at the bottom: whom an answer tells, the three
 * answers with the current one filled, and under them what became of the reply.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventPageScreen(
    view: EventPageView,
    callbacks: EventPageCallbacks,
    answer: EventAnswerState = EventAnswerState(),
    /** The title of the event the page showed before it was deleted, for the words that say so. */
    deletedTitle: String? = null,
    snackbar: SnackbarHostState? = null,
) {
    val colors = rememberCalendarColors()
    val page = (view as? EventPageView.Shown)?.page
    Scaffold(
        modifier = Modifier.testTag(EventPageTags.SCREEN),
        snackbarHost = { snackbar?.let { SnackbarHost(it) } },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = callbacks.onBack, modifier = Modifier.testTag(EventPageTags.BACK)) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.calendar_event_back),
                        )
                    }
                },
                title = {},
                actions = {
                    val edit = callbacks.onEdit
                    if (page != null && page.canEdit && edit != null) {
                        IconButton(onClick = edit, modifier = Modifier.testTag(EventPageTags.EDIT)) {
                            Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.calendar_edit))
                        }
                    }
                    if (page != null && page.menu.isNotEmpty()) PageMenu(page.menu, callbacks.onMenu)
                },
            )
        },
        bottomBar = {
            page?.answerBar?.let { bar ->
                EventAnswerBar(bar, page.barStatus(answer.status), answer.busy, colors, callbacks)
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (view) {
                EventPageView.Loading ->
                    CircularProgressIndicator(Modifier.align(Alignment.Center).testTag(EventPageTags.LOADING))
                is EventPageView.Shown -> PageBody(view.page, colors, callbacks)
                EventPageView.Deleted ->
                    StandIn(
                        tag = EventPageTags.DELETED,
                        // A 404 also follows a calendar unshared or switched off: "no longer in your calendars" is
                        // true in every case, and names the event the person was reading.
                        title =
                            deletedTitle?.let { stringResource(R.string.calendar_event_gone, it) }
                                ?: stringResource(R.string.calendar_event_gone_untitled),
                        body = stringResource(R.string.calendar_event_deleted_body),
                        button = stringResource(R.string.calendar_event_gone_back),
                        onButton = callbacks.onBack,
                    )
                is EventPageView.Unavailable ->
                    StandIn(
                        tag = EventPageTags.UNAVAILABLE,
                        title =
                            stringResource(
                                if (view.failure == EventPageStore.Failure.Unreachable) {
                                    R.string.calendar_event_not_on_phone
                                } else {
                                    R.string.calendar_event_not_loaded
                                },
                            ),
                        body =
                            when (val failure = view.failure) {
                                EventPageStore.Failure.Unreachable ->
                                    stringResource(
                                        R.string.calendar_event_not_on_phone_body,
                                    )
                                is EventPageStore.Failure.Failed -> failure.message
                            },
                        button = stringResource(R.string.calendar_try_again),
                        onButton = callbacks.onRetry,
                    )
            }
        }
    }
}

@Composable
private fun PageMenu(
    entries: List<EventPage.MenuEntry>,
    onMenu: (EventPage.MenuEntry.Kind) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag(EventPageTags.MENU)) {
            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.calendar_more))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (entry in entries) {
                // A disabled entry takes the menu's disabled colour, icon and words alike.
                val destructive = entry.isDestructive && entry.isEnabled
                DropdownMenuItem(
                    text = {
                        Text(
                            entry.title,
                            color = if (destructive) MaterialTheme.colorScheme.error else Color.Unspecified,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            menuIcon(entry.kind),
                            contentDescription = null,
                            tint = if (destructive) MaterialTheme.colorScheme.error else LocalContentColor.current,
                        )
                    },
                    enabled = entry.isEnabled,
                    onClick = {
                        open = false
                        onMenu(entry.kind)
                    },
                    modifier = Modifier.testTag(EventPageTags.menu(entry.kind)),
                )
            }
        }
    }
}

@Composable
private fun menuIcon(kind: EventPage.MenuEntry.Kind): ImageVector =
    when (kind) {
        EventPage.MenuEntry.Kind.Duplicate -> ImageVector.vectorResource(R.drawable.ic_calendar_copy)
        EventPage.MenuEntry.Kind.ShowInCalendar -> Icons.Default.DateRange
        EventPage.MenuEntry.Kind.ShareAsText -> Icons.Default.Share
        EventPage.MenuEntry.Kind.Delete, EventPage.MenuEntry.Kind.RemoveFromCalendar -> Icons.Default.Delete
        EventPage.MenuEntry.Kind.MoveToCalendar -> ImageVector.vectorResource(R.drawable.ic_calendar_folder)
        EventPage.MenuEntry.Kind.ShowAsFree, EventPage.MenuEntry.Kind.ShowAsBusy -> Icons.Default.DateRange
    }

@Composable
private fun PageBody(
    page: EventPage,
    colors: CalendarColors,
    callbacks: EventPageCallbacks,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // The event's name and time first; what is special about it after, so the title never sinks under its cards.
        Header(page, colors, callbacks.onMenu)
        if (page.statusLines.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (line in page.statusLines) StatusLine(line, colors, callbacks.onStatusAction)
            }
        }
        if (page.actions.isNotEmpty()) ActionButtons(page.actions, page.joinIsProminent, callbacks.onAction)
        DetailsCard(page, colors, callbacks)
        People(page, colors, callbacks.onOpenPerson)
        if (page.notes.isNotEmpty()) Notes(page.notes, callbacks.onOpenNotesLink)
        if (page.showsAsFree) {
            Text(
                stringResource(R.string.calendar_event_show_free),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StatusLine(
    line: EventPage.StatusLine,
    colors: CalendarColors,
    onAction: (EventPage.StatusAction) -> Unit,
) {
    val (tint, container) =
        when (line.tone) {
            EventPage.StatusLine.Tone.Plain ->
                MaterialTheme.colorScheme.onSurfaceVariant to
                    MaterialTheme.colorScheme.surfaceVariant
            EventPage.StatusLine.Tone.Warning -> colors.waits to colors.waitsContainer
            // A tint of the error colour rather than its container, which is loud in the dark theme.
            EventPage.StatusLine.Tone.Failure ->
                MaterialTheme.colorScheme.error to
                    MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
        }
    if (line.kind == EventPage.StatusLine.Kind.ReadOnly) {
        // A quiet line, as the design draws it: a fact about the calendar, not a fault.
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp).testTag(EventPageTags.status(line.kind))) {
            Icon(Icons.Default.Lock, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text(
                line.lead,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    val actions =
        listOfNotNull(
            line.action?.let { action -> line.actionTitle?.let { it to { onAction(action) } } },
            line.secondAction?.let { action -> line.secondActionTitle?.let { it to { onAction(action) } } },
        )
    Line(
        icon = statusIcon(line.kind),
        tint = tint,
        container = container,
        lead = line.lead,
        text = line.text,
        actions = actions,
        tag = EventPageTags.status(line.kind),
        emphasized = line.emphasized,
        // The answer's one card: its headline on a line of its own, then one short line for each fact.
        leadAlone = line.isAnswerCard,
        outlined = line.tone == EventPage.StatusLine.Tone.Warning,
    )
}

@Composable
private fun statusIcon(kind: EventPage.StatusLine.Kind): ImageVector =
    when (kind) {
        EventPage.StatusLine.Kind.Offline -> ImageVector.vectorResource(R.drawable.ic_calendar_offline)
        EventPage.StatusLine.Kind.Cancelled -> ImageVector.vectorResource(R.drawable.ic_calendar_cancelled)
        EventPage.StatusLine.Kind.OnThisPhoneOnly -> ImageVector.vectorResource(R.drawable.ic_calendar_not_sent)
        EventPage.StatusLine.Kind.CouldNotBeSaved,
        EventPage.StatusLine.Kind.ChangeNotKept,
        EventPage.StatusLine.Kind.HeldByMail,
        EventPage.StatusLine.Kind.AnswerNotSent,
        EventPage.StatusLine.Kind.Overlap,
        -> Icons.Default.Warning
        EventPage.StatusLine.Kind.CannotAnswer -> Icons.Default.MailOutline
        // A cross in a circle: a bare cross at a card's edge reads as its close button.
        EventPage.StatusLine.Kind.Declined -> ImageVector.vectorResource(R.drawable.ic_calendar_declined)
        EventPage.StatusLine.Kind.Exception -> ImageVector.vectorResource(R.drawable.ic_calendar_repeat)
        EventPage.StatusLine.Kind.ReadOnly -> Icons.Default.Lock
    }

/**
 * One card of the catalogue's look: an icon and one paragraph, its bold lead first, the words after it, and
 * the things it lets the person do as links at its end, so a card is as tall as its words.
 */
@Composable
private fun Line(
    icon: ImageVector,
    tint: Color,
    container: Color,
    lead: String,
    text: String?,
    actions: List<Pair<String, () -> Unit>>,
    tag: String,
    emphasized: List<String> = emptyList(),
    leadAlone: Boolean = false,
    /** Something that waits for the person: amber with its thin outline, which still tells it on a warm wallpaper. */
    outlined: Boolean = false,
) {
    val link = MaterialTheme.colorScheme.primary
    val colors = rememberCalendarColors()
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = container,
        border = if (outlined) BorderStroke(1.dp, colors.waitsOutline) else null,
        modifier = Modifier.fillMaxWidth().testTag(tag),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.padding(top = 1.dp).size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text(
                buildAnnotatedString {
                    when {
                        // A lead with words after it is their headline; a lead alone is the whole sentence.
                        text != null -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(lead) }
                        else -> appendEmphasized(lead, emphasized)
                    }
                    if (text != null) append(if (leadAlone) "\n$text" else " $text")
                    for ((index, action) in actions.withIndex()) {
                        append(if (index == 0) " " else " · ")
                        withLink(
                            LinkAnnotation.Clickable(
                                "action:$index",
                                TextLinkStyles(SpanStyle(color = link, fontWeight = FontWeight.SemiBold)),
                            ) { action.second() },
                        ) { append(action.first) }
                    }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** [text] with each of [words] set in bold: the names of the events an invitation overlaps, which read faster than the sentence around them. */
internal fun AnnotatedString.Builder.appendEmphasized(
    sentence: String,
    words: List<String>,
) {
    val text = unbreakableTimes(sentence)
    var at = 0
    val spans =
        words
            .filter(String::isNotEmpty)
            .mapNotNull { word -> text.indexOf(word).takeIf { it >= 0 }?.let { it until it + word.length } }
            .sortedBy { it.first }
    for (span in spans) {
        if (span.first < at) continue
        append(text.substring(at, span.first))
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(text.substring(span.first, span.last + 1)) }
        at = span.last + 1
    }
    append(text.substring(at))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Header(
    page: EventPage,
    colors: CalendarColors,
    onMenu: (EventPage.MenuEntry.Kind) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Where the event can move to another of the person's calendars, the chip that names its calendar opens that.
        val moves = page.menu.any { it.kind == EventPage.MenuEntry.Kind.MoveToCalendar && it.isEnabled }
        page.calendar?.let {
            CalendarChip(
                it,
                if (moves) ({ onMenu(EventPage.MenuEntry.Kind.MoveToCalendar) }) else null,
            )
        }
        Text(
            page.title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textDecoration = if (page.struck) TextDecoration.LineThrough else null,
            color = MaterialTheme.colorScheme.run { if (page.struck) onSurfaceVariant else onSurface },
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                unbreakableTimes(page.time),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            page.pill?.let { Pill(it, colors) }
        }
        page.otherZone?.let { SubLine(ImageVector.vectorResource(R.drawable.ic_calendar_globe), it) }
        page.repeatSentence?.let { SubLine(ImageVector.vectorResource(R.drawable.ic_calendar_repeat), it) }
    }
}

/** The event's calendar; with [onClick], a chip that opens "Move to another calendar", with the arrow that says so. */
@Composable
private fun CalendarChip(
    chip: EventPage.CalendarChip,
    onClick: (() -> Unit)?,
) {
    val color = Color(CalendarColor.argb(chip.color))
    val move = stringResource(R.string.calendar_move_to_another)
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.16f),
        modifier =
            if (onClick != null) {
                Modifier.clip(RoundedCornerShape(50)).clickable(onClickLabel = move, onClick = onClick)
            } else {
                Modifier
            }.testTag(EventPageTags.CALENDAR_CHIP),
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(color, CircleShape))
            Spacer(Modifier.width(6.dp))
            Text(chip.name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            if (chip.readOnly) {
                Spacer(Modifier.width(4.dp))
                Icon(
                    Icons.Default.Lock,
                    contentDescription = stringResource(R.string.calendar_event_read_only),
                    modifier = Modifier.size(14.dp),
                )
            }
            if (onClick != null) {
                Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun Pill(
    pill: EventPage.Pill,
    colors: CalendarColors,
) {
    val (tint, container) =
        when (pill.tone) {
            EventPage.Pill.Tone.Now -> colors.now to colors.nowContainer
            EventPage.Pill.Tone.Soon -> colors.next to colors.nextContainer
            EventPage.Pill.Tone.Plain ->
                MaterialTheme.colorScheme.onSurfaceVariant to
                    MaterialTheme.colorScheme.surfaceVariant
        }
    Surface(shape = RoundedCornerShape(50), color = container) {
        Text(
            pill.text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = tint,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun SubLine(
    icon: ImageVector,
    text: String,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActionButtons(
    actions: List<EventPage.Action>,
    joinIsProminent: Boolean,
    onAction: (EventPage.Action) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        actions.forEachIndexed { index, action ->
            val content: @Composable () -> Unit = {
                Icon(actionIcon(action), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(action.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val modifier = Modifier.testTag(EventPageTags.action(action.title))
            if (index == 0 && action is EventPage.Action.Join && joinIsProminent) {
                Button(onClick = { onAction(action) }, modifier = modifier) { content() }
            } else {
                FilledTonalButton(onClick = { onAction(action) }, modifier = modifier) { content() }
            }
        }
    }
}

@Composable
private fun actionIcon(action: EventPage.Action): ImageVector =
    when (action) {
        is EventPage.Action.Join -> ImageVector.vectorResource(R.drawable.ic_calendar_video)
        is EventPage.Action.Directions -> ImageVector.vectorResource(R.drawable.ic_calendar_directions)
        is EventPage.Action.MailGuests, is EventPage.Action.SourceMail -> Icons.Default.MailOutline
        is EventPage.Action.OpenLink -> ImageVector.vectorResource(R.drawable.ic_calendar_link)
    }

/** The place and the reminders in one card, and under it what keeps the reminders from showing. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DetailsCard(
    page: EventPage,
    colors: CalendarColors,
    callbacks: EventPageCallbacks,
) {
    val place = page.place
    val reminders = page.reminders
    if (place == null && reminders == null) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column {
                if (place != null) {
                    val copy = stringResource(R.string.calendar_event_copy_place)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            // A room alone has nowhere to route to: the row opens nothing then, and a long press still copies.
                            .combinedClickable(
                                onClick = { if (place.routes) callbacks.onOpenPlace(place) },
                                onLongClick = { callbacks.onCopyPlace(place) },
                                onLongClickLabel = copy,
                            ).padding(14.dp)
                            .testTag(EventPageTags.PLACE),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Default.Place,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(place.title, style = MaterialTheme.typography.bodyLarge)
                            place.detail?.let {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (place.routes) {
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (reminders != null) {
                    if (place != null) HorizontalDivider(Modifier.padding(start = 50.dp))
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        reminders.lines.forEachIndexed { index, line ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(24.dp)) {
                                    if (index == 0) {
                                        Icon(
                                            Icons.Default.Notifications,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Text(line, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                // One Change for the group, beside the first reminder.
                                val change = reminders.changeTitle
                                if (index == 0 && change != null) {
                                    TextButton(
                                        onClick = callbacks.onChangeReminders,
                                        modifier = Modifier.testTag(EventPageTags.CHANGE_REMINDERS),
                                    ) { Text(change) }
                                }
                            }
                        }
                        reminders.note?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 36.dp),
                            )
                        }
                    }
                }
            }
        }
        reminders?.obstacle?.let { ReminderObstacleLine(it, colors, callbacks.onTurnOnNotifications) }
    }
}

/**
 * Why a reminder will not ring on this phone, under wherever reminders are listed: amber where something is wrong,
 * grey where it was chosen; with Turn on where [onTurnOn] is given and the line has one.
 */
@Composable
fun ReminderObstacleLine(
    obstacle: EventPage.ObstacleLine,
    colors: CalendarColors,
    onTurnOn: ((EventPage.TurnOn) -> Unit)? = null,
) {
    Line(
        icon = ImageVector.vectorResource(R.drawable.ic_calendar_notifications_off),
        tint = if (obstacle.isWarning) colors.waits else MaterialTheme.colorScheme.onSurfaceVariant,
        container = if (obstacle.isWarning) colors.waitsContainer else MaterialTheme.colorScheme.surfaceVariant,
        lead = obstacle.lead,
        text = obstacle.text,
        actions =
            listOfNotNull(
                obstacle.turnOn?.takeIf { onTurnOn != null }?.let { target ->
                    stringResource(
                        if (target == EventPage.TurnOn.PushSettings) {
                            R.string.calendar_event_details
                        } else {
                            R.string.calendar_event_turn_on
                        },
                    ) to { onTurnOn?.invoke(target) ?: Unit }
                },
            ),
        tag = EventPageTags.OBSTACLE,
        outlined = obstacle.isWarning,
    )
}

/** The organizer under "Invited by" or, on the person's own meeting, "Organized by"; then the guests under their count. */
@Composable
private fun People(
    page: EventPage,
    colors: CalendarColors,
    onOpen: (EventPage.Person) -> Unit,
) {
    page.invitedBy?.let {
        PeopleSection(
            stringResource(R.string.calendar_event_invited_by),
            listOf(it),
            colors,
            onOpen,
        )
    }
    page.organizedBy?.let {
        PeopleSection(stringResource(R.string.calendar_event_organized_by), listOf(it), colors, onOpen)
    }
    if (page.guests.isNotEmpty()) PeopleSection(page.guestsLine, page.guests, colors, onOpen)
}

@Composable
private fun PeopleSection(
    title: String?,
    people: List<EventPage.Person>,
    colors: CalendarColors,
    onOpen: (EventPage.Person) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        title?.let {
            Text(
                it,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column {
                for (person in people) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) { onOpen(person) }
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag(EventPageTags.person(person.email)),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(person.email, person.avatarName, photo = null, size = 36.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                person.name,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            person.subtitle?.let {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        person.answer?.let {
                            Spacer(Modifier.width(8.dp))
                            Column(horizontalAlignment = Alignment.End) {
                                AnswerLabel(it, colors)
                                // What became of the person's own reply: the list reads as what everybody sees.
                                person.replyNote?.let { note ->
                                    Text(
                                        note,
                                        style = MaterialTheme.typography.labelMedium,
                                        color =
                                            if (person.replyNoteWarns) {
                                                colors.waits
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnswerLabel(
    answer: EventPage.Person.Answer,
    colors: CalendarColors,
) {
    val (icon, tint) =
        when (answer) {
            EventPage.Person.Answer.Accepted -> Icons.Default.Check to colors.accepted
            EventPage.Person.Answer.Tentative ->
                ImageVector.vectorResource(R.drawable.ic_calendar_tentative) to
                    colors.waits
            EventPage.Person.Answer.Declined -> Icons.Default.Close to MaterialTheme.colorScheme.error
            EventPage.Person.Answer.None -> null to MaterialTheme.colorScheme.onSurfaceVariant
        }
    Row(verticalAlignment = Alignment.CenterVertically) {
        icon?.let {
            Icon(it, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(
            answer.title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (icon != null) FontWeight.SemiBold else FontWeight.Normal,
            color = tint,
        )
    }
}

@Composable
private fun Notes(
    parts: List<EventNotes.Part>,
    onOpen: (String) -> Unit,
) {
    val link = MaterialTheme.colorScheme.primary
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(R.string.calendar_event_notes),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp),
        )
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                buildAnnotatedString {
                    parts.forEachIndexed { index, part ->
                        when (part) {
                            is EventNotes.Part.Text -> append(part.text)
                            is EventNotes.Part.Link ->
                                withLink(
                                    LinkAnnotation.Clickable("note:$index", TextLinkStyles(SpanStyle(color = link))) {
                                        onOpen(part.url)
                                    },
                                ) { append(part.text) }
                        }
                    }
                },
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(14.dp),
            )
        }
    }
}

@Composable
private fun StandIn(
    tag: String,
    title: String,
    body: String,
    button: String,
    onButton: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 32.dp).testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(64.dp))
        Icon(
            Icons.Default.Warning,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(40.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onButton, modifier = Modifier.fillMaxWidth().testTag(EventPageTags.STAND_IN_BUTTON)) {
            Text(button)
        }
    }
}
