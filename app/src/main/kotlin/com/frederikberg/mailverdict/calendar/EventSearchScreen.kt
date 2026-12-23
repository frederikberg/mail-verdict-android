package com.frederikberg.mailverdict.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.kit.calendar.CalendarColor
import com.frederikberg.mailverdict.kit.calendar.EventSearchRow
import com.frederikberg.mailverdict.kit.calendar.EventSearchSections
import com.frederikberg.mailverdict.kit.calendar.MarkedText

object EventSearchTags {
    const val SCREEN = "event-search"
    const val FIELD = "event-search-field"
    const val CLEAR = "event-search-clear"
    const val LIST = "event-search-list"
    const val NOTICE = "event-search-notice"
    const val NOTICE_ACTION = "event-search-notice-action"
    const val NONE = "event-search-none"
    const val MORE_FAILED = "event-search-more-failed"
    const val MORE_RETRY = "event-search-more-retry"

    fun row(key: String) = "event-search-row:$key"

    fun recent(query: String) = "event-search-recent:$query"
}

/** What the search screen draws at one moment. */
data class EventSearchScreenState(
    /** Fewer than two characters: the last searches show instead of hits. */
    val showsRecent: Boolean,
    val recent: List<String>,
    val sections: EventSearchSections,
    /** The sections say how many they hold only once every hit is read. */
    val complete: Boolean,
    val searching: Boolean,
    /** The query the hits belong to; null before a search ended. */
    val searchedQuery: String?,
    /** What is true of these hits that is not said by the rows: cut short, the saved months only, a failure. */
    val notice: Notice? = null,
    val loadingMore: Boolean = false,
    val moreFailure: String? = null,
    val hasMore: Boolean = false,
    /** Searched offline over the saved months: nothing there is said as such, not as a spelling problem. */
    val offline: Boolean = false,
) {
    data class Notice(
        val text: String,
        val action: String?,
    )
}

class EventSearchCallbacks(
    val onBack: () -> Unit,
    val onQuery: (String) -> Unit,
    val onSubmit: (String) -> Unit,
    val onOpen: (EventSearchRow) -> Unit,
    val onNoticeAction: () -> Unit,
    val onLoadMore: () -> Unit,
)

/**
 * Searching events: the field on top with the keyboard up, the last searches while nothing is typed, then the hits,
 * upcoming before past, each with its day, its calendar's bar, the title with the searched words marked and where it
 * matched. A new search is a new list, which starts at the top.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventSearchScreen(
    state: EventSearchScreenState,
    callbacks: EventSearchCallbacks,
    initialQuery: String,
    listState: LazyListState = rememberLazyListState(),
    focusOnOpen: Boolean = true,
) {
    // The field is the one place the text lives while it is typed; the store is told every change.
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initialQuery, TextRange(initialQuery.length)))
    }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var focused by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (focusOnOpen && !focused) {
            focus.requestFocus()
            focused = true
        }
    }
    // Scrolling the hits puts the keyboard away.
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { if (it) focusManager.clearFocus() }
    }

    fun set(text: String) {
        field = TextFieldValue(text, TextRange(text.length))
        callbacks.onSubmit(text)
    }
    Scaffold(
        modifier = Modifier.testTag(EventSearchTags.SCREEN),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = callbacks.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                title = {
                    TextField(
                        value = field,
                        onValueChange = {
                            field = it
                            callbacks.onQuery(it.text)
                        },
                        placeholder = { Text(stringResource(R.string.event_search_placeholder), maxLines = 1) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { callbacks.onSubmit(field.text) }),
                        trailingIcon = {
                            if (field.text.isNotEmpty()) {
                                IconButton(onClick = { set("") }, modifier = Modifier.testTag(EventSearchTags.CLEAR)) {
                                    Icon(
                                        Icons.Default.Clear,
                                        contentDescription = stringResource(R.string.event_search_clear),
                                    )
                                }
                            }
                        },
                        colors =
                            TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag(EventSearchTags.FIELD),
                    )
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding()) {
            if (state.showsRecent) {
                Recent(state.recent, ::set)
            } else {
                Results(state, callbacks, listState)
            }
            if (state.searching && state.sections.upcoming.isEmpty() && state.sections.past.isEmpty()) {
                CircularProgressIndicator(Modifier.align(Alignment.TopCenter).padding(32.dp))
            }
        }
    }
}

@Composable
private fun Recent(
    recent: List<String>,
    onPick: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        if (recent.isEmpty()) {
            Text(
                stringResource(R.string.event_search_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
            return
        }
        Text(
            stringResource(R.string.event_search_recent),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        for (query in recent) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { onPick(query) }
                    .padding(horizontal = 16.dp)
                    .testTag(EventSearchTags.recent(query)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    ImageVector.vectorResource(R.drawable.ic_calendar_time),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(16.dp))
                Text(query, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun Results(
    state: EventSearchScreenState,
    callbacks: EventSearchCallbacks,
    listState: LazyListState,
) {
    val sections = state.sections
    val colors = rememberCalendarColors()
    val column = rememberDateColumnWidth(sections)
    // A further page is asked for as the end of the list comes into view.
    val nearEnd by remember(listState) {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            last >= info.totalItemsCount - 3
        }
    }
    LaunchedEffect(nearEnd, state.hasMore, state.moreFailure) {
        if (nearEnd && state.hasMore && state.moreFailure == null) callbacks.onLoadMore()
    }
    val upcoming = stringResource(R.string.event_search_upcoming)
    val past = stringResource(R.string.event_search_past)
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(bottom = 24.dp),
        modifier = Modifier.fillMaxSize().navigationBarsPadding().testTag(EventSearchTags.LIST),
    ) {
        state.notice?.let { notice ->
            item(key = "notice") { Notice(notice, callbacks.onNoticeAction) }
        }
        val searched = state.searchedQuery
        if (sections.upcoming.isEmpty() && sections.past.isEmpty() && searched != null && !state.searching) {
            item(key = "none") {
                Text(
                    if (state.offline) {
                        stringResource(R.string.event_search_none_saved, searched)
                    } else {
                        stringResource(R.string.event_search_none, searched)
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp).testTag(EventSearchTags.NONE),
                )
            }
        }
        for ((title, rows) in listOf(upcoming to sections.upcoming, past to sections.past)) {
            if (rows.isEmpty()) continue
            item(key = "header:$title") {
                Text(
                    if (state.complete) "$title · ${rows.size}" else title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
                )
            }
            items(rows.size, key = { "row:${rows[it].key.objectId}" }) { index ->
                SearchRow(rows[index], column, colors) { callbacks.onOpen(rows[index]) }
            }
        }
        if (state.loadingMore) {
            item(key = "more") {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            }
        }
        state.moreFailure?.let { failure ->
            item(key = "more-failed") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = 16.dp,
                            vertical = 8.dp,
                        ).testTag(EventSearchTags.MORE_FAILED),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.event_search_more_failed, failure),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = callbacks.onLoadMore,
                        modifier = Modifier.testTag(EventSearchTags.MORE_RETRY),
                    ) {
                        Text(stringResource(R.string.invitations_try_again))
                    }
                }
            }
        }
    }
}

/** One width for the date column of every row, from the widest text it shows at the text size in use: the bars line up. */
@Composable
private fun rememberDateColumnWidth(sections: EventSearchSections): androidx.compose.ui.unit.Dp {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodyMedium
    val density = LocalDensity.current
    return remember(sections, style, density) {
        val widest =
            sections.columnTexts.maxOfOrNull {
                measurer.measure(it, style, maxLines = 1, softWrap = false).size.width
            } ?: 0
        with(density) { widest.toDp() }
    }
}

@Composable
private fun Notice(
    notice: EventSearchScreenState.Notice,
    onAction: () -> Unit,
) {
    val colors = rememberCalendarColors()
    Surface(
        color = colors.waitsContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag(EventSearchTags.NOTICE),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Warning, contentDescription = null, tint = colors.waits, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(notice.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            notice.action?.let { action ->
                TextButton(onClick = onAction, modifier = Modifier.testTag(EventSearchTags.NOTICE_ACTION)) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(action)
                }
            }
        }
    }
}

@Composable
private fun SearchRow(
    row: EventSearchRow,
    column: androidx.compose.ui.unit.Dp,
    colors: CalendarColors,
    onOpen: () -> Unit,
) {
    val dim = if (row.isPast) 0.6f else 1f
    val onSurface = MaterialTheme.colorScheme.onSurface.copy(alpha = dim)
    val variant = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = dim)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag(EventSearchTags.row(row.key.objectId)),
    ) {
        Column(Modifier.width(column)) {
            Text(
                row.dayText,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = onSurface,
            )
            Text(row.secondText, style = MaterialTheme.typography.bodyMedium, color = variant)
        }
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier
                .width(4.dp)
                .height(40.dp)
                .background(Color(CalendarColor.argb(row.color)).copy(alpha = dim), RoundedCornerShape(2.dp)),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                marked(row.title, MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = onSurface,
                textDecoration = if (row.isStruck) TextDecoration.LineThrough else null,
            )
            row.pill?.let { RowPill(it, colors) }
            for (detail in row.details) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        detail.symbol.icon(),
                        contentDescription = null,
                        tint = variant,
                        modifier = Modifier.padding(top = 2.dp).size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        marked(detail.text, MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = variant,
                    )
                }
            }
            if (row.inHiddenCalendar) {
                Text(
                    stringResource(R.string.event_search_hidden_calendar),
                    style = MaterialTheme.typography.bodyMedium,
                    color = variant,
                )
            }
        }
    }
}

private fun marked(
    text: MarkedText,
    background: Color,
) = buildAnnotatedString {
    for (piece in text.pieces) {
        if (piece.marked) {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, background = background)) { append(piece.text) }
        } else {
            append(piece.text)
        }
    }
}

@Composable
private fun EventSearchRow.Symbol.icon(): ImageVector =
    when (this) {
        EventSearchRow.Symbol.Repeat -> ImageVector.vectorResource(R.drawable.ic_calendar_repeat)
        EventSearchRow.Symbol.Notes -> ImageVector.vectorResource(R.drawable.ic_calendar_notes)
        EventSearchRow.Symbol.Person -> Icons.Default.Person
        EventSearchRow.Symbol.Place -> Icons.Default.Place
        EventSearchRow.Symbol.Calendar -> Icons.Default.DateRange
    }
