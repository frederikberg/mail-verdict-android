package com.frederikberg.mailverdict.calendar

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MailOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.kit.calendar.CalendarListModel
import com.frederikberg.mailverdict.kit.calendar.CalendarRow
import com.frederikberg.mailverdict.kit.calendar.CalendarViewport
import com.frederikberg.mailverdict.kit.calendar.CalendarWindow
import com.frederikberg.mailverdict.kit.live.Reachability
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

object CalendarTags {
    const val SCREEN = "calendar-screen"
    const val LIST = "calendar-list"
    const val WEEK_STRIP = "calendar-week-strip"
    const val MONTH_STRIP = "calendar-month-strip"
    const val TITLE = "calendar-title"
    const val INVITATIONS = "calendar-invitations"
    const val FIRST_SYNC = "calendar-first-sync"
    const val TRUNCATED = "calendar-truncated"
    const val LOAD_AGAIN = "calendar-load-again"
    const val TODAY = "calendar-today"
    const val CAPSULE = "calendar-capsule"
    const val ERROR = "calendar-error"
    const val ERROR_RETRY = "calendar-error-retry"
    const val MORE = "calendar-more"
    const val REFRESH = "calendar-refresh"
    const val NOT_REFRESHED = "calendar-not-refreshed"
    const val RETRY_REFRESH = "calendar-retry-refresh"

    fun row(key: String) = "calendar-row:$key"

    fun day(day: LocalDate) = "calendar-day:$day"

    fun retry(month: YearMonth) = "calendar-retry:$month"
}

/** What the calendar screen draws, at one moment. */
data class CalendarScreenState(
    val model: CalendarListModel,
    val window: CalendarWindow,
    val today: LocalDate,
    val selectedDay: LocalDate,
    val now: Instant,
    val zone: ZoneId,
    val reachability: Reachability,
    /** When the selected day's month was read, if what shows is the phone's copy while the server is out of reach. */
    val savedAtMs: Long?,
    /** When the selected day's month was last read, if the server is reachable and the last read of it failed. */
    val notRefreshedSince: Long? = null,
    /** Nothing is known and the first read failed: the whole List is this message. */
    val error: CalendarError?,
    val viewport: CalendarViewport?,
    /** How many things wait for the person, as the server counts them; null while that is not known. */
    val invitations: Int? = null,
)

sealed interface CalendarError {
    data object Offline : CalendarError

    data class Server(
        val message: String,
    ) : CalendarError
}

/** What the screen asks for. A null action is not built yet, and its control is left out. */
class CalendarCallbacks(
    /** A day chosen in a strip or by Today: a jump. */
    val onSelectDay: (LocalDate) -> Unit,
    /** The reader's own scrolling reached [LocalDate]. */
    val onScrolledToDay: (LocalDate) -> Unit,
    val onNeedMonth: (YearMonth) -> Unit,
    val onRetryMonth: (YearMonth) -> Unit,
    val onReloadMonth: (YearMonth) -> Unit,
    val onRetry: () -> Unit,
    val onRefresh: () -> Unit,
    val onViewport: (CalendarViewport?) -> Unit,
    val onBack: (() -> Unit)? = null,
    val onOpenEvent: ((CalendarRow.Event) -> Unit)? = null,
    val onOpenInvitations: (() -> Unit)? = null,
)

/**
 * The calendar's List view: the month in the top bar, the week strip (or the month strip) holding the
 * selected day, the lines about what waits or what is missing, and the List of days, which holds its
 * place by row identity whatever arrives around the reader.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarScreen(
    state: CalendarScreenState,
    callbacks: CalendarCallbacks,
    listState: LazyListState =
        rememberCalendarListState(state.window, state.model.rows, state.viewport, state.selectedDay),
) {
    val format = rememberCalendarFormat(state.zone, state.today)
    val colors = rememberCalendarColors()
    val metrics = rememberCalendarRowMetrics(format)
    val density = LocalDensity.current
    var monthStripOpen by rememberSaveable { mutableStateOf(false) }
    var jumpTo by remember(state.window) {
        mutableStateOf<LocalDate?>(
            if (state.viewport ==
                null
            ) {
                state.selectedDay
            } else {
                null
            },
        )
    }
    val jump = { day: LocalDate ->
        jumpTo = day
        callbacks.onSelectDay(day)
    }
    val month = YearMonth.from(state.selectedDay)
    val stripToggle =
        stringResource(if (monthStripOpen) R.string.calendar_month_strip_close else R.string.calendar_month_strip_open)

    Scaffold(
        modifier = Modifier.testTag(CalendarTags.SCREEN),
        // The List runs to the bottom edge, under the navigation bar; its own inset keeps the last row clear.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            CappedFontScale {
                TopAppBar(
                    navigationIcon = {
                        callbacks.onBack?.let {
                            IconButton(
                                onClick = it,
                            ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null) }
                        }
                    },
                    title = {
                        Row(
                            Modifier
                                .minimumInteractiveComponentSize()
                                .clickable { monthStripOpen = !monthStripOpen }
                                .testTag(CalendarTags.TITLE),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(format.monthName(month), style = MaterialTheme.typography.headlineSmall)
                            if (month.year != state.today.year) {
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "${month.year}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                if (monthStripOpen) Icons.Default.KeyboardArrowUp else Icons.Default.ArrowDropDown,
                                contentDescription = stripToggle,
                            )
                        }
                    },
                    actions = { MoreMenu(callbacks.onRefresh) },
                )
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            val days = StripDays(state.today, state.selectedDay, state.model, format, colors, jump)
            CappedFontScale { if (monthStripOpen) MonthStrip(days) else WeekStrip(days) }
            Banners(state, colors, format, callbacks)
            HorizontalDivider(Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Box(Modifier.weight(1f)) {
                val error = state.error
                if (error != null) {
                    ErrorPage(error, callbacks.onRetry)
                } else {
                    val rows = state.model.rows
                    val heightPx = { row: CalendarRow -> with(density) { metrics.heightOf(row).roundToPx() } }
                    HoldPlace(listState, rows, heightPx, jumpTo) { jumpTo = null }
                    FollowFinger(listState, rows, state.today, callbacks.onScrolledToDay)
                    ReadAhead(listState, rows, callbacks.onNeedMonth)
                    ReportPlace(listState, callbacks.onViewport)
                    val context =
                        CalendarRowContext(
                            state.today,
                            state.window.center,
                            format,
                            colors,
                            metrics,
                            callbacks.onOpenEvent,
                            callbacks.onRetryMonth,
                        )
                    val navigationBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(bottom = 88.dp + navigationBar),
                        modifier = Modifier.fillMaxSize().testTag(CalendarTags.LIST),
                    ) {
                        items(rows, key = { it.key }, contentType = { it::class }) { row ->
                            CalendarListRow(row, context)
                        }
                    }
                    val shownRows by rememberUpdatedState(rows)
                    // Today is in view when a row of its own is, or the row standing for its month while it loads.
                    val todayShown by remember(listState, state.today) {
                        derivedStateOf {
                            listState.layoutInfo.visibleItemsInfo.any { info ->
                                when (val row = shownRows.getOrNull(info.index)) {
                                    is CalendarRow.MonthUnknown -> state.today in row
                                    else -> row?.day(state.today) == state.today
                                }
                            }
                        }
                    }
                    // The slot is as high as the List's bottom inset holds, whatever the text size.
                    CappedFontScale {
                        BottomSlot(
                            showToday = !todayShown,
                            state = state,
                            format = format,
                            onToday = { jump(state.today) },
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MoreMenu(onRefresh: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag(CalendarTags.MORE)) {
            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.calendar_more))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.calendar_refresh)) },
                leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null) },
                onClick = {
                    open = false
                    onRefresh()
                },
                modifier = Modifier.testTag(CalendarTags.REFRESH),
            )
        }
    }
}

/** The lines fixed under the strip: what waits for the person, the first sync, a month the server could not finish. */
@Composable
private fun Banners(
    state: CalendarScreenState,
    colors: CalendarColors,
    format: CalendarFormat,
    callbacks: CalendarCallbacks,
) {
    val model = state.model
    val month = YearMonth.from(state.selectedDay)
    val invitations = state.invitations ?: 0
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        if (invitations > 0) {
            val open = callbacks.onOpenInvitations
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.waitsContainer,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .then(if (open != null) Modifier.clickable(onClick = open) else Modifier)
                        .testTag(CalendarTags.INVITATIONS),
            ) {
                Row(
                    Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Default.MailOutline,
                        contentDescription = null,
                        tint = colors.waits,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        pluralStringResource(
                            R.plurals.calendar_invitations_wait,
                            invitations,
                            invitations,
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.waits,
                        modifier = Modifier.weight(1f),
                    )
                    if (open !=
                        null
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = colors.waits,
                        )
                    }
                }
            }
        }
        val notRefreshed = state.notRefreshedSince
        if (notRefreshed != null) {
            Row(
                Modifier.fillMaxWidth().padding(start = 14.dp, top = 2.dp).testTag(CalendarTags.NOT_REFRESHED),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Default.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    stringResource(R.string.calendar_not_refreshed, format.savedAt(notRefreshed)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = callbacks.onRefresh, modifier = Modifier.testTag(CalendarTags.RETRY_REFRESH)) {
                    Text(stringResource(R.string.calendar_retry))
                }
            }
        }
        if (model.firstSync) {
            Notice(
                icon = Icons.Default.Refresh,
                title = stringResource(R.string.calendar_first_sync_title),
                body = stringResource(R.string.calendar_first_sync_body),
                container = MaterialTheme.colorScheme.surfaceVariant,
                tint = MaterialTheme.colorScheme.primary,
                tag = CalendarTags.FIRST_SYNC,
            )
        }
        if (month in model.truncatedMonths) {
            Notice(
                icon = Icons.Default.Warning,
                title = stringResource(R.string.calendar_truncated_title, format.monthName(month)),
                body = stringResource(R.string.calendar_truncated_body),
                container = colors.waitsContainer,
                tint = colors.waits,
                tag = CalendarTags.TRUNCATED,
                action = stringResource(R.string.calendar_load_again) to { callbacks.onReloadMonth(month) },
            )
        }
    }
}

@Composable
private fun Notice(
    icon: ImageVector,
    title: String,
    body: String,
    container: Color,
    tint: Color,
    tag: String,
    action: Pair<String, () -> Unit>? = null,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = container,
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testTag(tag),
    ) {
        // The action sits beside the words rather than under them, so the notice takes as few lines as it can.
        Row(
            Modifier.padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(title) }
                    append(" ")
                    append(body)
                },
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            if (action != null) {
                TextButton(onClick = action.second, modifier = Modifier.testTag(CalendarTags.LOAD_AGAIN)) {
                    Text(action.first)
                }
            }
        }
    }
}

/**
 * The slot above the bottom edge: Today while today is off screen, and the offline capsule. Both at
 * once share it, the capsule cut to its icon and the save time so Today stays reachable.
 */
@Composable
private fun BottomSlot(
    showToday: Boolean,
    state: CalendarScreenState,
    format: CalendarFormat,
    onToday: () -> Unit,
    modifier: Modifier,
) {
    val offline = state.reachability != Reachability.Online
    if (!showToday && !offline) return
    Row(
        modifier.navigationBarsPadding().padding(bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showToday) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 3.dp,
                shadowElevation = 3.dp,
                modifier = Modifier.clickable(onClick = onToday).testTag(CalendarTags.TODAY),
            ) {
                Row(
                    Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Default.KeyboardArrowUp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        stringResource(R.string.calendar_today),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        if (offline) {
            val saved = state.savedAtMs?.let { format.savedAt(it) }
            val offlineWord =
                if (state.reachability == Reachability.Offline) {
                    R.string.calendar_offline
                } else {
                    R.string.calendar_server_unreachable
                }
            val why = stringResource(offlineWord)
            val parts =
                if (showToday) {
                    listOf(saved ?: why)
                } else {
                    listOfNotNull(
                        why,
                        saved?.let { stringResource(R.string.calendar_saved_at, it) },
                        state.model.waiting
                            .takeIf { it > 0 }
                            ?.let { waitingText(it) },
                    )
                }
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                modifier = Modifier.testTag(CalendarTags.CAPSULE),
            ) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        ImageVector.vectorResource(R.drawable.ic_calendar_offline),
                        contentDescription = stringResource(R.string.calendar_offline),
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(parts.joinToString(" · "), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun ErrorPage(
    error: CalendarError,
    onRetry: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 32.dp).testTag(CalendarTags.ERROR),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(64.dp))
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.errorContainer) {
            Icon(
                Icons.Default.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(20.dp).size(36.dp),
            )
        }
        Spacer(Modifier.height(20.dp))
        Text(
            stringResource(R.string.calendar_error_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            when (error) {
                CalendarError.Offline -> stringResource(R.string.calendar_error_offline)
                is CalendarError.Server -> stringResource(R.string.calendar_error_server, error.message.sentence())
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth().testTag(CalendarTags.ERROR_RETRY)) {
            Text(stringResource(R.string.calendar_try_again))
        }
    }
}

/** [this] as a sentence of its own: a server's words may come without the full stop. */
private fun String.sentence(): String = trim().let { if (it.last() in ".!?") it else "$it." }

/**
 * The header (title and strips) and the bottom slot draw in fixed places, so they stop growing at a large
 * text size; the List between them is where large text goes.
 */
@Composable
internal fun CappedFontScale(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, minOf(density.fontScale, HEADER_FONT_SCALE)),
        content = content,
    )
}

private const val HEADER_FONT_SCALE = 1.3f
