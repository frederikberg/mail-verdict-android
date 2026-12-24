package com.frederikberg.mailverdict.calendar

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.kit.calendar.CalendarAllDayArea
import com.frederikberg.mailverdict.kit.calendar.CalendarAllDayItem
import com.frederikberg.mailverdict.kit.calendar.CalendarAutoScroll
import com.frederikberg.mailverdict.kit.calendar.CalendarBlockStyle
import com.frederikberg.mailverdict.kit.calendar.CalendarBlockTitle
import com.frederikberg.mailverdict.kit.calendar.CalendarColor
import com.frederikberg.mailverdict.kit.calendar.CalendarDayKnown
import com.frederikberg.mailverdict.kit.calendar.CalendarDrag
import com.frederikberg.mailverdict.kit.calendar.CalendarDragPreview
import com.frederikberg.mailverdict.kit.calendar.CalendarDropScroll
import com.frederikberg.mailverdict.kit.calendar.CalendarGridBlock
import com.frederikberg.mailverdict.kit.calendar.CalendarGridBuilder
import com.frederikberg.mailverdict.kit.calendar.CalendarGridGeometry
import com.frederikberg.mailverdict.kit.calendar.CalendarGridInput
import com.frederikberg.mailverdict.kit.calendar.CalendarGridPage
import com.frederikberg.mailverdict.kit.calendar.CalendarGutter
import com.frederikberg.mailverdict.kit.calendar.CalendarGutterLabel
import com.frederikberg.mailverdict.kit.calendar.CalendarLift
import com.frederikberg.mailverdict.kit.calendar.CalendarState
import com.frederikberg.mailverdict.kit.calendar.CalendarTimeRules
import com.frederikberg.mailverdict.kit.calendar.CalendarUnknownRun
import com.frederikberg.mailverdict.kit.calendar.CalendarView
import com.frederikberg.mailverdict.kit.calendar.EventDetail
import com.frederikberg.mailverdict.kit.calendar.EventKey
import com.frederikberg.mailverdict.kit.calendar.QueueMark
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt
import java.time.format.TextStyle as DayNameStyle

object CalendarGridTags {
    const val GRID = "calendar-grid"
    const val ALL_DAY = "calendar-all-day"
    const val GUTTER = "calendar-gutter"
    const val LIFTED = "calendar-lifted"

    fun block(
        day: LocalDate,
        key: EventKey,
    ) = "calendar-block:$day:$key"

    fun pill(key: EventKey) = "calendar-pill:$key"

    fun header(day: LocalDate) = "calendar-grid-day:$day"

    fun gutter(kind: CalendarGutterLabel.Kind) = "calendar-gutter:${kind.name}"
}

/** What a time grid asks for. */
class CalendarGridCallbacks(
    val onOpenEvent: (EventKey) -> Unit,
    /** A day header in 3 Days or Week: that day in Day. */
    val onOpenDay: (LocalDate) -> Unit,
    /** The person turned to another page: [LocalDate] is the day selected there. */
    val onTurnPage: (LocalDate) -> Unit,
    val onNeedMonths: (Set<YearMonth>) -> Unit,
    /** Whether a long press on the event under [EventKey], in [LocalDate]'s column, lifts it. */
    val onLift: (EventKey, LocalDate) -> CalendarLift,
    /** A lifted event let go where it would land, somewhere new; true once the move is made, false when it is not. */
    val onDrop: suspend (EventKey, Instant, Instant) -> Boolean,
    /** A long press on empty time, let go at a day and minute: the quick sheet there. Null: no new block. */
    val onCreateAt: ((LocalDate, Int) -> Unit)?,
    /** A lift refused: the sentence that says why. */
    val onRefused: (String) -> Unit,
    /** Whether the page in view holds today, for the slot's Today. */
    val onTodayShown: (Boolean) -> Unit,
    /** The event brought into view is in view. */
    val onRevealed: (CalendarState.Reveal) -> Unit = {},
)

private const val PAGES = 20_000
private const val CENTER = PAGES / 2

/** How long a finger holds a lifted event at an edge before the grid turns the page. */
private const val EDGE_HOLD_MS = 600L
private val EDGE_ZONE = 16.dp

/** The least of the hours a grid keeps in sight, whatever the all-day area holds: two hours. */
private val MIN_HOURS = (2 * CalendarGridGeometry.HOUR_HEIGHT).dp
private val AUTO_SCROLL_ZONE = 32.dp

/** The hours' scroll per frame with the finger at the very edge. */
private val AUTO_SCROLL_MOST = 6.dp

/** How long a lifted event rests near the top or bottom before the hours scroll. */
private const val AUTO_SCROLL_DWELL_MS = 300L

/** The room a sentence with Undo takes above the create button, which a dropped event is kept clear of. */
private val SENTENCE_ROOM = 64.dp
private val END_MARGIN = 6.dp
private val DAY_CIRCLE = 34.dp
private val PILL_PADDING = 4.dp
private val PILL_GAP = 2.dp
private val BLOCK_EDGE = 3.dp

/** A lifted event, or a new block being placed, while the finger holds it. */
private class Lift(
    val key: EventKey,
    val drag: CalendarDrag,
    val newBlock: Boolean,
) {
    var proposal: CalendarDrag.Proposal? = null
}

/**
 * Day, 3 Days and Week: one time grid with 1, 3 or 7 columns. A horizontal pager of pages over a fixed large day
 * index; one vertical offset serves every page and the hour column, so turning a page keeps the hour. Above the
 * hours each page has its day headers (3 Days, Week) and its all-day area, which shows up to three lanes and a half
 * and scrolls the rest, its height changing only when a page is turned (or growing once while a page is read).
 *
 * A long press on an event lifts it: it follows the finger in quarter-hour steps with a tick each, its new times in
 * the hour column; held at the left or right edge it turns the page; held near the top or bottom the hours scroll.
 * A long press on empty time places a new block of the default length that follows the finger; letting go opens
 * the quick sheet there.
 */
@Composable
fun CalendarTimeGrid(
    view: CalendarView,
    input: CalendarGridInput,
    format: CalendarFormat,
    colors: CalendarColors,
    /** A new block's length. */
    newEventMinutes: Int,
    /** A change brings now back a third down the hours: Today. */
    toNow: Int,
    /** Room under the last hour for the slot and the bar. */
    bottomInset: Dp,
    callbacks: CalendarGridCallbacks,
    modifier: Modifier = Modifier,
    /** An event to bring into view (just added, or shown from elsewhere), on its day's page. */
    reveal: CalendarState.Reveal? = null,
) {
    val columns = view.gridColumns ?: return
    val firstDayOfWeek = format.firstDayOfWeek
    val selected = input.selectedDay
    var anchor by remember(view) { mutableStateOf(view.firstDay(selected, firstDayOfWeek)) }
    // A day that is no page's first day (Today in 3 Days) starts the pages anew from it.
    if (ChronoUnit.DAYS.between(anchor, view.firstDay(selected, firstDayOfWeek)) % columns != 0L) {
        anchor = view.firstDay(selected, firstDayOfWeek)
    }
    // Pages are built for one view: Day and 3 Days share their first day, and pages kept across the switch would draw
    // a one-day page under three columns.
    key(view, anchor) {
        TimeGridPages(
            view,
            columns,
            anchor,
            input,
            format,
            colors,
            newEventMinutes,
            toNow,
            bottomInset,
            callbacks,
            modifier,
            reveal,
        )
    }
}

@Composable
private fun TimeGridPages(
    view: CalendarView,
    columns: Int,
    anchor: LocalDate,
    input: CalendarGridInput,
    format: CalendarFormat,
    colors: CalendarColors,
    newEventMinutes: Int,
    toNow: Int,
    bottomInset: Dp,
    callbacks: CalendarGridCallbacks,
    modifier: Modifier,
    reveal: CalendarState.Reveal?,
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val viewConfiguration = LocalViewConfiguration.current
    val scope = rememberCoroutineScope()
    val firstDayOfWeek = format.firstDayOfWeek

    fun firstOf(page: Int): LocalDate = anchor.plusDays((page - CENTER).toLong() * columns)

    fun pageOf(day: LocalDate): Int {
        val days = ChronoUnit.DAYS.between(anchor, view.firstDay(day, firstDayOfWeek))
        return CENTER + Math.floorDiv(days, columns.toLong()).toInt()
    }
    val selectedPage = pageOf(input.selectedDay)
    val pager = rememberPagerState(initialPage = selectedPage) { PAGES }

    var preview by remember { mutableStateOf<CalendarDragPreview?>(null) }
    var lift by remember { mutableStateOf<Lift?>(null) }
    // A drag under the finger, else the one the input carries (a picture of a lifted event).
    val built = remember(input, preview) { if (preview == null) input else input.copy(drag = preview) }
    // Read through the latest input, so the finger's gesture, started once, hits what is drawn now.
    val latestInput by rememberUpdatedState(built)

    // Day carries the week strip above it, which shows its birthdays, except on a short window, which has none.
    val birthdaysInHeaders = columns > 1 || LocalConfiguration.current.screenHeightDp >= SHORT_WINDOW_DP

    fun pageModel(page: Int): CalendarGridPage =
        CalendarGridBuilder.page(firstOf(page), columns, latestInput, birthdaysInHeaders)

    // The selection moving for any other reason than a swipe turns the pages with it; a swipe selects the day there.
    val latestSelected by rememberUpdatedState(selectedPage)
    val latestDay by rememberUpdatedState(input.selectedDay)
    val turned by rememberUpdatedState(callbacks.onTurnPage)
    LaunchedEffect(selectedPage) { if (pager.currentPage != selectedPage) pager.scrollToPage(selectedPage) }
    // The page the hours were last opened for, and whether the selection now moving came from the reader's swipe.
    var opened by remember { mutableIntStateOf(selectedPage) }
    var swiped by remember { mutableStateOf(false) }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { page ->
            if (page != latestSelected) {
                swiped = true
                turned(latestDay.plusDays((page - latestSelected).toLong() * columns))
            }
        }
    }
    val current = pager.currentPage
    LaunchedEffect(current, anchor) {
        val days =
            (current - 1..current + 1).flatMap { page -> (0 until columns).map { firstOf(page).plusDays(it.toLong()) } }
        callbacks.onNeedMonths(days.map { YearMonth.from(it) }.toSet())
    }
    val today = input.today
    val currentModel = remember(built, current) { pageModel(current) }
    val showsToday = today in currentModel.days
    LaunchedEffect(showsToday) { callbacks.onTodayShown(showsToday) }

    // The all-day area's height follows the page only when it is turned; while it is read it only grows.
    // Its first height is the opened page's, in the first frame drawn.
    var area by remember { mutableStateOf(CalendarAllDayArea().pageTurned(pageModel(pager.settledPage).allDayLanes)) }
    var areaPage by remember { mutableIntStateOf(pager.settledPage) }
    val settled = pager.settledPage
    val settledLanes = remember(built, settled) { pageModel(settled).allDayLanes }
    LaunchedEffect(settled, settledLanes) {
        area =
            if (settled != areaPage && lift == null) {
                area.pageTurned(settledLanes)
            } else {
                area.contentChanged(settledLanes)
            }
        areaPage = settled
    }

    CappedFontScale {
        BoxWithConstraints(modifier.fillMaxSize()) {
            val measurer = rememberTextMeasurer()
            val typography = MaterialTheme.typography
            val hourStyle = typography.labelSmall
            val pillStyle = typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
            val allDayWord = stringResource(R.string.calendar_all_day)
            val metrics =
                remember(density, format, typography, allDayWord) {
                    val labels =
                        (0..24).map { CalendarGutter.hourLabel(format.clock, it) } +
                            format.clock.wallTime(java.time.LocalTime.of(23, 59))
                    // The hour column holds every hour, a time now and the all-day area's word.
                    val widest = (labels + allDayWord).maxOf { measurer.measure(it, hourStyle).size.width }
                    val pillLine = measurer.measure("Ag", pillStyle).size.height
                    val letterLine = measurer.measure("Mg", typography.labelMedium).size.height
                    val letters = "abcdefghijklmnopqrstuvwxyz"
                    val narrowStyle = typography.labelSmall.copy(fontWeight = FontWeight.SemiBold)
                    val letterWidth = measurer.measure(letters, narrowStyle).size.width
                    val wideStyle = typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                    val wideLetterWidth = measurer.measure(letters, wideStyle).size.width
                    with(density) {
                        GridMetrics(
                            gutter = maxOf(widest.toDp() + 12.dp, 44.dp),
                            allDayRow = pillLine.toDp() + PILL_PADDING * 2 + PILL_GAP,
                            header = letterLine.toDp() + DAY_CIRCLE + 8.dp,
                            letterWidth = letterWidth.toDp().value / letters.length * 1.1f,
                            wideLetterWidth = wideLetterWidth.toDp().value / letters.length * 1.1f,
                            narrowInk = hourStyle.fontSize.toDp(),
                            wideInk = wideStyle.fontSize.toDp(),
                            hourLine =
                                measurer
                                    .measure("08", hourStyle)
                                    .size.height
                                    .toDp(),
                            titleLine =
                                measurer
                                    .measure("Ag", typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
                                    .size.height
                                    .toDp(),
                        )
                    }
                }
            val headerHeight = if (columns > 1) metrics.header else 0.dp
            // On a short screen (a phone on its side) the area gives up rows, in halves, before the hours drop under
            // two hours' height; the rows it does not show scroll inside it.
            val fitting =
                kotlin.math.floor((maxHeight - headerHeight - MIN_HOURS) / metrics.allDayRow * 2f) / 2f
            // Cut short, it still ends on a half row, which says there is more to scroll to.
            val capped = if (fitting < area.rows) kotlin.math.floor(fitting - 0.5f) + 0.5f else area.rows
            val areaRows = minOf(area.rows, maxOf(capped, minOf(area.rows, 1.5f)))
            val areaHeight by animateDpAsState(metrics.allDayRow * areaRows, label = "all-day area")

            // One vertical offset, in px, for every page and the hour column, right in the first frame drawn: the hours'
            // height is what the constraints leave under the headers and the all-day area, known before layout.
            val firstGridHeight =
                with(density) { constraints.maxHeight - (headerHeight + metrics.allDayRow * areaRows).roundToPx() }
            var gridHeight by remember { mutableIntStateOf(firstGridHeight) }
            // A short window has the sentence beside the create button, at the bottom edge, not above it.
            val sentenceRoom = if (LocalConfiguration.current.screenHeightDp < SHORT_WINDOW_DP) 0.dp else SENTENCE_ROOM

            // Where [model]'s page opens: today on now, another day an hour above its first timed event.
            fun opening(
                height: Int,
                model: CalendarGridPage,
                onToday: Boolean = today in model.days,
            ): Float {
                val nowMinute = CalendarGridGeometry.openingMinute(true, input.now, input.clock)
                val first = model.columns.flatMap { it.blocks }.minOfOrNull { it.startMinute }
                val viewport = with(density) { height.toDp().value }
                val dp = CalendarGridGeometry.opening(onToday, nowMinute, first, viewport, bottomInset.value)
                return with(density) { dp.dp.toPx() }
            }
            var offset by rememberSaveable(view) { mutableFloatStateOf(opening(firstGridHeight, currentModel)) }
            val maxOffset =
                with(density) {
                    maxOf(CalendarGridGeometry.CONTENT_HEIGHT.dp.toPx() + bottomInset.toPx() - gridHeight, 0f)
                }
            val latestMax by rememberUpdatedState(maxOffset)
            val scrollable =
                rememberScrollableState { delta ->
                    val old = offset
                    offset = (offset - delta).coerceIn(0f, latestMax)
                    old - offset
                }
            // Today always lands on today and brings now, read from today itself: the page on show may still be the
            // one Today was pressed on.
            LaunchedEffect(toNow) {
                if (toNow > 0) offset = opening(gridHeight, currentModel, onToday = true).coerceAtMost(maxOffset)
            }
            // A day chosen elsewhere (the strip, a day header, the month) opens at its own hours; a swipe keeps the
            // hours where the reader left them.
            LaunchedEffect(selectedPage) {
                if (opened != selectedPage && !swiped) {
                    offset = opening(gridHeight, pageModel(selectedPage)).coerceAtMost(maxOffset)
                }
                opened = selectedPage
                swiped = false
            }
            // An event brought into view opens its page an hour above it, clear of the top and bottom edges, as a
            // page opens above its first event; an all-day one is in view with its page.
            LaunchedEffect(reveal, built) {
                val target = reveal ?: return@LaunchedEffect
                val model = pageModel(pageOf(target.day))
                val block = model.columns.flatMap { it.blocks }.firstOrNull { it.key == target.key }
                if (block == null && model.allDay.none { it.key == target.key }) return@LaunchedEffect
                if (block != null) {
                    val viewport = with(density) { gridHeight.toDp().value }
                    val dp = CalendarGridGeometry.opening(false, 0, block.startMinute, viewport, bottomInset.value)
                    offset = with(density) { dp.dp.toPx() }.coerceIn(0f, maxOffset)
                }
                callbacks.onRevealed(target)
            }

            // While an event is lifted: the finger, the edge it holds, the shake of a refused one.
            var finger by remember { mutableStateOf(Offset.Zero) }
            var edge by remember { mutableIntStateOf(0) }
            val shake = remember { Animatable(0f) }
            var shaken by remember { mutableStateOf<EventKey?>(null) }
            var pagerWidth by remember { mutableIntStateOf(0) }

            val geometry =
                with(density) {
                    GridPx(
                        gutter = metrics.gutter.toPx(),
                        top = headerHeight.toPx() + areaHeight.toPx(),
                        pagerWidth = pagerWidth.toFloat(),
                        columns = columns,
                        density = density.density,
                    )
                }
            val latestGeometry by rememberUpdatedState(geometry)
            val latestOffset by rememberUpdatedState(offset)
            val latestCallbacks by rememberUpdatedState(callbacks)

            fun where(position: Offset): Pair<LocalDate, Float>? {
                val g = latestGeometry
                val y = position.y - g.top
                if (y < 0f || g.pagerWidth <= 0f) return null
                val x = (position.x - g.gutter).coerceIn(0f, g.pagerWidth - 1f)
                val column = CalendarGridGeometry.column(x / g.density, g.pagerWidth / g.density, columns)
                return firstOf(pager.currentPage).plusDays(column.toLong()) to
                    CalendarGridGeometry.minute((y + latestOffset) / g.density)
            }

            fun hit(position: Offset): CalendarGridBlock? {
                val g = latestGeometry
                if (position.x < g.gutter || position.x > g.gutter + g.pagerWidth) return null
                val (day, minute) = where(position) ?: return null
                val page = pageModel(pager.currentPage)
                val column = page.columns.firstOrNull { it.day == day } ?: return null
                val columnWidth = g.pagerWidth / columns / g.density
                val x = (position.x - g.gutter) / g.density - columnWidth * page.columns.indexOf(column)
                // A finger just above or below a short event still takes it, for the tap and the lift alike.
                val slop = HIT_SLOP.value / CalendarGridGeometry.HOUR_HEIGHT * 60f
                return CalendarGridGeometry.blockNear(column, x, minute, columnWidth, slop)
            }

            fun move(position: Offset) {
                val held = lift ?: return
                finger = position
                val g = latestGeometry
                // Outside the day columns only: over the hour column, or in the margin and the last bit of the last day.
                val rightZone = minOf(EDGE_ZONE.value * g.density, g.pagerWidth / columns / 4)
                edge =
                    when {
                        position.x < g.gutter -> -1
                        position.x > g.gutter + g.pagerWidth - rightZone -> 1
                        else -> 0
                    }
                val (day, minute) = where(position) ?: return
                val proposal = held.drag.proposal(day, minute)
                if (proposal.step != held.proposal?.step) {
                    if (held.proposal != null) haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                    held.proposal = proposal
                    preview =
                        CalendarDragPreview(held.key, proposal.start, proposal.end, if (held.newBlock) "" else null)
                }
            }

            fun finish(drop: Boolean) {
                val held = lift ?: return
                lift = null
                edge = 0
                val proposal = held.proposal
                preview = null
                if (!drop || proposal == null) return
                if (held.newBlock) {
                    val start = CalendarTimeRules.wallClock(proposal.start, input.clock.zone)
                    val minute = start.hour * 60 + start.minute
                    latestCallbacks.onCreateAt?.invoke(start.toLocalDate(), minute)
                } else if (!proposal.unchanged) {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    val zone = input.clock.zone
                    scope.launch {
                        // Once the move is made (a question answered, never cancelled): the moved block in view, clear
                        // of the slot under the hours and of the sentence with its Undo above the create button.
                        if (!latestCallbacks.onDrop(held.key, proposal.start, proposal.end)) return@launch
                        val y = { instant: Instant ->
                            val wall = CalendarTimeRules.wallClock(instant, zone)
                            with(density) { CalendarGridGeometry.y((wall.hour * 60 + wall.minute).toFloat()).dp.toPx() }
                        }
                        offset =
                            CalendarDropScroll.offsetAfter(
                                offset,
                                top = y(proposal.start),
                                bottom = y(proposal.end),
                                height = gridHeight.toFloat(),
                                keepClear = with(density) { (bottomInset + sentenceRoom).toPx() },
                                most = latestMax,
                            )
                    }
                }
            }

            fun begin(position: Offset): Boolean {
                val g = latestGeometry
                if (position.x < g.gutter || position.x > g.gutter + g.pagerWidth) return false
                val (day, minute) = where(position) ?: return false
                val block = hit(position)
                val zone = input.clock.zone
                if (block != null) {
                    when (val decided = latestCallbacks.onLift(block.key, day)) {
                        is CalendarLift.Refuse -> {
                            haptics.performHapticFeedback(HapticFeedbackType.Reject)
                            latestCallbacks.onRefused(decided.reason)
                            scope.launch {
                                shaken = block.key
                                shake.shake()
                                shaken = null
                            }
                            return false
                        }
                        CalendarLift.Lift -> {
                            val entry =
                                latestInput.days[block.day]?.firstOrNull { it.occurrence.key == block.key }
                                    ?: return false
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            val drag =
                                CalendarDrag(block.key, entry.occurrence.start, entry.occurrence.end, day, minute, zone)
                            lift = Lift(block.key, drag, newBlock = false)
                        }
                    }
                } else {
                    if (latestCallbacks.onCreateAt == null) return false
                    val column = pageModel(pager.currentPage).columns.firstOrNull { it.day == day }
                    if (column?.known != CalendarDayKnown.Known) return false
                    val step = CalendarDrag.STEP
                    val snapped =
                        ((minute / step).roundToInt() * step).coerceIn(0, 1440 - step)
                    val start = CalendarTimeRules.instant(day.atStartOfDay().plusMinutes(snapped.toLong()), zone)
                    val end = start.plus(Duration.ofMinutes(newEventMinutes.toLong()))
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    val key = EventKey(NEW_BLOCK, null)
                    lift = Lift(key, CalendarDrag(key, start, end, day, minute, zone), newBlock = true)
                }
                move(position)
                return true
            }

            // The frame loop while something is lifted: the hours scroll near the top and bottom, the page turns at an edge.
            var ticker by remember { mutableStateOf<Job?>(null) }

            fun tick() {
                ticker?.cancel()
                ticker =
                    scope.launch {
                        val g = latestGeometry
                        val auto =
                            CalendarAutoScroll(
                                zone = AUTO_SCROLL_ZONE.value * g.density,
                                most = AUTO_SCROLL_MOST.value * g.density,
                                slop = viewConfiguration.touchSlop,
                                dwellMs = AUTO_SCROLL_DWELL_MS,
                            )

                        fun inZone(): Boolean {
                            val y = finger.y - latestGeometry.top
                            val zone = AUTO_SCROLL_ZONE.value * latestGeometry.density
                            return y < zone || y > gridHeight.toFloat() - zone
                        }
                        while (isActive && lift != null) {
                            // Frames run only while the finger holds an edge: a lifted event held still costs nothing.
                            snapshotFlow { lift == null || edge != 0 || inZone() }.first { it }
                            var heldSince = withFrameNanos { it }
                            val heldEdge = edge
                            auto.reset()
                            while (isActive && lift != null && (edge != 0 || inZone())) {
                                val nanos = withFrameNanos { it }
                                // The rule in the kit: the hours scroll only under a finger resting in the zone.
                                val scroll =
                                    auto.step(
                                        finger.y - latestGeometry.top,
                                        gridHeight.toFloat(),
                                        nanos / 1_000_000,
                                    )
                                if (scroll != 0f) {
                                    offset = (offset + scroll).coerceIn(0f, latestMax)
                                    move(finger)
                                }
                                if (edge != heldEdge) break
                                if (edge != 0 && nanos - heldSince > EDGE_HOLD_MS * 1_000_000) {
                                    heldSince = nanos
                                    pager.animateScrollToPage(pager.currentPage + edge)
                                    move(finger)
                                }
                            }
                        }
                    }
            }

            Row(
                Modifier
                    .fillMaxSize()
                    .testTag(CalendarGridTags.GRID)
                    .pointerInput(view, anchor) {
                        detectTapGestures { position ->
                            hit(position)?.takeIf { it.phase == CalendarGridBlock.Phase.Normal }?.let {
                                latestCallbacks.onOpenEvent(it.key)
                            }
                        }
                    }.pointerInput(view, anchor) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val press = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                            val lifted = begin(press.position)
                            if (lifted) tick()
                            try {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull { it.id == press.id }
                                    change?.consume()
                                    if (change == null || !change.pressed) break
                                    if (lifted) move(change.position)
                                }
                                if (lifted) finish(drop = true)
                            } finally {
                                if (lift != null) finish(drop = false)
                            }
                        }
                    },
            ) {
                Gutter(
                    view = view,
                    metrics = metrics,
                    headerHeight = headerHeight,
                    areaHeight = areaHeight,
                    areaRows = areaRows,
                    firstDay = firstOf(current),
                    format = format,
                    colors = colors,
                    showsWeekNumber = input.showsWeekNumbers,
                    labels = CalendarGutter.labels(input.clock, input.now, showsToday, built.drag),
                    offset = offset,
                    scrollable = scrollable,
                    onGridHeight = { gridHeight = it },
                )
                Box(Modifier.weight(1f).padding(end = END_MARGIN).onSizeChanged { pagerWidth = it.width }) {
                    HorizontalPager(
                        pager,
                        Modifier.fillMaxSize(),
                        beyondViewportPageCount = 1,
                        userScrollEnabled = lift == null,
                    ) { page ->
                        val model = remember(built, page) { pageModel(page) }
                        Column(Modifier.fillMaxSize()) {
                            if (columns > 1) {
                                DayHeaders(
                                    model,
                                    format,
                                    colors,
                                    metrics,
                                    columns,
                                    callbacks.onOpenDay,
                                    callbacks.onOpenEvent,
                                )
                            }
                            AllDayLanes(model, areaHeight, metrics, columns, callbacks.onOpenEvent, callbacks.onRefused)
                            HoursPage(
                                model = model,
                                columns = columns,
                                offset = offset,
                                colors = colors,
                                format = format,
                                metrics = metrics,
                                shaken = shaken,
                                shake = shake.value,
                                onOpenEvent = callbacks.onOpenEvent,
                                modifier = Modifier.scrollable(scrollable, Orientation.Vertical),
                            )
                        }
                    }
                    if (edge != 0) {
                        Box(
                            Modifier
                                .align(if (edge < 0) Alignment.CenterStart else Alignment.CenterEnd)
                                .width(6.dp)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        )
                    }
                }
            }
            // A hairline under the day headers and the all-day area, from the screen's edge across the hour column:
            // the cut through the area's last row reads as "more above", not as a fault.
            if (columns > 1 || areaHeight > 0.dp) {
                HorizontalDivider(
                    Modifier.offset { IntOffset(0, (headerHeight + areaHeight).roundToPx()) }.fillMaxWidth(),
                    thickness = Dp.Hairline,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
        }
    }
}

private const val NEW_BLOCK = "new-block"

/** How far above or below a block a finger still takes it. */
private val HIT_SLOP = 12.dp

/** What the grid measured at the text size in use. */
private class GridMetrics(
    val gutter: Dp,
    val allDayRow: Dp,
    val header: Dp,
    /** An average letter of a narrow block's title, in dp. */
    val letterWidth: Float,
    /** An average letter of a block's title outside Week, in dp. */
    val wideLetterWidth: Float,
    /** The height of a narrow title's letters (its font size), less than its line: what a block one line high shows. */
    val narrowInk: Dp,
    val wideInk: Dp,
    val hourLine: Dp,
    /** A block's title line outside Week. */
    val titleLine: Dp,
)

/** Where the parts of the grid lie, in px, for the finger. */
private class GridPx(
    val gutter: Float,
    val top: Float,
    val pagerWidth: Float,
    val columns: Int,
    val density: Float,
)

/** The hour column: the week number over Week's days, "all-day" beside the area, the hours, now and a moving event's times. */
@Composable
private fun Gutter(
    view: CalendarView,
    metrics: GridMetrics,
    headerHeight: Dp,
    areaHeight: Dp,
    areaRows: Float,
    firstDay: LocalDate,
    format: CalendarFormat,
    colors: CalendarColors,
    showsWeekNumber: Boolean,
    labels: List<CalendarGutterLabel>,
    offset: Float,
    /** The hours' one vertical offset, which a drag on the hour column moves as well. */
    scrollable: ScrollableState,
    onGridHeight: (Int) -> Unit,
) {
    val density = LocalDensity.current
    Column(Modifier.width(metrics.gutter).fillMaxHeight().testTag(CalendarGridTags.GUTTER)) {
        if (headerHeight > 0.dp) {
            Box(Modifier.height(headerHeight).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (view == CalendarView.Week) {
                    Text(
                        stringResource(R.string.calendar_week_number, format.weekNumber(firstDay)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.weekNumber(showsWeekNumber),
                    )
                }
            }
        }
        Box(Modifier.height(areaHeight).fillMaxWidth().clipToBounds(), contentAlignment = Alignment.TopEnd) {
            if (areaRows > 0f) {
                Text(
                    stringResource(R.string.calendar_all_day),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(top = 6.dp, end = 6.dp),
                )
            }
        }
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds()
                .onSizeChanged { onGridHeight(it.height) }
                .scrollable(scrollable, Orientation.Vertical),
        ) {
            for (label in labels) {
                val color =
                    when (label.kind) {
                        CalendarGutterLabel.Kind.Hour -> MaterialTheme.colorScheme.onSurfaceVariant
                        CalendarGutterLabel.Kind.Now -> colors.now
                        CalendarGutterLabel.Kind.Moving -> MaterialTheme.colorScheme.primary
                    }
                val y =
                    with(density) {
                        CalendarGridGeometry.y(label.minute.toFloat()).dp.toPx() - metrics.hourLine.toPx() / 2
                    }
                Text(
                    label.text,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight =
                        if (label.kind == CalendarGutterLabel.Kind.Hour) FontWeight.Normal else FontWeight.SemiBold,
                    color = color,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.End,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(end = 8.dp)
                            .offset { IntOffset(0, (y - offset).roundToInt()) }
                            .testTag(CalendarGridTags.gutter(label.kind)),
                )
            }
            if (labels.any { it.kind == CalendarGutterLabel.Kind.Now }) {
                val minute = labels.first { it.kind == CalendarGutterLabel.Kind.Now }.minute
                val y = with(density) { CalendarGridGeometry.y(minute.toFloat()).dp.toPx() }
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset { IntOffset(3.dp.roundToPx(), (y - offset - 4.dp.toPx()).roundToInt()) }
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(colors.now),
                )
            }
        }
    }
}

/**
 * 3 Days' and Week's day headers, paging with the hours: a tap opens that day in Day, a birthday's cake beside the
 * number the person.
 */
@Composable
private fun DayHeaders(
    page: CalendarGridPage,
    format: CalendarFormat,
    colors: CalendarColors,
    metrics: GridMetrics,
    columns: Int,
    onOpenDay: (LocalDate) -> Unit,
    onOpenBirthday: (EventKey) -> Unit,
) {
    val ink = MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth().height(metrics.header)) {
        for (column in page.columns) {
            val day = column.day
            val circle =
                when {
                    column.isSelected && column.isToday -> colors.now
                    column.isSelected -> ink
                    else -> Color.Transparent
                }
            val number =
                when {
                    column.isSelected -> MaterialTheme.colorScheme.surface
                    column.isToday -> colors.now
                    else -> ink
                }
            val name =
                day.dayOfWeek.getDisplayName(
                    if (columns > 3) DayNameStyle.NARROW_STANDALONE else DayNameStyle.SHORT_STANDALONE,
                    Locale.ENGLISH,
                )
            val open = stringResource(R.string.calendar_grid_open_day, format.dayTitle(day))
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(onClickLabel = open) { onOpenDay(day) }
                    .testTag(CalendarGridTags.header(day)),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                // The cake stands on the day name's line at the column's end, its target that line alone, so every
                // tap on the number opens the day.
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        name,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (column.isToday) colors.now else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    if (column.birthdays.isNotEmpty()) {
                        BirthdayCake(
                            column.birthdays,
                            onOpenBirthday,
                            Modifier.align(Alignment.CenterEnd),
                            target = DpSize(CAKE_TARGET, metrics.header - DAY_CIRCLE - 8.dp),
                        )
                    }
                }
                Box {
                    Box(
                        Modifier.size(DAY_CIRCLE).clip(CircleShape).background(circle),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "${day.dayOfMonth}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight =
                                if (column.isToday ||
                                    column.isSelected
                                ) {
                                    FontWeight.Bold
                                } else {
                                    FontWeight.Normal
                                },
                            color = number,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The page's all-day area: every item a pill in its lane, exactly as wide as the days it covers, [height] high
 * and scrolling the lanes it does not show. A page opens at its first lane.
 */
@Composable
private fun AllDayLanes(
    page: CalendarGridPage,
    height: Dp,
    metrics: GridMetrics,
    columns: Int,
    onOpenEvent: (EventKey) -> Unit,
    onRefused: (String) -> Unit,
) {
    if (height <= 0.dp) return
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(height)
            .clipToBounds()
            .verticalScroll(rememberScrollState())
            .testTag(CalendarGridTags.ALL_DAY),
    ) {
        val columnWidth = maxWidth.value / columns
        Box(Modifier.fillMaxWidth().height(metrics.allDayRow * page.allDayLanes)) {
            for (item in page.allDay) {
                val frame = item.frame(columnWidth, metrics.allDayRow.value, PILL_GAP.value)
                AllDayPill(
                    item,
                    frame,
                    week = columns > 3,
                    letterWidth = metrics.letterWidth,
                    { onOpenEvent(item.key) },
                    onRefused,
                )
            }
        }
    }
}

/**
 * An all-day pill, drawn like a timed block: the calendar's tint over the page, its colour as a leading edge, the
 * words in ink; outlined, striped, Free and struck as blocks are. A long press shakes it and says where an all-day
 * event is moved, since it is not dragged.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AllDayPill(
    item: CalendarAllDayItem,
    frame: CalendarAllDayItem.Frame,
    week: Boolean,
    /** An average letter of Week's title, in dp: Week sets the pill's one line by the blocks' title rule. */
    letterWidth: Float,
    onOpen: () -> Unit,
    onRefused: (String) -> Unit,
) {
    val tint = Color(CalendarColor.argb(item.color))
    val surface = MaterialTheme.colorScheme.surface
    val ink = MaterialTheme.colorScheme.onSurface
    val start = if (item.continuesBefore) 0.dp else 4.dp
    val end = if (item.continuesAfter) 0.dp else 4.dp
    val shape = RoundedCornerShape(topStart = start, bottomStart = start, topEnd = end, bottomEnd = end)
    val pale = item.style == CalendarBlockStyle.Free || item.struck
    val fill =
        when {
            item.style == CalendarBlockStyle.Outlined -> surface
            pale -> tint.copy(alpha = 0.10f).compositeOver(surface)
            else -> tint.copy(alpha = 0.24f).compositeOver(surface)
        }
    val strongEdge = item.style != CalendarBlockStyle.Free && item.style != CalendarBlockStyle.Outlined
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val shake = remember { Animatable(0f) }
    Box(
        Modifier
            .offset(frame.x.dp, frame.y.dp)
            .size(frame.width.dp, frame.height.dp)
            .graphicsLayer { translationX = shake.value * density }
            .clip(shape)
            .background(fill)
            .then(if (item.style == CalendarBlockStyle.Outlined) Modifier.border(1.5.dp, tint, shape) else Modifier)
            .then(
                if (item.style == CalendarBlockStyle.Striped && !item.struck) Modifier.drawStripes(tint) else Modifier,
            ).semantics(mergeDescendants = true) {
                contentDescription = item.spoken
                role = Role.Button
            }.combinedClickable(
                onClick = onOpen,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.Reject)
                    onRefused(CalendarLift.ALL_DAY)
                    scope.launch { shake.shake() }
                },
            ).testTag(CalendarGridTags.pill(item.key)),
        contentAlignment = Alignment.CenterStart,
    ) {
        // A pill continuing from the page before keeps its edge, as the block of a later day does.
        if (strongEdge) {
            Box(
                Modifier
                    .width(BLOCK_EDGE)
                    .fillMaxHeight()
                    .background(if (item.struck) tint.copy(alpha = 0.5f) else tint),
            )
        }
        // The pill's ground is the frame it is given; its words never set its width.
        Row(
            Modifier
                .fillMaxWidth()
                .padding(
                    start = (if (strongEdge) BLOCK_EDGE else 0.dp) + if (week) 3.dp else 6.dp,
                    end = if (week) 3.dp else 8.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Week cuts at the last whole letter that fits, with "…" only where the pill is wide enough for one.
            val textWidth = frame.width - (if (strongEdge) BLOCK_EDGE.value else 0f) - 6f
            val title =
                if (week) {
                    CalendarBlockTitle
                        .setting(
                            item.title,
                            CalendarBlockTitle.lettersPerLine(textWidth, letterWidth),
                            room = 1,
                            ellipsis = textWidth >= CalendarBlockTitle.ELLIPSIS_WIDTH,
                        ).lines
                        .firstOrNull()
                        .orEmpty()
                } else {
                    item.title
                }
            Text(
                title,
                style = if (week) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
                fontWeight = if (item.style == CalendarBlockStyle.Free) FontWeight.Normal else FontWeight.SemiBold,
                color = ink,
                textDecoration = if (item.struck) TextDecoration.LineThrough else null,
                maxLines = 1,
                softWrap = false,
                overflow = if (week) TextOverflow.Clip else TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).graphicsLayer { alpha = if (item.struck) 0.55f else 1f },
            )
            if (item.repeats && !week && frame.width >= 96f) {
                Icon(
                    ImageVector.vectorResource(R.drawable.ic_calendar_repeat),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp).size(14.dp),
                )
            }
        }
    }
}

/** The short side-to-side shake of something that will not move. */
private suspend fun Animatable<Float, AnimationVector1D>.shake() {
    snapTo(0f)
    animateTo(
        0f,
        keyframes {
            durationMillis = 360
            8f at 60
            -8f at 140
            6f at 220
            -4f at 300
        },
    )
}

/** Ink that reads on a solid calendar colour. */
private fun onTint(tint: Color): Color = if (tint.luminance() > 0.55f) Color(0xFF1B1B1F) else Color.White

/** Tentative's stripes over the ground, under the words. */
private fun Modifier.drawStripes(tint: Color): Modifier =
    drawBehind {
        val step = 8.dp.toPx()
        var x = -size.height
        while (x < size.width) {
            drawLine(
                tint.copy(alpha = 0.35f),
                Offset(x, size.height),
                Offset(x + size.height, 0f),
                strokeWidth = 2.dp.toPx(),
            )
            x += step
        }
    }

/** A page's hours: lines, the now line behind the blocks, the blocks, and what is not known said once across its days. */
@Composable
private fun HoursPage(
    model: CalendarGridPage,
    columns: Int,
    offset: Float,
    colors: CalendarColors,
    format: CalendarFormat,
    metrics: GridMetrics,
    shaken: EventKey?,
    shake: Float,
    onOpenEvent: (EventKey) -> Unit,
    modifier: Modifier,
) {
    val lineColor = MaterialTheme.colorScheme.outlineVariant
    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        val columnWidth = maxWidth.value / columns
        Box(
            // The whole day, taller than the page it scrolls in: laid out at its own height, not cut to the page's.
            Modifier
                .fillMaxWidth()
                .wrapContentHeight(Alignment.Top, unbounded = true)
                .height(CalendarGridGeometry.CONTENT_HEIGHT.dp)
                .offset { IntOffset(0, -offset.roundToInt()) },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val hairline = 1.dp.toPx()
                for (hour in 0..24) {
                    val y = CalendarGridGeometry.y(hour * 60f).dp.toPx()
                    drawLine(lineColor, Offset(0f, y), Offset(size.width, y), hairline)
                }
                for (column in 0..columns) {
                    val x = (columnWidth * column).dp.toPx()
                    drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), hairline)
                }
                val now = model.nowMinute
                if (now != null) {
                    val y = CalendarGridGeometry.y(now.toFloat()).dp.toPx()
                    // A hairline across the page joins the dot in the hour column to today's strong line.
                    if (columns > 1) {
                        drawLine(colors.now.copy(alpha = 0.5f), Offset(0f, y), Offset(size.width, y), hairline)
                    }
                    val today = model.columns.indexOfFirst { it.isToday }
                    val x = (columnWidth * today).dp.toPx()
                    // As wide as a block of the column is drawn, so no end of it shows past a block over now.
                    drawLine(colors.now, Offset(x, y), Offset(x + (columnWidth - 1f).dp.toPx(), y), 2.dp.toPx())
                }
            }
            for ((index, column) in model.columns.withIndex()) {
                for (block in column.blocks) {
                    val (x, width) = CalendarGridGeometry.blockSpan(block, columnWidth)
                    val top = CalendarGridGeometry.y(block.startMinute.toFloat())
                    val bottom = CalendarGridGeometry.y(block.endMinute.toFloat())
                    GridBlock(
                        block = block,
                        x = (columnWidth * index + x).dp,
                        y = top.dp,
                        width = (width - 1f).coerceAtLeast(0f).dp,
                        height = (bottom - top - 1f).coerceAtLeast(0f).dp,
                        narrow = columns > 3,
                        metrics = metrics,
                        colors = colors,
                        shake = if (block.key == shaken) shake else 0f,
                        onOpen = { onOpenEvent(block.key) },
                    )
                }
            }
        }
        for (run in model.unknownRuns) {
            val span = (columnWidth * (run.endColumn - run.startColumn + 1)).dp
            UnknownRun(run, format, Modifier.offset((columnWidth * run.startColumn).dp, 24.dp).width(span))
        }
    }
}

/** Days not known, said once across them: loading, not saved on this phone, or failed. Never drawn as free. */
@Composable
private fun UnknownRun(
    run: CalendarUnknownRun,
    format: CalendarFormat,
    modifier: Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier.padding(horizontal = 4.dp),
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (run.known == CalendarDayKnown.Loading) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(
                when (run.known) {
                    CalendarDayKnown.Loading ->
                        stringResource(R.string.calendar_loading_month, format.monthName(run.month))
                    CalendarDayKnown.NotSaved ->
                        stringResource(R.string.calendar_grid_not_saved, format.monthWithYear(run.month, true))
                    else -> stringResource(R.string.calendar_grid_failed, format.monthWithYear(run.month, true))
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * One block: its words at its top, on an opaque ground (the calendar's colour mixed with the surface), so no line
 * runs through them. Solid and striped have the strong left edge, outlined a border, Free is pale without the edge.
 * An event over today keeps its ground and dims its words; a lifted block is solid with its new times; its ghost is
 * the block faded where it was.
 */
@Composable
private fun GridBlock(
    block: CalendarGridBlock,
    x: Dp,
    y: Dp,
    width: Dp,
    height: Dp,
    narrow: Boolean,
    metrics: GridMetrics,
    colors: CalendarColors,
    shake: Float,
    onOpen: () -> Unit,
) {
    val tint = Color(CalendarColor.argb(block.color))
    val surface = MaterialTheme.colorScheme.surface
    val lifted = block.phase == CalendarGridBlock.Phase.Lifted
    val pale = block.style == CalendarBlockStyle.Free || block.struck
    val fill =
        when {
            lifted -> tint
            block.style == CalendarBlockStyle.Outlined -> surface
            pale -> tint.copy(alpha = 0.10f).compositeOver(surface)
            else -> tint.copy(alpha = 0.24f).compositeOver(surface)
        }
    val shape = RoundedCornerShape(4.dp)
    val ink = if (lifted) onTint(tint) else MaterialTheme.colorScheme.onSurface
    val quiet = if (lifted) ink else MaterialTheme.colorScheme.onSurfaceVariant
    val strongEdge =
        !lifted && block.style != CalendarBlockStyle.Free && block.style != CalendarBlockStyle.Outlined
    val newBlockTitle = stringResource(R.string.calendar_grid_new_event)
    val title = block.title.ifEmpty { if (lifted && block.detail == null) newBlockTitle else "" }
    val second =
        when {
            lifted -> block.movingTimes.takeIf { !narrow }
            narrow -> null
            else -> block.detail?.let { detailWords(it, block.queued) }
        }
    val description = if (block.title.isEmpty() && block.detail == null) newBlockTitle else block.spoken
    val titleWeight = if (block.style == CalendarBlockStyle.Free) FontWeight.Normal else FontWeight.SemiBold
    val outlined = block.style == CalendarBlockStyle.Outlined && !lifted
    Box(
        Modifier
            .offset(x, y)
            .size(width, height)
            .graphicsLayer {
                translationX = shake * density
                alpha = if (block.phase == CalendarGridBlock.Phase.Ghost) 0.35f else 1f
            }.then(if (lifted) Modifier.shadow(6.dp, shape) else Modifier)
            .clip(shape)
            .background(fill)
            .then(if (outlined) Modifier.border(1.5.dp, tint, shape) else Modifier)
            .then(if (block.style == CalendarBlockStyle.Striped && !lifted) Modifier.drawStripes(tint) else Modifier)
            .semantics(mergeDescendants = true) {
                contentDescription = description
                role = Role.Button
                if (block.phase == CalendarGridBlock.Phase.Normal) {
                    onClick {
                        onOpen()
                        true
                    }
                }
            }.testTag(if (lifted) CalendarGridTags.LIFTED else CalendarGridTags.block(block.day, block.key)),
    ) {
        if (strongEdge) {
            Box(
                Modifier
                    .width(BLOCK_EDGE)
                    .fillMaxHeight()
                    .background(if (block.struck) tint.copy(alpha = 0.5f) else tint),
            )
        }
        val words = if (block.dimmed || block.struck) 0.55f else 1f
        val inner = width.value - (if (strongEdge) BLOCK_EDGE.value + 3f else 4f) - 3f
        val lineHeight = if (narrow) metrics.hourLine else metrics.titleLine
        // Only lines whose whole height is inside the block are drawn. A block too short for a line and its room
        // centres that one line; one as high as the letters alone (a quarter hour) still shows them, centred, since
        // the line's own room above and below its letters is what does not fit.
        val whole = CalendarBlockTitle.linesThatFit(height.value, lineHeight.value)
        val inkOnly = whole == 0 && height >= (if (narrow) metrics.narrowInk else metrics.wideInk)
        val fitting = if (inkOnly) 1 else whole
        val top =
            if (inkOnly) (height - lineHeight) / 2 else CalendarBlockTitle.topPadding(height.value, lineHeight.value).dp
        // A lifted block keeps a line for the times it would move to.
        val timesKept = lifted && second != null && fitting >= 2
        val setting =
            CalendarBlockTitle.setting(
                title,
                CalendarBlockTitle.lettersPerLine(inner, if (narrow) metrics.letterWidth else metrics.wideLetterWidth),
                room = if (timesKept) fitting - 1 else fitting,
                ellipsis = inner >= CalendarBlockTitle.ELLIPSIS_WIDTH,
            )
        // Otherwise the second line only under a title drawn whole, in a block wide enough for it, where it fits whole.
        val showsSecond =
            timesKept ||
                second != null &&
                inner >= CalendarBlockTitle.ELLIPSIS_WIDTH &&
                setting.isWhole &&
                top + lineHeight * setting.lines.size + metrics.hourLine <= height
        Column(
            Modifier
                .padding(start = if (strongEdge) BLOCK_EDGE + 3.dp else 4.dp, end = 3.dp)
                .offset(y = top)
                .graphicsLayer { alpha = words },
        ) {
            for (line in setting.lines) {
                // One line each, as the rule set it, never widening the block.
                Text(
                    line,
                    style = if (narrow) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
                    fontWeight = titleWeight,
                    color = ink,
                    textDecoration = if (block.struck) TextDecoration.LineThrough else null,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                )
            }
            if (second != null && showsSecond) {
                Text(
                    second,
                    style = MaterialTheme.typography.labelSmall,
                    color = quiet,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** A block's second line, in the List's words. */
@Composable
private fun detailWords(
    detail: EventDetail,
    queued: QueueMark?,
): String? =
    when (queued) {
        QueueMark.Waiting -> stringResource(R.string.calendar_waiting)
        is QueueMark.Refused -> stringResource(R.string.calendar_refused, queued.reason)
        null ->
            when (detail) {
                is EventDetail.CancelledBy ->
                    detail.name?.let { stringResource(R.string.calendar_cancelled_by, it) }
                        ?: stringResource(R.string.calendar_cancelled)
                is EventDetail.InvitedBy -> stringResource(R.string.calendar_invited_you, detail.name)
                EventDetail.VideoCall -> stringResource(R.string.calendar_video_call)
                is EventDetail.Place -> detail.text
                EventDetail.Free -> stringResource(R.string.calendar_free)
                is EventDetail.Birthday -> detail.age ?: stringResource(R.string.calendar_birthday)
                EventDetail.None -> null
            }
    }
