package com.frederikberg.mailverdict.calendar

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.onConsumedWindowInsetsChanged
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MailOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.kit.calendar.CalendarListModel
import com.frederikberg.mailverdict.kit.calendar.CalendarRow
import com.frederikberg.mailverdict.kit.calendar.CalendarState
import com.frederikberg.mailverdict.kit.calendar.CalendarView
import com.frederikberg.mailverdict.kit.calendar.CalendarViewport
import com.frederikberg.mailverdict.kit.calendar.CalendarWindow
import com.frederikberg.mailverdict.kit.calendar.EventKey
import com.frederikberg.mailverdict.kit.live.Reachability
import com.frederikberg.mailverdict.shell.ShellSlot
import com.frederikberg.mailverdict.ui.CreateButton
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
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
    const val HANDLE = "calendar-handle"
    const val TODAY = "calendar-today"
    const val CAPSULE = "calendar-capsule"
    const val ERROR = "calendar-error"
    const val ERROR_RETRY = "calendar-error-retry"
    const val MORE = "calendar-more"
    const val MORE_COUNT = "calendar-more-count"
    const val MORE_ICON = "calendar-more-icon"
    const val REFRESH = "calendar-refresh"
    const val SEARCH = "calendar-search"
    const val NOT_REFRESHED = "calendar-not-refreshed"
    const val RETRY_REFRESH = "calendar-retry-refresh"
    const val CREATE = "calendar-create"
    const val SNACKBAR = "calendar-snackbar"

    fun row(key: String) = "calendar-row:$key"

    fun todayArrow(arrow: TodayArrow) = "calendar-today-arrow:$arrow"

    fun day(day: LocalDate) = "calendar-day:$day"

    /** The cake beside [day]'s number in a strip or a grid's day header. */
    fun birthdays(day: LocalDate) = "calendar-birthdays:$day"

    fun retry(month: YearMonth) = "calendar-retry:$month"

    fun menu(label: Int) = "calendar-menu:$label"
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
    /** The server is reachable and a read of a month the phone holds failed: what shows may be old. */
    val refreshFailed: Boolean = false,
    /** When the selected day's month was last read, if [refreshFailed] and its own read is one that failed. */
    val notRefreshedSince: Long? = null,
    /** Nothing is known and the first read failed: the whole List is this message. */
    val error: CalendarError?,
    val viewport: CalendarViewport?,
    /** How many things wait for the person, as the server counts them; null while that is not known. */
    val invitations: Int? = null,
    /** An event just added, to bring into view without changing the selected day. */
    val reveal: CalendarState.Reveal? = null,
    /** The strips show week numbers: this phone's choice. */
    val showsWeekNumbers: Boolean = true,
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
    /** A birthday's cake beside its day's number: the person. Null leaves the cake a mark only. */
    val onOpenBirthday: ((EventKey) -> Unit)? = null,
    val onOpenInvitations: (() -> Unit)? = null,
    /** The day turned while the List was at rest: the calendar opens on the new day. */
    val onNewDay: () -> Unit = {},
    /** The round create button: a new event on the selected day. Null leaves the button out. */
    val onCreate: (() -> Unit)? = null,
    /** The List brought [CalendarState.Reveal]'s event into view. */
    val onRevealed: (CalendarState.Reveal) -> Unit = {},
    /** The screens the "..." menu opens beside Refresh. */
    val menu: CalendarMenuActions = CalendarMenuActions(),
)

/**
 * The calendar's List view: the month in the top bar, the week strip (or the month strip) holding the
 * selected day, the lines about what waits or what is missing, and the List of days, which holds its
 * place by row identity whatever arrives around the reader.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CalendarScreen(
    state: CalendarScreenState,
    callbacks: CalendarCallbacks,
    listState: LazyListState =
        rememberCalendarListState(state.window, state.model.rows, state.viewport, state.selectedDay),
    /** A change jumps to today: the Calendar tab pressed while the List shows. */
    toToday: Int = 0,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    /** The other views and the view menu; without it the screen is the List alone. */
    views: CalendarViewsUi? = null,
) {
    val view = views?.state?.current ?: CalendarView.List
    val drillFrom = views?.state?.drillFrom
    // A short window (a phone on its side) gives its height to the content: no invitations band (the tab's badge and
    // the menu's count say it), no week strip over views whose own headers name the days, no month strip. Decided by
    // the window's size alone, never by scrolling.
    val shortWindow = LocalConfiguration.current.screenHeightDp < SHORT_WINDOW_DP
    val format = rememberCalendarFormat(state.zone, state.today)
    val colors = rememberCalendarColors()
    val metrics = rememberCalendarRowMetrics(format)
    val density = LocalDensity.current
    var monthStripOpen by rememberSaveable { mutableStateOf(false) }
    // A List opening without a place of its own opens on the selected day, unless an event is about to be brought
    // into view there.
    var jumpTo by remember(state.window) {
        mutableStateOf(state.selectedDay.takeIf { state.viewport == null && state.reveal == null })
    }
    // The invitations count came after the rows were drawn: its line waits for a jump (see the lines below).
    var countLate by remember { mutableStateOf(false) }
    val jump = { day: LocalDate ->
        jumpTo = day
        if (state.invitations != null) countLate = false
        callbacks.onSelectDay(day)
    }
    // The selected day, the strip's week, the title and the List's place are one state. The List's own scrolling
    // moves the selected day (the finger's day); a day selected any other way (a strip, Today, another screen, a
    // restored process, a new day) moves the List to it. A reveal moves the List itself, to its event.
    var fingerDay by remember { mutableStateOf<LocalDate?>(null) }
    var seenSelected by remember { mutableStateOf(state.selectedDay) }
    if (state.selectedDay != seenSelected) {
        seenSelected = state.selectedDay
        if (state.selectedDay != fingerDay && state.reveal == null) {
            jumpTo = state.selectedDay
            if (state.invitations != null) countLate = false
        }
    }
    // The grids and the month view come back to now on Today, also when the day shown is today already.
    var nowJumps by remember { mutableIntStateOf(0) }
    val toTodayEverywhere: () -> Unit = {
        jump(state.today)
        nowJumps++
    }
    LaunchedEffect(toToday) { if (toToday > 0) toTodayEverywhere() }
    // Coming back to the List from another view, it opens on the day that view showed.
    var listShown by remember { mutableStateOf(view == CalendarView.List) }
    LaunchedEffect(view) {
        if (view == CalendarView.List && !listShown) jumpTo = state.selectedDay
        listShown = view == CalendarView.List
    }
    BackHandler(enabled = drillFrom != null) { views?.onBack?.invoke() }
    var monthViewTitle by remember { mutableStateOf<YearMonth?>(null) }
    var otherTodayShown by remember { mutableStateOf(true) }
    val rows = state.model.rows
    // Rows by key: a layout drawn before the rows changed names its rows by key, and an index into the new rows
    // would name another row (the title naming February over December's rows).
    val shownRows by rememberUpdatedState(remember(rows) { rows.associateBy { it.key } })
    // The title names the month of the rows being read, except while the selected day's month is not known
    // (being read, or not saved offline): the List cannot bring such a day to its top, so the title names the
    // month the strip shows, never the last month listed above it.
    // The day of the List's top row, read only when it changes: where Today's arrow points.
    val listTopDay by remember(listState, state.today) {
        derivedStateOf {
            listState.layoutInfo.visibleItemsInfo
                .firstOrNull()
                ?.let { shownRows[it.key]?.day(state.today) }
        }
    }
    val monthInView by remember(listState, state.today) {
        derivedStateOf {
            val info = listState.layoutInfo
            info.visibleItemsInfo
                .filter { it.offset + it.size > info.viewportStartOffset + it.size / 3 }
                .firstNotNullOfOrNull { shownRows[it.key]?.month(state.today) }
        }
    }
    // At the List's end a selected day in the last screenful cannot reach the top, so the top row names an earlier
    // month: there the title names the selected day's, as the strip does.
    val selectedAtEnd by remember(listState, state.today, state.selectedDay) {
        derivedStateOf {
            !listState.canScrollForward &&
                listState.layoutInfo.visibleItemsInfo.any { shownRows[it.key]?.day(state.today) == state.selectedDay }
        }
    }
    // While the List is on its way to the selected day (a jump or a reveal not drawn yet), it names that day's month.
    val listMoving = jumpTo != null || state.reveal != null
    val month =
        when (view) {
            CalendarView.List ->
                monthInView?.takeIf { !listMoving && !selectedAtEnd && state.model.isKnown(state.selectedDay) }
                    ?: YearMonth.from(state.selectedDay)
            CalendarView.Month -> monthViewTitle ?: YearMonth.from(state.selectedDay)
            else -> YearMonth.from(state.selectedDay)
        }
    // A day turning while the reader's finger moves the List leaves them where they are; the next opening
    // starts on the new day.
    LaunchedEffect(state.today) { if (!listState.isScrollInProgress) callbacks.onNewDay() }
    // The count's first answer arriving after the rows are drawn (a first start, with no saved copy) would push them
    // down: the invitations line then waits for the List's next jump or the screen's next opening, while the tab's
    // badge and the menu say the number.
    if (state.invitations == null && state.model.isKnown(state.selectedDay)) countLate = true
    // The lines above the List change only while it is at rest, so nothing moves under the reader's finger, and in
    // the frame the rows change, never one after them.
    val lines =
        HeaderLines(
            if (countLate) 0 else state.invitations ?: 0,
            state.refreshFailed,
            state.notRefreshedSince,
            state.model.firstSync,
        )
    var restingLines by remember { mutableStateOf(lines) }
    val scrolling = listState.isScrollInProgress
    val shownLines = if (scrolling) restingLines else lines
    SideEffect { if (!scrolling) restingLines = lines }
    val stripToggle =
        stringResource(if (monthStripOpen) R.string.calendar_month_strip_close else R.string.calendar_month_strip_open)

    Scaffold(
        modifier = Modifier.testTag(CalendarTags.SCREEN),
        // The List runs to the bottom edge, under the navigation bar; its own inset keeps the last row clear.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            callbacks.onCreate?.let { create ->
                CreateButton(
                    onClick = create,
                    modifier = Modifier.navigationBarsPadding().testTag(CalendarTags.CREATE),
                ) { Icon(Icons.Default.Add, contentDescription = stringResource(R.string.calendar_new_event)) }
            }
        },
        // On a short window the snackbar would stand above the create button, in the middle of the content: it goes
        // to the bottom edge instead, beside the button (below, with the content).
        snackbarHost = { if (!shortWindow) SnackbarHost(snackbar, Modifier.navigationBarsPadding()) },
        topBar = {
            CappedFontScale {
                TopAppBar(
                    navigationIcon = {
                        if (drillFrom != null && views != null) {
                            CalendarViewBack(drillFrom, views.onBack)
                        } else {
                            callbacks.onBack?.let {
                                IconButton(
                                    onClick = it,
                                ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null) }
                            }
                        }
                    },
                    title = {
                        // In the month view the name only names the month: there is no strip to open; a short window
                        // has no room for one.
                        val opensStrip = view != CalendarView.Month && !shortWindow
                        val toggle =
                            if (opensStrip) Modifier.clickable { monthStripOpen = !monthStripOpen } else Modifier
                        Row(
                            Modifier
                                .minimumInteractiveComponentSize()
                                .then(toggle)
                                .testTag(CalendarTags.TITLE),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // Day on a short window has neither strip nor day header: the title names the day.
                            if (shortWindow && view == CalendarView.Day) {
                                Text(
                                    format.shortDayTitle(state.selectedDay),
                                    style = MaterialTheme.typography.headlineSmall,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                return@Row
                            }
                            // The title never wraps: the year and the arrow keep their width, and the month takes
                            // what is left, its short name when the full one does not fit there.
                            BarMonthName(format, month, Modifier.weight(1f, fill = false))
                            if (month.year != state.today.year) {
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "${month.year}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                            if (opensStrip) {
                                Icon(
                                    if (monthStripOpen) Icons.Default.KeyboardArrowUp else Icons.Default.ArrowDropDown,
                                    contentDescription = stripToggle,
                                )
                            }
                        }
                    },
                    actions = {
                        // Search where an Android person looks for it; a day opened from Week or Month has its way
                        // back in the bar, and Search waits in the menu there.
                        val searchInBar = drillFrom == null
                        callbacks.menu.onSearch?.takeIf { searchInBar }?.let { search ->
                            IconButton(onClick = search, modifier = Modifier.testTag(CalendarTags.SEARCH)) {
                                Icon(
                                    Icons.Default.Search,
                                    contentDescription = stringResource(R.string.calendar_menu_search),
                                )
                            }
                        }
                        views?.let { CalendarViewMenu(view, it.onChoose) }
                        MoreMenu(callbacks.menu, !searchInBar, state.invitations, shortWindow, callbacks.onRefresh)
                    },
                )
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            val days =
                StripDays(
                    state.today,
                    state.selectedDay,
                    state.model,
                    format,
                    colors,
                    state.showsWeekNumbers,
                    jump,
                    callbacks.onOpenBirthday,
                )
            // The List and Day carry the week strip; 3 Days and Week page their own day headers, and show the month
            // strip only when it is opened from the title; the month view is a month itself. A short window has no
            // strip at all: the List's day headings, the title and Today say where it is.
            val strips =
                !shortWindow &&
                    (
                        view == CalendarView.List ||
                            view == CalendarView.Day ||
                            (monthStripOpen && view != CalendarView.Month)
                    )
            val stripOpen = monthStripOpen && !shortWindow
            if (strips) CappedFontScale { Strips(days, stripOpen) { monthStripOpen = it } }
            Banners(if (shortWindow) shownLines.copy(invitations = 0) else shownLines, format, colors, callbacks)
            HorizontalDivider(Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
            // Under the app's bar the system navigation bar is the bar's, and the List's end leaves room for
            // what is left of it only.
            var consumed by remember { mutableStateOf(WindowInsets(0, 0, 0, 0)) }
            Box(Modifier.weight(1f).onConsumedWindowInsetsChanged { consumed = it }) {
                val error = state.error
                val navigationBar =
                    WindowInsets.navigationBars
                        .exclude(consumed)
                        .asPaddingValues()
                        .calculateBottomPadding()
                val input = views?.input
                var todayShown = true
                if (error != null) {
                    ErrorPage(error, callbacks.onRetry)
                } else if (view == CalendarView.Month && input != null && views != null) {
                    CalendarMonthView(
                        input,
                        format,
                        colors,
                        toToday = nowJumps,
                        bottomInset = 88.dp + navigationBar,
                        callbacks =
                            CalendarMonthCallbacks(
                                onOpenDay = views.month.onOpenDay,
                                onCreateDay = views.month.onCreateDay,
                                onNeedMonths = views.month.onNeedMonths,
                                onMonthInView = { monthViewTitle = it },
                                onTodayShown = { otherTodayShown = it },
                            ),
                    )
                    todayShown = otherTodayShown
                } else if (view.gridColumns != null && input != null && views != null) {
                    CalendarTimeGrid(
                        view,
                        input,
                        format,
                        colors,
                        views.newEventMinutes,
                        toNow = nowJumps,
                        bottomInset = 88.dp + navigationBar,
                        callbacks =
                            CalendarGridCallbacks(
                                onOpenEvent = views.grid.onOpenEvent,
                                onOpenDay = views.grid.onOpenDay,
                                onTurnPage = views.grid.onTurnPage,
                                onNeedMonths = views.grid.onNeedMonths,
                                onLift = views.grid.onLift,
                                onDrop = views.grid.onDrop,
                                onCreateAt = views.grid.onCreateAt,
                                onRefused = views.grid.onRefused,
                                onTodayShown = { otherTodayShown = it },
                                onRevealed = callbacks.onRevealed,
                            ),
                        reveal = state.reveal,
                    )
                    todayShown = otherTodayShown
                } else {
                    val heightPx = { row: CalendarRow -> with(density) { metrics.heightOf(row).roundToPx() } }
                    // A List whose rows all fit at once has no place of the reader's: when rows land that it can no
                    // longer show at once (a calendar emptied and filled again), it opens on the selected day rather
                    // than staying on its first row, months before it.
                    val latestRows by rememberUpdatedState(rows)
                    var wholeRows by remember { mutableStateOf<List<CalendarRow>?>(null) }
                    LaunchedEffect(listState) {
                        snapshotFlow {
                            val info = listState.layoutInfo
                            info.totalItemsCount > 0 && info.visibleItemsInfo.size == info.totalItemsCount
                        }.collect { whole -> wholeRows = if (whole) latestRows else null }
                    }
                    if (wholeRows != null && wholeRows !== rows) {
                        wholeRows = null
                        if (jumpTo == null && state.reveal == null) jumpTo = state.selectedDay
                    }
                    HoldPlace(listState, rows, heightPx, jumpTo) { jumpTo = null }
                    FollowFinger(listState, rows, state.today) { day ->
                        fingerDay = day
                        callbacks.onScrolledToDay(day)
                    }
                    ReadAhead(listState, rows, callbacks.onNeedMonth)
                    ReportPlace(listState, callbacks.onViewport)
                    RevealRow(listState, rows, heightPx, state.reveal, callbacks.onRevealed)
                    val context =
                        CalendarRowContext(
                            state.today,
                            state.window.center,
                            format,
                            colors,
                            metrics,
                            rememberCalendarRowWords(format),
                            callbacks.onOpenEvent,
                            callbacks.onRetryMonth,
                            callbacks.onReloadMonth,
                        )
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(bottom = 88.dp + navigationBar),
                        modifier = Modifier.fillMaxSize().testTag(CalendarTags.LIST),
                    ) {
                        items(rows, key = { it.key }, contentType = { it::class }) { row ->
                            CalendarListRow(row, context)
                        }
                    }
                    // Today is in view when a row of its own is, or the row standing for its month while it loads.
                    val listTodayShown by remember(listState, state.today) {
                        derivedStateOf {
                            listState.layoutInfo.visibleItemsInfo.any { info ->
                                when (val row = shownRows[info.key]) {
                                    is CalendarRow.MonthUnknown -> state.today in row
                                    else -> row?.day(state.today) == state.today
                                }
                            }
                        }
                    }
                    // On its way to a day (a jump waits while the day's month is read), the List is where it goes: Today
                    // shows by that day, so it does not show, go and show again while the rows arrive.
                    todayShown = jumpTo?.let { it == state.today } ?: listTodayShown
                }
                if (error == null) {
                    // The slot is as high as the List's bottom inset holds, whatever the text size; at a large one
                    // the capsule is short, so it covers less of the rows under it.
                    CappedFontScale {
                        // The arrow points where today is: sideways in the paging grids, up or down in the List and Month.
                        val arrow =
                            when {
                                view.gridColumns != null ->
                                    if (state.today < state.selectedDay) TodayArrow.Earlier else TodayArrow.Later
                                view == CalendarView.Month ->
                                    if (YearMonth.from(state.today) < (monthViewTitle ?: YearMonth.from(state.today))) {
                                        TodayArrow.Above
                                    } else {
                                        TodayArrow.Below
                                    }
                                else ->
                                    if ((jumpTo ?: listTopDay)?.let { state.today < it } != false) {
                                        TodayArrow.Above
                                    } else {
                                        TodayArrow.Below
                                    }
                            }
                        BottomSlot(
                            toastShowing = snackbar.currentSnackbarData != null,
                            showToday = !todayShown,
                            arrow = arrow,
                            state = state,
                            format = format,
                            rowsFontScale = density.fontScale,
                            onToday = toTodayEverywhere,
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                }
                if (shortWindow) {
                    SnackbarHost(
                        snackbar,
                        Modifier
                            .align(Alignment.BottomStart)
                            .navigationBarsPadding()
                            .padding(end = CREATE_BUTTON_ROOM)
                            .testTag(CalendarTags.SNACKBAR),
                    )
                }
            }
        }
    }
}

/** [row] is the event this reveal brings into view, on its first day. */
private fun CalendarState.Reveal.isRow(row: CalendarRow): Boolean =
    row is CalendarRow.Event && row.day == day && EventKey.of(row.event) == key

/**
 * Brings an event to the List's top, the one strip of the List a sheet over it leaves in sight, from above or from
 * below alike, with its day's heading above it wherever the heading and the event fit the List together. Waits
 * while the event's month is read, and stays pending until a layout has drawn the List there: rows landing in
 * between restart it with the event's new index, after [HoldPlace] has asked to keep the old place, so the event
 * wins.
 */
@Composable
private fun RevealRow(
    listState: LazyListState,
    rows: List<CalendarRow>,
    heightPx: (CalendarRow) -> Int,
    reveal: CalendarState.Reveal?,
    onRevealed: (CalendarState.Reveal) -> Unit,
) {
    LaunchedEffect(reveal, rows) {
        val target = reveal ?: return@LaunchedEffect
        val index = rows.indexOfFirst { target.isRow(it) }
        if (index < 0) return@LaunchedEffect
        val viewport = snapshotFlow { listState.layoutInfo }.first { it.viewportSize.height > 0 }
        val height = viewport.viewportSize.height - viewport.afterContentPadding
        listState.requestScrollToItem(revealLanding(rows, index, target.day, heightPx, height))
        snapshotFlow { listState.layoutInfo }.drop(1).first()
        onRevealed(target)
    }
}

@Composable
private fun MoreMenu(
    menu: CalendarMenuActions,
    searchInMenu: Boolean,
    invitations: Int?,
    /** No invitations band above the List: the menu's button carries their number. */
    countsOnButton: Boolean,
    onRefresh: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val count = invitations?.takeIf { countsOnButton && it > 0 && menu.onInvitations != null }
    // The count stands beside the dots, so the button keeps room at the screen's edge for it.
    Box(if (count != null) Modifier.padding(end = BADGE_ROOM) else Modifier) {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag(CalendarTags.MORE)) {
            BadgedBox(
                badge = {
                    if (count != null) {
                        // Beside the three dots, not over the upper one.
                        Badge(
                            containerColor = rememberCalendarColors().waits,
                            contentColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.offset(x = 6.dp).testTag(CalendarTags.MORE_COUNT),
                        ) { Text("$count") }
                    }
                },
            ) {
                Icon(
                    Icons.Default.MoreVert,
                    contentDescription = stringResource(R.string.calendar_more),
                    modifier = Modifier.testTag(CalendarTags.MORE_ICON),
                )
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            // By how often each is used; an entry whose screen is not there is left out.
            for ((label, icon, action, count) in menu.entries(searchInMenu, invitations)) {
                DropdownMenuItem(
                    text = { Text(stringResource(label) + (count?.let { " · $it" } ?: "")) },
                    leadingIcon = { Icon(icon, contentDescription = null) },
                    onClick = {
                        open = false
                        action()
                    },
                    modifier = Modifier.testTag(CalendarTags.menu(label)),
                )
            }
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

/** What the lines fixed under the strip say. */
private data class HeaderLines(
    val invitations: Int,
    val refreshFailed: Boolean,
    val notRefreshedSince: Long?,
    val firstSync: Boolean,
)

/**
 * The lines fixed under the strip: what waits for the person, a refresh that failed, the first sync. None
 * depends on where the reader is: what belongs to one month is a row of the List at that month.
 */
@Composable
private fun Banners(
    lines: HeaderLines,
    format: CalendarFormat,
    colors: CalendarColors,
    callbacks: CalendarCallbacks,
) {
    val invitations = lines.invitations
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        if (invitations > 0) {
            val open = callbacks.onOpenInvitations
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.waitsContainer,
                border = BorderStroke(1.dp, colors.waitsOutline),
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
        if (lines.refreshFailed) {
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
                    lines.notRefreshedSince?.let { stringResource(R.string.calendar_not_refreshed, format.savedAt(it)) }
                        ?: stringResource(R.string.calendar_not_refreshed_plain),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = callbacks.onRefresh, modifier = Modifier.testTag(CalendarTags.RETRY_REFRESH)) {
                    Text(stringResource(R.string.calendar_retry))
                }
            }
        }
        if (lines.firstSync) {
            Notice(
                icon = Icons.Default.Refresh,
                title = stringResource(R.string.calendar_first_sync_title),
                body = stringResource(R.string.calendar_first_sync_body),
                container = MaterialTheme.colorScheme.surfaceVariant,
                tint = MaterialTheme.colorScheme.primary,
                tag = CalendarTags.FIRST_SYNC,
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
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = container,
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testTag(tag),
    ) {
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
        }
    }
}

/** Where today lies from what the view shows. */
enum class TodayArrow { Earlier, Later, Above, Below }

/**
 * The shell's slot above the bottom edge: the offline capsule and Today while today is off screen. Both at
 * once share it, the capsule cut to the save time and what waits so Today stays reachable.
 */
@Composable
private fun BottomSlot(
    toastShowing: Boolean,
    showToday: Boolean,
    arrow: TodayArrow,
    state: CalendarScreenState,
    format: CalendarFormat,
    rowsFontScale: Float,
    onToday: () -> Unit,
    modifier: Modifier,
) {
    ShellSlot(
        toastShowing = toastShowing,
        todayWanted = showToday,
        capsule = if (state.reachability != Reachability.Online) { short -> Capsule(state, format, short) } else null,
        modifier = modifier.navigationBarsPadding().padding(bottom = 16.dp),
        fontScale = rowsFontScale,
    ) {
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
                    when (arrow) {
                        TodayArrow.Earlier -> Icons.AutoMirrored.Filled.KeyboardArrowLeft
                        TodayArrow.Later -> Icons.AutoMirrored.Filled.KeyboardArrowRight
                        TodayArrow.Above -> Icons.Default.KeyboardArrowUp
                        TodayArrow.Below -> Icons.Default.KeyboardArrowDown
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag(CalendarTags.todayArrow(arrow)),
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
}

/** The offline capsule; [short] drops the words around the save time. */
@Composable
private fun Capsule(
    state: CalendarScreenState,
    format: CalendarFormat,
    short: Boolean,
) {
    // Since when it catches up says how old the page is; a second time beside it would only be read as another fact.
    val saved = state.savedAtMs?.takeIf { state.reachability !is Reachability.CatchingUp }?.let { format.savedAt(it) }
    val catchingUp = state.reachability.catchingUpText()
    val why =
        catchingUp ?: stringResource(
            if (state.reachability == Reachability.Offline) {
                R.string.calendar_offline
            } else {
                R.string.calendar_server_unreachable
            },
        )
    val waiting =
        state.model.waiting
            .takeIf { it > 0 }
            ?.let { waitingText(it) }
    // Short, the word that says what the time is stays: "Offline · 13:47", and what waits only when anything does.
    val parts =
        if (short) {
            listOfNotNull(why, saved, waiting)
        } else {
            listOfNotNull(why, saved?.let { stringResource(R.string.calendar_saved_at, it) }, waiting)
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

/** The month in the bar on one line: its full name where that fits the width given, else its short name. */
@Composable
private fun BarMonthName(
    format: CalendarFormat,
    month: YearMonth,
    modifier: Modifier,
) {
    val style = MaterialTheme.typography.headlineSmall
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val full = format.monthName(month)
        val fits = measurer.measure(full, style, maxLines = 1, softWrap = false).size.width <= constraints.maxWidth
        Text(
            if (fits) full else format.shortMonthName(month),
            style = style,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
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

/** The create button and its margin, which a snackbar beside it leaves free. */
private val CREATE_BUTTON_ROOM = 72.dp

/** Below this height a window is short (a phone on its side), and the calendar's chrome gives way to its content. */
internal const val SHORT_WINDOW_DP = 480

/** What the menu button's count reaches past the button, kept clear of the screen's edge. */
private val BADGE_ROOM = 12.dp
