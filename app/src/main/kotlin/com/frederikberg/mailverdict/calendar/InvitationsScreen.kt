package com.frederikberg.mailverdict.calendar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MailOutline
import androidx.compose.material.icons.filled.MoreVert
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
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.CalendarResponse
import com.frederikberg.mailverdict.kit.calendar.CalendarColor
import com.frederikberg.mailverdict.kit.calendar.EventPage
import com.frederikberg.mailverdict.kit.calendar.InvitationLine
import com.frederikberg.mailverdict.kit.calendar.InvitationRow
import com.frederikberg.mailverdict.kit.calendar.InvitationSections
import com.frederikberg.mailverdict.kit.calendar.InvitationsList
import kotlinx.coroutines.delay

object InvitationsTags {
    const val SCREEN = "invitations-screen"
    const val LIST = "invitations-list"
    const val MORE = "invitations-more"
    const val SET_ALL_ASIDE = "invitations-set-all-aside"
    const val BRING_ALL_BACK = "invitations-bring-all-back"
    const val STATE_LINE = "invitations-state-line"
    const val RETRY = "invitations-retry"
    const val EMPTY = "invitations-empty"
    const val SET_ASIDE_FOLD = "invitations-fold-set-aside"
    const val SPAM_FOLD = "invitations-fold-spam"
    const val READING = "invitations-reading"
    const val PREPARING = "invitations-preparing"

    fun row(key: String) = "invitations-row:$key"

    fun title(key: String) = "invitations-title:$key"

    fun aside(key: String) = "invitations-aside:$key"

    fun button(
        key: String,
        title: String,
    ) = "invitations-button:$key:$title"
}

/** What the list draws at one moment. */
data class InvitationsScreenState(
    val phase: Phase,
    val sections: InvitationSections = InvitationSections(),
    /** "Offline · list from 13:48. Answering and Not now need a connection." */
    val offlineLine: String? = null,
    /** "Could not refresh · copy from 13:48", with Retry. */
    val failedLine: String? = null,
    val unsupported: Boolean = false,
    val offline: Boolean = false,
    /** Rows with a write or an answer under way. */
    val busy: Set<String> = emptySet(),
    /**
     * The answer button pressed (row key and its words) while its event is read and its confirmation prepared: it
     * shows progress, and no other row's answer can start meanwhile.
     */
    val pressed: Pair<String, String>? = null,
    /** The row the list was opened for, to bring into view once it is listed. */
    val target: String? = null,
    val calendars: List<CalendarResponse> = emptyList(),
) {
    sealed interface Phase {
        data object Loading : Phase

        data object Shown : Phase

        /** Nothing on the phone and the server could not answer. */
        data class Unavailable(
            val unreachable: Boolean,
            val message: String?,
        ) : Phase
    }
}

/** What the list asks for; the route wires each to the store, the answering and the navigation. */
class InvitationsCallbacks(
    val onBack: () -> Unit,
    val onButton: (InvitationRow, InvitationRow.Button) -> Unit,
    val onOpen: (InvitationRow) -> Unit,
    val onSetAllAside: () -> Unit,
    val onBringAllBack: () -> Unit,
    val onRetry: () -> Unit,
    /** The calendar "Add to calendar…" files the row in. */
    val onAddTo: (InvitationRow, CalendarResponse) -> Unit,
    val onTargetShown: () -> Unit = {},
)

/**
 * Everything that waits for the person's answer, in one list worked through in place: answers owed, changes the
 * organizer mailed, invitations in no calendar; "Not now" on each, with Undo; what is set aside and what came from
 * mail marked as spam folded at the end. Its count is the line's and the tab's. A short list of cards, read whole.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InvitationsScreen(
    state: InvitationsScreenState,
    callbacks: InvitationsCallbacks,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    listState: LazyListState = rememberLazyListState(),
) {
    var showsSetAside by rememberSaveable { mutableStateOf(false) }
    var showsSpam by rememberSaveable { mutableStateOf(false) }
    // The row "Add to calendar…" asks about, by key, so the question outlives a rotation.
    var filingKey by rememberSaveable { mutableStateOf<String?>(null) }
    val sections = state.sections
    Scaffold(
        modifier = Modifier.testTag(InvitationsTags.SCREEN),
        snackbarHost = { SnackbarHost(snackbar, Modifier.navigationBarsPadding()) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.invitations_title)) },
                navigationIcon = {
                    IconButton(onClick = callbacks.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = { ListMenu(sections, state.offline, callbacks) },
            )
        },
    ) { padding ->
        when (val phase = state.phase) {
            InvitationsScreenState.Phase.Loading -> Reading(Modifier.padding(padding))
            is InvitationsScreenState.Phase.Unavailable ->
                Unavailable(phase, callbacks.onRetry, Modifier.padding(padding))
            InvitationsScreenState.Phase.Shown -> {
                // A row opened from outside comes into view once it is listed, its fold opened first.
                LaunchedEffect(state.target, sections) {
                    val target = state.target ?: return@LaunchedEffect
                    if (sections.setAside.any { it.key == target }) showsSetAside = true
                    if (sections.spam.any { it.key == target }) showsSpam = true
                }
                val rows = listItems(state, showsSetAside, showsSpam)
                LaunchedEffect(state.target, rows) {
                    val target = state.target ?: return@LaunchedEffect
                    val index = rows.indexOfFirst { it is ListItem.Card && it.row.key == target }
                    if (index < 0) return@LaunchedEffect
                    listState.scrollToItem(index)
                    callbacks.onTargetShown()
                }
                // While a message shows, the last card's buttons scroll clear of it.
                val bottom = if (snackbar.currentSnackbarData != null) 96.dp else 16.dp
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottom),
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .padding(
                                padding,
                            ).navigationBarsPadding()
                            .testTag(InvitationsTags.LIST),
                ) {
                    items(rows.size, key = { rows[it].key }) { index ->
                        when (val item = rows[index]) {
                            is ListItem.StateLine -> StateLine(item, callbacks.onRetry)
                            ListItem.Unsupported ->
                                Text(
                                    stringResource(R.string.invitations_unsupported),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 16.dp),
                                )
                            is ListItem.Empty -> Empty(item.setAside)
                            is ListItem.Header -> Header(item.text)
                            is ListItem.Fold ->
                                Fold(item) {
                                    if (item.spam) showsSpam = !showsSpam else showsSetAside = !showsSetAside
                                }
                            is ListItem.Card ->
                                InvitationCard(
                                    item,
                                    offline = state.offline,
                                    busy = item.row.key in state.busy,
                                    pressed = state.pressed,
                                    onButton = { button ->
                                        if (button == InvitationRow.Button.AddToCalendar) {
                                            filingKey = item.row.key
                                        } else {
                                            callbacks.onButton(item.row, button)
                                        }
                                    },
                                    onOpen = { callbacks.onOpen(item.row) },
                                )
                        }
                    }
                }
            }
        }
    }
    filingKey?.let { key -> sections.all.firstOrNull { it.key == key } }?.let { row ->
        CalendarPickerDialog(
            title = stringResource(R.string.invitations_add_to_which),
            calendars = state.calendars.filter { !it.readOnly && it.isEnabled && it.holdsEvents },
            onPick = {
                filingKey = null
                callbacks.onAddTo(row, it)
            },
            onDismiss = { filingKey = null },
        )
    }
}

/** One entry of the list as drawn: a line, a header, a card (with where it sits in its group of cards), a fold. */
private sealed interface ListItem {
    val key: String

    data class StateLine(
        val text: String,
        val retry: Boolean,
    ) : ListItem {
        override val key = "state"
    }

    data object Unsupported : ListItem {
        override val key = "unsupported"
    }

    data class Empty(
        val setAside: Int,
    ) : ListItem {
        override val key = "empty"
    }

    data class Header(
        val text: String,
    ) : ListItem {
        override val key = "header:$text"
    }

    data class Fold(
        val text: String,
        val open: Boolean,
        val spam: Boolean,
    ) : ListItem {
        override val key = "fold:$spam"
    }

    data class Card(
        val row: InvitationRow,
        val first: Boolean,
        val last: Boolean,
        /** Under a fold: the card's top corners meet the fold's row. */
        val underFold: Boolean = false,
    ) : ListItem {
        override val key = "card:${row.key}"
    }
}

@Composable
private fun listItems(
    state: InvitationsScreenState,
    showsSetAside: Boolean,
    showsSpam: Boolean,
): List<ListItem> {
    val sections = state.sections
    val waiting = stringResource(R.string.invitations_waiting)
    val changed = stringResource(R.string.invitations_changed)
    val unfiled = stringResource(R.string.invitations_unfiled)
    val setAside = stringResource(R.string.invitations_set_aside)
    val spam = stringResource(R.string.invitations_spam)
    return remember(state, showsSetAside, showsSpam) {
        buildList {
            state.failedLine?.let { add(ListItem.StateLine(it, retry = true)) }
                ?: state.offlineLine?.let { add(ListItem.StateLine(it, retry = false)) }
            if (state.unsupported) {
                add(ListItem.Unsupported)
            } else if (sections.count == 0) {
                add(ListItem.Empty(sections.setAside.size))
            }

            fun group(
                title: String,
                rows: List<InvitationRow>,
            ) {
                if (rows.isEmpty()) return
                add(ListItem.Header(InvitationsList.header(title, rows.size)))
                rows.forEachIndexed { index, row -> add(ListItem.Card(row, index == 0, index == rows.lastIndex)) }
            }
            group(waiting, sections.waiting)
            group(changed, sections.changed)
            group(unfiled, sections.unfiled)
            for ((title, rows, isSpam) in listOf(
                Triple(setAside, sections.setAside, false),
                Triple(spam, sections.spam, true),
            )) {
                if (rows.isEmpty()) continue
                val open = if (isSpam) showsSpam else showsSetAside
                add(ListItem.Fold(InvitationsList.header(title, rows.size), open, isSpam))
                if (open) {
                    rows.forEachIndexed { index, row ->
                        add(ListItem.Card(row, first = false, last = index == rows.lastIndex, underFold = true))
                    }
                }
            }
        }
    }
}

@Composable
private fun ListMenu(
    sections: InvitationSections,
    offline: Boolean,
    callbacks: InvitationsCallbacks,
) {
    // Only while it holds something to do.
    if (sections.count == 0 && sections.setAside.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag(InvitationsTags.MORE)) {
            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.calendar_more))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (sections.count > 0) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.invitations_set_all_aside)) },
                    enabled = !offline,
                    onClick = {
                        open = false
                        callbacks.onSetAllAside()
                    },
                    modifier = Modifier.testTag(InvitationsTags.SET_ALL_ASIDE),
                )
            }
            if (sections.setAside.isNotEmpty()) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.invitations_bring_all_back)) },
                    enabled = !offline,
                    onClick = {
                        open = false
                        callbacks.onBringAllBack()
                    },
                    modifier = Modifier.testTag(InvitationsTags.BRING_ALL_BACK),
                )
            }
        }
    }
}

@Composable
private fun StateLine(
    line: ListItem.StateLine,
    onRetry: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag(InvitationsTags.STATE_LINE),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (line.retry) Icons.Default.Warning else ImageVector.vectorResource(R.drawable.ic_calendar_offline),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                line.text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (line.retry) {
                TextButton(onClick = onRetry, modifier = Modifier.testTag(InvitationsTags.RETRY)) {
                    Text(stringResource(R.string.invitations_retry))
                }
            }
        }
    }
}

@Composable
private fun Empty(setAside: Int) {
    val (title, detail) = InvitationsList.emptyText(setAside)
    Column(
        Modifier.fillMaxWidth().padding(vertical = 32.dp).testTag(InvitationsTags.EMPTY),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            Icons.Default.MailOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(40.dp),
        )
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(
            detail,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Header(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 8.dp, top = 20.dp, bottom = 8.dp),
    )
}

@Composable
private fun Fold(
    fold: ListItem.Fold,
    onToggle: () -> Unit,
) {
    val shape =
        if (fold.open) RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp) else RoundedCornerShape(16.dp)
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = shape,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .clickable(onClick = onToggle)
                .testTag(if (fold.spam) InvitationsTags.SPAM_FOLD else InvitationsTags.SET_ASIDE_FOLD),
    ) {
        Row(
            Modifier.heightIn(min = 52.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(fold.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Icon(
                if (fold.open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription =
                    stringResource(
                        if (fold.open) R.string.invitations_fold_close else R.string.invitations_fold_open,
                    ),
            )
        }
    }
}

/**
 * One invitation: the calendar's dot and the title (a tap opens the event or the mail) with "Not now" beside the
 * title alone; under it, across the card's whole width, when, how soon, how it repeats, where and from whom, the
 * overlap in amber, and the buttons that decide it. Every line wraps instead of being cut.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InvitationCard(
    item: ListItem.Card,
    offline: Boolean,
    busy: Boolean,
    pressed: Pair<String, String>?,
    onButton: (InvitationRow.Button) -> Unit,
    onOpen: () -> Unit,
) {
    val row = item.row
    val colors = rememberCalendarColors()
    val corner = 16.dp
    val shape =
        RoundedCornerShape(
            topStart = if (item.first) corner else 0.dp,
            topEnd = if (item.first) corner else 0.dp,
            bottomStart = if (item.last) corner else 0.dp,
            bottomEnd = if (item.last) corner else 0.dp,
        )
    val opens = row.opens != InvitationRow.Opens.Nothing
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = shape,
        modifier = Modifier.fillMaxWidth().testTag(InvitationsTags.row(row.key)),
    ) {
        Column {
            // Between two cards of a group a light rule inset from the card's edges, as the cards' content is.
            if (!item.first || item.underFold) {
                HorizontalDivider(
                    Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                )
            }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                // The title's first line and Not now share a baseline, the dot sitting on it, however the title wraps.
                Row {
                    Row(
                        Modifier
                            .weight(1f)
                            .alignByBaseline()
                            .then(if (opens) Modifier.clickable(onClick = onOpen) else Modifier)
                            .testTag(InvitationsTags.title(row.key)),
                    ) {
                        row.color?.let { color ->
                            Box(
                                Modifier
                                    .alignBy { it.measuredHeight }
                                    .padding(bottom = 3.dp)
                                    .size(10.dp)
                                    .background(Color(CalendarColor.argb(color)), CircleShape),
                            )
                            Spacer(Modifier.width(10.dp))
                        }
                        Text(
                            row.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.alignByBaseline(),
                        )
                    }
                    row.aside?.let { aside ->
                        TextButton(
                            onClick = { onButton(aside) },
                            enabled = !offline && !busy,
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.alignByBaseline().testTag(InvitationsTags.aside(row.key)),
                        ) { Text(aside.title) }
                    }
                }
                Column(
                    Modifier.fillMaxWidth().then(if (opens) Modifier.clickable(onClick = onOpen) else Modifier),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    row.lines.forEachIndexed { index, line ->
                        val pill = row.pill
                        if (index == 0 && pill != null) {
                            // Today's pill beside the time where it fits, under it where it does not.
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                LineText(line, MaterialTheme.colorScheme.onSurfaceVariant)
                                Box(Modifier.align(Alignment.CenterVertically)) { RowPill(pill, colors) }
                            }
                        } else {
                            LineText(line, MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                row.overlap?.let { overlap ->
                    Row(Modifier.padding(top = 2.dp)) {
                        Icon(
                            Icons.Default.Warning,
                            contentDescription = null,
                            tint = colors.waits,
                            modifier = Modifier.padding(top = 2.dp).size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        LineText(overlap, colors.waits)
                    }
                }
                row.failure?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.size(6.dp))
                CardButtons(row, offline, busy, pressed, colors, onButton)
            }
        }
    }
}

@Composable
private fun LineText(
    line: InvitationLine,
    color: Color,
) {
    Text(
        buildAnnotatedString {
            var rest = line.text
            for (word in line.bold) {
                val at = rest.indexOf(word)
                if (at < 0) continue
                append(rest.substring(0, at))
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(word) }
                rest = rest.substring(at + word.length)
            }
            append(rest)
        },
        style = MaterialTheme.typography.bodyMedium,
        color = color,
    )
}

/** "in 1 h 28 min" in blue, "Now · 28 min left" in red: the event page's and search's pill. */
@Composable
internal fun RowPill(
    pill: EventPage.Pill,
    colors: CalendarColors,
) {
    val (ink, container) =
        if (pill.tone ==
            EventPage.Pill.Tone.Now
        ) {
            colors.now to colors.nowContainer
        } else {
            colors.next to colors.nextContainer
        }
    Text(
        pill.text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = ink,
        modifier =
            Modifier
                .padding(
                    top = 2.dp,
                ).background(container, RoundedCornerShape(50))
                .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/**
 * The deciding buttons: side by side where each one's words fit its share of the card at the width and text size in
 * use, else one under the other. The answers are outlined in their colours; anything else has its first button
 * filled.
 */
@Composable
private fun CardButtons(
    row: InvitationRow,
    offline: Boolean,
    busy: Boolean,
    pressed: Pair<String, String>?,
    colors: CalendarColors,
    onButton: (InvitationRow.Button) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val labels = row.buttons.map { it.title }
        val sideBySide = labels.isNotEmpty() && fitsSideBySide(labels, labels.size, maxWidth, BUTTON_CHROME, BUTTON_GAP)
        val content: @Composable (Modifier) -> Unit = { modifier ->
            row.buttons.forEachIndexed { index, button ->
                // The pressed answer keeps its colour beside its progress; every other answer waits for it.
                val working = pressed == (row.key to button.title)
                val answering = pressed != null && button is InvitationRow.Button.Answer
                CardButton(
                    row.key,
                    button,
                    index == 0,
                    offline,
                    !working && (busy || answering),
                    working,
                    colors,
                    modifier,
                ) { onButton(button) }
            }
        }
        if (sideBySide) {
            Row(horizontalArrangement = Arrangement.spacedBy(BUTTON_GAP)) { content(Modifier.weight(1f)) }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { content(Modifier.fillMaxWidth()) }
        }
    }
}

@Composable
private fun CardButton(
    key: String,
    button: InvitationRow.Button,
    first: Boolean,
    offline: Boolean,
    busy: Boolean,
    /** This button was pressed and its answer is being prepared. */
    working: Boolean,
    colors: CalendarColors,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val enabled = !busy && !(offline && button.needsConnection)
    val tagged = modifier.testTag(InvitationsTags.button(key, button.title))
    val label: @Composable () -> Unit = {
        if (working) {
            CircularProgressIndicator(
                Modifier.size(14.dp).testTag(InvitationsTags.PREPARING),
                strokeWidth = 2.dp,
                color = LocalContentColor.current,
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(button.title, maxLines = 1, softWrap = false)
    }
    val padding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
    when {
        button is InvitationRow.Button.Answer -> {
            val color = button.reply.color(colors, MaterialTheme.colorScheme.error)
            OutlinedButton(
                onClick = onClick,
                enabled = enabled,
                contentPadding = padding,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = color),
                border = BorderStroke(1.dp, color.copy(alpha = if (enabled) 0.6f else 0.3f)),
                modifier = tagged,
            ) { label() }
        }
        first -> Button(onClick = onClick, enabled = enabled, contentPadding = padding, modifier = tagged) { label() }
        // A second choice is outlined: a grey fill reads as a button that does not act.
        else ->
            OutlinedButton(onClick = onClick, enabled = enabled, contentPadding = padding, modifier = tagged) {
                label()
            }
    }
}

/** The list's first read with nothing on the phone: a sign it is under way, once it takes longer than a glance. */
@Composable
private fun Reading(modifier: Modifier) {
    var shows by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(READING_SIGN_DELAY_MS)
        shows = true
    }
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        if (shows) CircularProgressIndicator(Modifier.padding(top = 48.dp).testTag(InvitationsTags.READING))
    }
}

@Composable
private fun Unavailable(
    phase: InvitationsScreenState.Phase.Unavailable,
    onRetry: () -> Unit,
    modifier: Modifier,
) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Default.Warning, contentDescription = null, modifier = Modifier.size(40.dp))
        Spacer(Modifier.size(12.dp))
        Text(stringResource(R.string.invitations_unavailable), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.size(6.dp))
        Text(
            if (phase.unreachable) {
                stringResource(
                    R.string.invitations_unavailable_offline,
                )
            } else {
                phase.message.orEmpty()
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.size(16.dp))
        Button(onClick = onRetry, modifier = Modifier.testTag(InvitationsTags.RETRY)) {
            Text(stringResource(R.string.invitations_try_again))
        }
    }
}

/** A choice of one calendar: its dot and name, the current one marked; nothing changes until one is tapped. */
@Composable
fun CalendarPickerDialog(
    title: String,
    calendars: List<CalendarResponse>,
    onPick: (CalendarResponse) -> Unit,
    onDismiss: () -> Unit,
    current: String? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                for (calendar in calendars) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { onPick(calendar) }
                            .testTag("calendar-pick:${calendar.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = calendar.id == current, onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Box(
                            Modifier
                                .size(12.dp)
                                .background(Color(CalendarColor.argb(CalendarColor.resolve(calendar))), CircleShape),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(calendar.displayName, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.calendar_reply_cancel)) } },
    )
}

/** A button's room beside its words: its padding at both ends and its outline. */
private val BUTTON_CHROME = 8.dp * 2 + 2.dp
private val BUTTON_GAP = 8.dp

/** A read answered sooner shows no sign at all, so a fast server does not flash one. */
private const val READING_SIGN_DELAY_MS = 300L
