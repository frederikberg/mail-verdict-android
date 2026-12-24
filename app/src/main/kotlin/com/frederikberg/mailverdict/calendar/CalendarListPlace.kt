package com.frederikberg.mailverdict.calendar

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import com.frederikberg.mailverdict.kit.calendar.CalendarRow
import com.frederikberg.mailverdict.kit.calendar.CalendarViewport
import com.frederikberg.mailverdict.kit.calendar.CalendarWindow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.YearMonth

/** The day a row belongs to; null for a row that stands for no one day. */
fun CalendarRow.day(today: LocalDate): LocalDate? =
    when (this) {
        is CalendarRow.DayTitle -> day
        is CalendarRow.Event -> day
        is CalendarRow.FreeDay -> day
        is CalendarRow.NowLine -> today
        else -> null
    }

/** The month a row belongs to; null for a row of no month (the List's edges). */
fun CalendarRow.month(today: LocalDate): YearMonth? =
    day(today)?.let(YearMonth::from)
        ?: when (this) {
            is CalendarRow.MonthTitle -> month
            is CalendarRow.Truncated -> month
            is CalendarRow.MonthUnknown -> month
            CalendarRow.Syncing -> YearMonth.from(today)
            else -> null
        }

/**
 * Where a jump to [day] lands: its title once it is listed. Until then the row standing for its month,
 * or the next day listed, is a stop on the way ([resolved] false): the chosen day joins the List as
 * soon as the store has taken the choice, or when its month arrives.
 */
data class JumpTarget(
    val index: Int,
    val resolved: Boolean,
)

fun jumpTarget(
    rows: List<CalendarRow>,
    day: LocalDate,
): JumpTarget? {
    val title = rows.indexOfFirst { it is CalendarRow.DayTitle && it.day == day }
    if (title >= 0) return JumpTarget(title, resolved = true)
    val month = rows.indexOfFirst { it is CalendarRow.MonthUnknown && day in it }
    if (month >= 0) return JumpTarget(month, resolved = false)
    val after =
        rows.indexOfFirst { row ->
            row.day(day)?.let { it > day } == true ||
                row is CalendarRow.Edge &&
                !row.atStart
        }
    return if (after >= 0) JumpTarget(after, resolved = false) else null
}

/**
 * The row a jump to [day] puts at the top, given its listed title at [index]: in a month the server could
 * not finish, the month's name and the line that says so, as long as the day still lands in the upper half
 * of a [viewportPx] screen, so a day opened there is not read as free without the line saying it may not be.
 */
fun landing(
    rows: List<CalendarRow>,
    day: LocalDate,
    index: Int,
    heightPx: (CalendarRow) -> Int,
    viewportPx: Int,
): Int {
    val month = YearMonth.from(day)
    if (rows.none { it is CalendarRow.Truncated && it.month == month }) return index
    val title = rows.indexOfFirst { it is CalendarRow.MonthTitle && it.month == month }
    if (title !in 0 until index) return index
    return if ((title until index).sumOf { heightPx(rows[it]) } <= viewportPx / 2) title else index
}

/**
 * The row a reveal of the event at [index], on [day], puts at the top: the day's heading, when the heading and
 * every row down to the event's end fit a [viewportPx] List together, else the event itself.
 */
fun revealLanding(
    rows: List<CalendarRow>,
    index: Int,
    day: LocalDate,
    heightPx: (CalendarRow) -> Int,
    viewportPx: Int,
): Int {
    val title = (index downTo 0).firstOrNull { rows[it] is CalendarRow.DayTitle && rows[it].day(day) == day }
    if (title == null) return index
    return if ((title..index).sumOf { heightPx(rows[it]) } <= viewportPx) title else index
}

/**
 * The List's viewport, one per window: a re-centred List starts where its jump puts it. The first
 * visit opens at the saved place, by the identity of the row that was at the top, else at [day].
 */
@Composable
fun rememberCalendarListState(
    window: CalendarWindow,
    rows: List<CalendarRow>,
    saved: CalendarViewport?,
    day: LocalDate,
): LazyListState =
    remember(window) {
        val index = saved?.let { anchor -> rows.indexOfFirst { it.key == anchor.rowKey } } ?: -1
        if (saved != null && index >= 0) {
            LazyListState(index, saved.offsetPx)
        } else {
            LazyListState(jumpTarget(rows, day)?.index ?: 0)
        }
    }

/**
 * Keeps the reader's place while rows change around them. Rows are keyed, so the list itself keeps the
 * row at the top of the viewport where it was when rows land above it. What it cannot do is hold a row
 * that is gone, the usual case being the reader resting on a month's "Loading" row as its days arrive:
 * then the first row still on screen that survives the change is held at the pixel it had, worked out
 * from the rows' known heights, in the frame the change is drawn.
 *
 * A pending jump wins: once its day is listed the List goes there in one write, and the jump stays pending
 * until a layout has applied it, so rows landing in between cannot move what it points at.
 */
@Composable
fun HoldPlace(
    listState: LazyListState,
    rows: List<CalendarRow>,
    heightPx: (CalendarRow) -> Int,
    jumpTo: LocalDate?,
    onJumped: () -> Unit,
) {
    val holder = remember(listState) { KeysHolder() }
    val keys = rows.map { it.key }
    if (keys != holder.previous) {
        val previous = holder.previous
        holder.previous = keys
        if (jumpTo != null) {
            // A jump waiting for these rows goes where it points in the frame they are first drawn, so the List
            // never shows another day's rows at the jump's old index in between.
            val target = jumpTarget(rows, jumpTo)
            if (target != null) {
                val viewport = Snapshot.withoutReadObservation { listState.layoutInfo }
                val height = viewport.viewportSize.height - viewport.afterContentPadding
                val index =
                    if (target.resolved && height > 0) {
                        landing(rows, jumpTo, target.index, heightPx, height)
                    } else {
                        target.index
                    }
                SideEffect { listState.requestScrollToItem(index) }
            }
        } else if (previous.isNotEmpty()) {
            // Composition runs before this change is laid out, so the place read here is the one the reader had.
            val position = Snapshot.withoutReadObservation { heldPosition(listState, rows, keys, heightPx) }
            if (position != null) SideEffect { listState.requestScrollToItem(position.first, position.second) }
        }
    }
    val jumped by rememberUpdatedState(onJumped)
    LaunchedEffect(listState, jumpTo, keys) {
        val day = jumpTo ?: return@LaunchedEffect
        val target = jumpTarget(rows, day) ?: return@LaunchedEffect
        if (target.resolved) {
            val viewport = snapshotFlow { listState.layoutInfo }.first { it.viewportSize.height > 0 }
            listState.requestScrollToItem(
                landing(rows, day, target.index, heightPx, viewport.viewportSize.height - viewport.afterContentPadding),
            )
        } else {
            listState.requestScrollToItem(target.index)
        }
        if (target.resolved) {
            // The request is an index, applied by the next layout. Rows changing before then move the day to
            // another index and restart this effect, so the jump is over only once a layout has applied it.
            snapshotFlow { listState.layoutInfo }.drop(1).first()
            jumped()
        }
    }
    // A gesture of the reader's own ends any jump still waiting for its month.
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.filter { it }.collect { jumped() }
    }
}

private class KeysHolder {
    var previous: List<String> = emptyList()
}

/**
 * Where to put the list so the first visible row that survives into [keys] stays at the pixel it is
 * at, or null when the row at the top keeps its index. The list's own hold by key looks for the row only
 * near its old index, so a range of months landing above (hundreds of rows) would leave the List on
 * whatever row now has that index: the row at the top is found here by its key, wherever it went.
 */
internal fun heldPosition(
    listState: LazyListState,
    rows: List<CalendarRow>,
    keys: List<String>,
    heightPx: (CalendarRow) -> Int,
): Pair<Int, Int>? {
    val visible = listState.layoutInfo.visibleItemsInfo
    if (visible.isEmpty()) return null
    val indexOf = keys.withIndex().associate { (index, key) -> key to index }
    val first = visible.first()
    indexOf[first.key]?.let { index -> return if (index == first.index) null else index to -first.offset }
    val anchor = visible.firstOrNull { it.key in indexOf } ?: return null
    var index = indexOf.getValue(anchor.key as String)
    var top = anchor.offset
    while (top > 0 && index > 0) {
        index--
        top -= heightPx(rows[index])
    }
    return if (top > 0) 0 to 0 else index to -top
}

/** Moves the selected day only while the reader's own finger, or the fling it started, moves the List. */
@Composable
fun FollowFinger(
    listState: LazyListState,
    rows: List<CalendarRow>,
    today: LocalDate,
    onDay: (LocalDate) -> Unit,
) {
    val current by rememberUpdatedState(rows)
    val report by rememberUpdatedState(onDay)
    LaunchedEffect(listState) {
        snapshotFlow {
            if (!listState.isScrollInProgress) return@snapshotFlow null
            val info = listState.layoutInfo
            // The row the reader is reading: the first one still showing more than a sliver.
            info.visibleItemsInfo
                .firstOrNull { it.offset + it.size > info.viewportStartOffset + it.size / 3 }
                ?.let { item -> current.getOrNull(item.index)?.takeIf { it.key == item.key }?.day(today) }
        }.filterNotNull().distinctUntilChanged().collect { report(it) }
    }
}

/** Asks for a month the reader is coming near, two screens before they reach it. */
@Composable
fun ReadAhead(
    listState: LazyListState,
    rows: List<CalendarRow>,
    onNeed: (YearMonth) -> Unit,
) {
    val current = rememberUpdatedState(rows)
    val need by rememberUpdatedState(onNeed)
    LaunchedEffect(listState) {
        snapshotFlow {
            val visible = listState.layoutInfo.visibleItemsInfo
            val first = visible.firstOrNull()?.index ?: return@snapshotFlow emptySet()
            val last = visible.last().index
            val reach = maxOf(visible.size, 1) * 2
            val all = current.value
            (maxOf(0, first - reach)..minOf(all.lastIndex, last + reach))
                .mapNotNull {
                    (all[it] as? CalendarRow.MonthUnknown)
                        ?.takeIf { row ->
                            row.reason ==
                                CalendarRow.MonthUnknown.Reason.Loading
                        }?.month
                }.toSet()
        }.distinctUntilChanged().collect { months -> months.forEach(need) }
    }
}

/** Tells the store where the List rests, for the next visit. */
@Composable
fun ReportPlace(
    listState: LazyListState,
    onViewport: (CalendarViewport?) -> Unit,
) {
    val report by rememberUpdatedState(onViewport)
    LaunchedEffect(listState) {
        snapshotFlow {
            listState.layoutInfo.visibleItemsInfo
                .firstOrNull()
                ?.let { (it.key as? String)?.let { key -> CalendarViewport(key, -it.offset) } }
        }.distinctUntilChanged().collect { report(it) }
    }
}
