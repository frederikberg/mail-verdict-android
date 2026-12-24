package com.frederikberg.mailverdict.calendar

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.kit.calendar.CalendarBlockStyle
import com.frederikberg.mailverdict.kit.calendar.CalendarColor
import com.frederikberg.mailverdict.kit.calendar.CalendarGridInput
import com.frederikberg.mailverdict.kit.calendar.CalendarMonthBuilder
import com.frederikberg.mailverdict.kit.calendar.CalendarMonthDay
import com.frederikberg.mailverdict.kit.calendar.CalendarMonthIndex
import com.frederikberg.mailverdict.kit.calendar.CalendarMonthItem
import com.frederikberg.mailverdict.kit.calendar.CalendarMonthWeek
import java.time.LocalDate
import java.time.YearMonth

object CalendarMonthTags {
    const val MONTH = "calendar-month"

    fun day(day: LocalDate) = "calendar-month-day:$day"

    fun week(start: LocalDate) = "calendar-month-week:$start"
}

/** What the month view asks for. */
class CalendarMonthCallbacks(
    /** A day tapped: it opens in List or Day, whichever was used last. */
    val onOpenDay: (LocalDate) -> Unit,
    /** A long press on a day: the quick sheet for it. Null: nothing. */
    val onCreateDay: ((LocalDate) -> Unit)?,
    val onNeedMonths: (Set<YearMonth>) -> Unit,
    /** The month the view names, as the title says it. */
    val onMonthInView: (YearMonth) -> Unit,
    val onTodayShown: (Boolean) -> Unit,
)

private val MONTH_WEEK_COLUMN = 40.dp
private val CHIP_GAP = 2.dp

/**
 * The month view: one row per week, every row the same height, measured once from its parts at the text size in
 * use, over a fixed range of weeks two hundred years wide, so nothing is ever inserted above the reader. Four titles
 * a day, then "+N"; an event over more than one day is a filled bar across its days, one that stays on one day (a
 * single all-day day too) a tinted chip on that day. A scroll comes to rest on a row's edge. The month named is the selected day's until the
 * reader's own finger moves the view, then the month most of the row a third down belongs to.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CalendarMonthView(
    input: CalendarGridInput,
    format: CalendarFormat,
    colors: CalendarColors,
    /** A change brings today's week into view: Today. */
    toToday: Int,
    bottomInset: Dp,
    callbacks: CalendarMonthCallbacks,
    modifier: Modifier = Modifier,
) {
    val firstDayOfWeek = format.firstDayOfWeek
    val index = remember(firstDayOfWeek) { CalendarMonthIndex.around(input.selectedDay, firstDayOfWeek) }
    val selectedWeek = index.week(input.selectedDay)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = maxOf(selectedWeek - 1, 0))
    // The month of the day opened, or jumped to, until the reader's own finger moves the view.
    var held by rememberSaveable(stateSaver = YearMonthSaver) {
        mutableStateOf<YearMonth?>(YearMonth.from(input.selectedDay))
    }
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { if (it is DragInteraction.Start) held = null }
    }
    val latestState by rememberUpdatedState(listState)
    LaunchedEffect(input.selectedDay, toToday) {
        held = YearMonth.from(input.selectedDay)
        val visible = latestState.layoutInfo.visibleItemsInfo.map { it.index }
        if (selectedWeek !in visible.dropLast(1)) latestState.scrollToItem(maxOf(selectedWeek - 1, 0))
    }
    val today = input.today
    // A short window (a phone on its side) shows two lanes a week, so three weeks stay in sight.
    val lanes =
        if (LocalConfiguration.current.screenHeightDp < SHORT_WINDOW_DP) SHORT_WINDOW_LANES else CalendarMonthWeek.LANES
    CappedFontScale {
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer()
        val typography = MaterialTheme.typography
        val rowMetrics =
            remember(density, typography, lanes) {
                with(density) {
                    val number =
                        measurer
                            .measure("28", typography.labelLarge)
                            .size.height
                            .toDp() + 10.dp
                    val chip =
                        measurer
                            .measure("Ag", typography.labelSmall)
                            .size.height
                            .toDp() + 2.dp
                    val more =
                        measurer
                            .measure("+3", typography.labelSmall)
                            .size.height
                            .toDp()
                    MonthRowMetrics(
                        number = number,
                        chip = chip,
                        lanes = lanes,
                        height = number + (chip + CHIP_GAP) * lanes + more + 6.dp,
                    )
                }
            }
        val monthInView by remember(index) {
            derivedStateOf {
                val info = listState.layoutInfo
                val rows = info.visibleItemsInfo.count { it.offset + it.size / 2 < info.viewportEndOffset }
                CalendarMonthBuilder.monthInView(listState.firstVisibleItemIndex, rows, held, index)
            }
        }
        LaunchedEffect(monthInView) { callbacks.onMonthInView(monthInView) }
        val todayWeek = index.week(today)
        val todayShown by remember(index, todayWeek) {
            derivedStateOf { listState.layoutInfo.visibleItemsInfo.any { it.index == todayWeek } }
        }
        LaunchedEffect(todayShown) { callbacks.onTodayShown(todayShown) }
        LaunchedEffect(listState, index) {
            snapshotFlow { listState.firstVisibleItemIndex }.collect { first ->
                val from = maxOf(first - 8, 0)
                callbacks.onNeedMonths(CalendarMonthBuilder.months(from..minOf(first + 14, index.weekCount - 1), index))
            }
        }
        Column(modifier.fillMaxSize().testTag(CalendarMonthTags.MONTH)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Spacer(Modifier.width(MONTH_WEEK_COLUMN))
                for ((_, letter) in format.weekdayLetters()) {
                    Text(
                        letter,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            LazyColumn(
                state = listState,
                flingBehavior = rememberSnapFlingBehavior(listState),
                contentPadding = PaddingValues(bottom = bottomInset),
                modifier = Modifier.weight(1f),
            ) {
                items(index.weekCount, key = { it }) { week ->
                    val focus = monthInView
                    val model =
                        remember(input, week, focus, lanes) {
                            CalendarMonthBuilder.week(week, index, focus, input, lanes)
                        }
                    WeekRow(model, rowMetrics, format, colors, input.showsWeekNumbers, callbacks)
                }
            }
        }
    }
}

private val YearMonthSaver =
    androidx.compose.runtime.saveable.Saver<YearMonth?, String>(
        save = { it?.toString() ?: "" },
        restore = { it.takeIf(String::isNotEmpty)?.let(YearMonth::parse) },
    )

private const val SHORT_WINDOW_LANES = 2

private class MonthRowMetrics(
    val number: Dp,
    val chip: Dp,
    val height: Dp,
    /** Event lanes a week shows: fewer in a short window, so three weeks stay in sight; the rest is "+n". */
    val lanes: Int,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WeekRow(
    week: CalendarMonthWeek,
    metrics: MonthRowMetrics,
    format: CalendarFormat,
    colors: CalendarColors,
    showsWeekNumber: Boolean,
    callbacks: CalendarMonthCallbacks,
) {
    Column(Modifier.fillMaxWidth().height(metrics.height).testTag(CalendarMonthTags.week(week.start))) {
        Row(Modifier.fillMaxWidth().weight(1f)) {
            Text(
                "${format.weekNumber(week.start)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(MONTH_WEEK_COLUMN).padding(top = 6.dp).weekNumber(showsWeekNumber),
            )
            Box(Modifier.weight(1f).fillMaxHeight().clipToBounds()) {
                Row(Modifier.fillMaxSize()) {
                    for (day in week.days) {
                        DayCell(day, metrics, format, colors, callbacks, Modifier.weight(1f))
                    }
                }
                WeekItems(week, metrics)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DayCell(
    day: CalendarMonthDay,
    metrics: MonthRowMetrics,
    format: CalendarFormat,
    colors: CalendarColors,
    callbacks: CalendarMonthCallbacks,
    modifier: Modifier,
) {
    val ink = MaterialTheme.colorScheme.onSurface
    val circle =
        when {
            day.isSelected && day.isToday -> colors.now
            day.isSelected -> ink
            else -> Color.Transparent
        }
    val number =
        when {
            day.isSelected -> MaterialTheme.colorScheme.surface
            day.isToday -> colors.now
            day.isOtherMonth -> MaterialTheme.colorScheme.outline
            else -> ink
        }
    val words =
        listOfNotNull(
            format.dayTitle(day.day),
            if (day.isToday) stringResource(R.string.calendar_today).lowercase() else null,
            when {
                day.isNotKnown -> stringResource(R.string.calendar_month_not_known)
                day.count == 0 -> stringResource(R.string.calendar_month_nothing)
                else -> pluralStringResource(R.plurals.calendar_month_events, day.count, day.count)
            },
        ).joinToString(", ")
    val create = callbacks.onCreateDay
    Box(
        modifier
            .fillMaxHeight()
            .combinedClickable(
                onLongClick = create?.let { { it(day.day) } },
                onClick = { callbacks.onOpenDay(day.day) },
            ).semantics(mergeDescendants = true) { contentDescription = words }
            .testTag(CalendarMonthTags.day(day.day)),
    ) {
        // A circle round a day's number; a capsule round "1 Jan".
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .padding(top = 3.dp)
                .height(metrics.number - 6.dp)
                .widthIn(min = metrics.number - 6.dp)
                .clip(RoundedCornerShape(50))
                .background(circle)
                .padding(horizontal = if (day.day.dayOfMonth == 1) 4.dp else 0.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                format.monthDayNumber(day.day),
                maxLines = 1,
                softWrap = false,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (day.isToday || day.isSelected) FontWeight.Bold else FontWeight.Normal,
                color = number,
            )
        }
        if (day.isNotKnown) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = metrics.number + 4.dp)
                    .size(5.dp)
                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
            )
        }
        if (day.more > 0) {
            Text(
                stringResource(R.string.calendar_month_more, day.more),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier =
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(
                            start = 4.dp,
                            top = metrics.number + (metrics.chip + CHIP_GAP) * metrics.lanes,
                        ),
            )
        }
    }
}

/** The week's bars and chips, each in its lane across the days it covers; the day under them takes the tap. */
@Composable
private fun WeekItems(
    week: CalendarMonthWeek,
    metrics: MonthRowMetrics,
) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val columnWidth = maxWidth / 7
        for (item in week.items) {
            MonthChip(
                item,
                Modifier
                    .offset(
                        columnWidth * item.startColumn + 1.dp,
                        metrics.number + (metrics.chip + CHIP_GAP) * item.lane,
                    ).width(columnWidth * (item.endColumn - item.startColumn + 1) - 2.dp)
                    .height(metrics.chip),
            )
        }
    }
}

@Composable
private fun MonthChip(
    item: CalendarMonthItem,
    modifier: Modifier,
) {
    val tint = Color(CalendarColor.argb(item.color))
    val surface = MaterialTheme.colorScheme.surface
    val start = if (item.continuesBefore) 0.dp else 4.dp
    val end = if (item.continuesAfter) 0.dp else 4.dp
    val shape = RoundedCornerShape(topStart = start, bottomStart = start, topEnd = end, bottomEnd = end)
    val solid = item.filled && item.style == CalendarBlockStyle.Solid && !item.struck
    val fill =
        when {
            solid -> tint
            item.style == CalendarBlockStyle.Outlined -> surface
            item.style == CalendarBlockStyle.Free || item.struck -> tint.copy(alpha = 0.10f).compositeOver(surface)
            else -> tint.copy(alpha = 0.20f).compositeOver(surface)
        }
    val ink =
        when {
            solid -> if (tint.luminance() > 0.55f) Color(0xFF1B1B1F) else Color.White
            else -> MaterialTheme.colorScheme.onSurface
        }
    Box(
        modifier
            .clip(shape)
            .background(fill)
            .then(if (item.style == CalendarBlockStyle.Outlined) Modifier.border(1.dp, tint, shape) else Modifier),
        contentAlignment = Alignment.CenterStart,
    ) {
        // Clipped at the chip's end without an ellipsis: in a chip this narrow a letter says more than "…".
        Text(
            item.title,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (item.style == CalendarBlockStyle.Free) FontWeight.Normal else FontWeight.Medium,
            color = ink.copy(alpha = if (item.struck) 0.55f else 1f),
            textDecoration = if (item.struck) TextDecoration.LineThrough else null,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            modifier = Modifier.padding(horizontal = 3.dp),
        )
    }
}
