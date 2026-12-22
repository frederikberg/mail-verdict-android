package com.frederikberg.mailverdict.calendar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.kit.calendar.CalendarColor
import com.frederikberg.mailverdict.kit.calendar.CalendarDayEntry
import com.frederikberg.mailverdict.kit.calendar.CalendarRelativeText
import com.frederikberg.mailverdict.kit.calendar.CalendarRow
import com.frederikberg.mailverdict.kit.calendar.EventDetail
import com.frederikberg.mailverdict.kit.calendar.EventLook
import com.frederikberg.mailverdict.kit.calendar.EventPill
import com.frederikberg.mailverdict.kit.calendar.QueueMark
import com.frederikberg.mailverdict.kit.calendar.TodayMarks
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

/**
 * The height of every kind of List row, from the type metrics and the font scale, so a row's place is
 * arithmetic: nothing above the reader is measured late, and a range landing above them is inserted
 * at a height known before it is laid out. Every row draws inside its slot and clips to it.
 *
 * [timeColumn] is as wide as the widest time this phone writes at this text size, so no time is ever
 * cut or shrunk. Where that column, or a pill beside the title, would take too much of the width (large
 * text, a 12-hour clock), the rows are [stacked]: the times go on a line of their own above the title,
 * and a row's pill on a line of its own under it, which only a row with a pill has.
 */
data class CalendarRowMetrics(
    val event: Dp,
    val dayTitle: Dp,
    val monthTitle: Dp,
    val nowLine: Dp,
    val freeDay: Dp,
    val unknownMonth: Dp,
    val edge: Dp,
    val syncing: Dp,
    val timeColumn: Dp,
    val stacked: Boolean,
    /** The height a pill takes on its own line in a stacked row. */
    val pillLine: Dp,
) {
    fun heightOf(row: CalendarRow): Dp =
        when (row) {
            is CalendarRow.Event -> if (stacked && row.showsPill) event + pillLine else event
            is CalendarRow.DayTitle -> dayTitle
            is CalendarRow.MonthTitle -> monthTitle
            is CalendarRow.NowLine -> nowLine
            is CalendarRow.FreeDay -> freeDay
            is CalendarRow.MonthUnknown -> unknownMonth
            is CalendarRow.Edge -> edge
            CalendarRow.Syncing -> syncing
        }

    /** Whether [this] row draws its pill: a queued event has none. */
    private val CalendarRow.Event.showsPill: Boolean get() = pill != null && queued == null

    /** Where a row's title starts: after the time column and the colour bar, or after the bar alone. */
    val textStart: Dp get() = EDGE + (if (stacked) 0.dp else timeColumn + GAP) + BAR + GAP

    companion object {
        val PLACEHOLDER = 52.dp
        const val PLACEHOLDERS = 3
        const val SYNC_PLACEHOLDERS = 4
        val EDGE = 16.dp
        val GAP = 12.dp
        val BAR = 4.dp
    }
}

@Composable
fun rememberCalendarRowMetrics(format: CalendarFormat): CalendarRowMetrics {
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val allDay = stringResource(R.string.calendar_all_day)
    val until = stringResource(R.string.calendar_until)
    val dayOf = stringResource(R.string.calendar_day_of, 3, 3)
    // The widest pill a row can carry, as the kit words it.
    val longestPill =
        listOfNotNull(
            CalendarRelativeText.pill(TodayMarks.Mark.Running(59)),
            CalendarRelativeText.pill(TodayMarks.Mark.Next(59)),
            stringResource(R.string.calendar_pill_answer),
        ).maxBy { it.length }
    return remember(typography, density, format, screenWidth, allDay, until, dayOf, longestPill) {
        // Measured as a Text lays the line out, which at large sizes is not the line height scaled linearly.
        fun TextStyle.line(): Dp =
            with(density) {
                measurer
                    .measure("Hg", this@line)
                    .size.height
                    .toDp()
            }

        fun TextStyle.widest(texts: List<String>): Dp =
            with(density) { texts.maxOf { measurer.measure(it, this@widest, softWrap = false).size.width }.toDp() }
        val today = LocalDate.of(2026, 12, 23)
        val times =
            listOf(0, 8, 10, 12, 20, 22, 23).flatMap { hour ->
                listOf(0, 38, 59).map { minute -> today.atTime(LocalTime.of(hour, minute)) }
            }
        val starts = times.map { format.wallTime(it) } + allDay + until
        val ends =
            DayOfWeek.entries.flatMap { weekday ->
                times.map { format.wallWeekdayTime(weekday, it.toLocalTime()) }
            } + dayOf
        val timeColumn =
            maxOf(
                typography.labelLarge.copy(fontWeight = FontWeight.SemiBold).widest(starts),
                typography.bodySmall.widest(ends),
            ) + 1.dp
        val pillStyle = typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
        val pill = pillStyle.widest(listOf(longestPill)) + PILL_PADDING * 2
        val titleWidth =
            screenWidth - CalendarRowMetrics.EDGE * 2 - timeColumn - CalendarRowMetrics.GAP * 2 - CalendarRowMetrics.BAR
        val stacked = timeColumn > screenWidth * 0.28f || pill > titleWidth * 0.5f
        val pillLine = pillStyle.line() + PILL_PADDING_VERTICAL * 2
        val title = maxOf(typography.titleMedium.line(), pillLine)
        val detail = typography.bodyMedium.line()
        CalendarRowMetrics(
            event =
                if (stacked) {
                    typography.labelLarge.line() + 2.dp + typography.titleMedium.line() + 2.dp + detail + 20.dp
                } else {
                    maxOf(title + detail + 2.dp, typography.labelLarge.line() + typography.bodySmall.line()) + 20.dp
                },
            dayTitle = typography.titleSmall.line() * (if (stacked) 2 else 1) + 22.dp,
            monthTitle = typography.titleMedium.line() + 24.dp,
            nowLine = typography.labelSmall.line() + 6.dp,
            freeDay = detail + 16.dp,
            unknownMonth =
                maxOf(
                    detail + 16.dp + CalendarRowMetrics.PLACEHOLDER * CalendarRowMetrics.PLACEHOLDERS,
                    typography.titleSmall.line() * 3 + detail * 4 + 24.dp,
                ),
            edge = typography.bodySmall.line() * 4 + 40.dp,
            syncing = CalendarRowMetrics.PLACEHOLDER * CalendarRowMetrics.SYNC_PLACEHOLDERS + 8.dp,
            timeColumn = timeColumn,
            stacked = stacked,
            pillLine = pillLine + 4.dp,
        )
    }
}

private val PILL_PADDING = 10.dp
private val PILL_PADDING_VERTICAL = 4.dp

/** What the rows need beyond the row itself. */
class CalendarRowContext(
    val today: LocalDate,
    val center: LocalDate,
    val format: CalendarFormat,
    val colors: CalendarColors,
    val metrics: CalendarRowMetrics,
    val onOpenEvent: ((CalendarRow.Event) -> Unit)?,
    val onRetryMonth: (YearMonth) -> Unit,
)

@Composable
fun CalendarListRow(
    row: CalendarRow,
    context: CalendarRowContext,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(context.metrics.heightOf(row))
            .clipToBounds()
            .testTag(CalendarTags.row(row.key)),
    ) {
        when (row) {
            is CalendarRow.Event -> EventRow(row, context)
            is CalendarRow.DayTitle -> DayTitleRow(row, context)
            is CalendarRow.MonthTitle -> MonthTitleRow(row, context)
            is CalendarRow.NowLine -> NowLineRow(row, context)
            is CalendarRow.FreeDay -> FreeDayRow(row, context)
            is CalendarRow.MonthUnknown -> MonthUnknownRow(row, context)
            is CalendarRow.Edge -> EdgeRow(row, context)
            CalendarRow.Syncing ->
                Placeholders(CalendarRowMetrics.SYNC_PLACEHOLDERS, context.metrics, Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun EventRow(
    row: CalendarRow.Event,
    context: CalendarRowContext,
) {
    val look = row.look
    val color = Color(CalendarColor.argb(row.color))
    val (top, bottom) = context.format.timeLines(row.entry)
    val dimmed = row.finished || row.queued == QueueMark.Waiting
    val open = context.onOpenEvent
    val metrics = context.metrics
    Row(
        Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .then(if (open != null) Modifier.clickable { open(row) } else Modifier)
            .alpha(if (dimmed || look.struck) 0.55f else 1f)
            .padding(horizontal = CalendarRowMetrics.EDGE, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!metrics.stacked) {
            Column(Modifier.width(metrics.timeColumn), horizontalAlignment = Alignment.End) {
                Text(
                    top,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                )
                if (bottom != null) {
                    Text(
                        bottom,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            Spacer(Modifier.width(CalendarRowMetrics.GAP))
        }
        EventBar(look, color, Modifier.fillMaxHeight())
        Spacer(Modifier.width(CalendarRowMetrics.GAP))
        Column(Modifier.weight(1f)) {
            if (metrics.stacked) {
                Marks(row, context, pill = false) {
                    Text(
                        timeSpan(row.entry, top, bottom),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = it,
                    )
                }
                Spacer(Modifier.height(2.dp))
                Title(row)
            } else {
                Marks(row, context, pill = true) { Title(row, it) }
            }
            Spacer(Modifier.height(2.dp))
            DetailLine(row, context)
            val pill = row.pill
            if (metrics.stacked && pill != null && row.queued == null) {
                Spacer(Modifier.height(4.dp))
                Pill(pill, context.colors)
            }
        }
    }
}

/**
 * One line of the row with the repeat symbol, and the [pill] if asked, at its right end. Only this line
 * gives up width to them; the line under it runs to the edge.
 */
@Composable
private fun Marks(
    row: CalendarRow.Event,
    context: CalendarRowContext,
    pill: Boolean,
    content: @Composable (Modifier) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        content(Modifier.weight(1f))
        if (row.look.recurring) {
            Spacer(Modifier.width(8.dp))
            Icon(
                ImageVector.vectorResource(R.drawable.ic_calendar_repeat),
                contentDescription = stringResource(R.string.calendar_repeats),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
        val shown = row.pill
        if (pill && shown != null && row.queued == null) {
            Spacer(Modifier.width(8.dp))
            Pill(shown, context.colors)
        }
    }
}

@Composable
private fun Title(
    row: CalendarRow.Event,
    modifier: Modifier = Modifier,
) {
    Text(
        row.event.summary.ifBlank { " " },
        style = MaterialTheme.typography.titleMedium,
        fontWeight = if (row.look.free) FontWeight.Normal else FontWeight.SemiBold,
        textDecoration = if (row.look.struck) TextDecoration.LineThrough else null,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/** The calendar's colour beside a row, its shape saying where the person stands (design marks). */
@Composable
private fun EventBar(
    look: EventLook,
    color: Color,
    modifier: Modifier,
) {
    // A Free event's bar is thinner, inside the same slot, so its title starts where every other one does.
    Box(modifier.width(CalendarRowMetrics.BAR)) {
        val shape = RoundedCornerShape(2.dp)
        val base = Modifier.fillMaxHeight().width(if (look.free) 2.dp else CalendarRowMetrics.BAR).clip(shape)
        when (look.presence) {
            EventLook.Presence.Solid -> Box(base.background(color))
            EventLook.Presence.Declined -> Box(base.background(color.copy(alpha = 0.45f)))
            EventLook.Presence.Hollow -> Box(base.border(1.5.dp, color, shape))
            EventLook.Presence.Hatched ->
                Canvas(base.background(color.copy(alpha = 0.3f))) {
                    val step = 6.dp.toPx()
                    var y = -size.width
                    while (y < size.height) {
                        drawLine(color, Offset(0f, y + size.width), Offset(size.width, y), strokeWidth = 2.dp.toPx())
                        y += step
                    }
                }
        }
    }
}

@Composable
private fun DetailLine(
    row: CalendarRow.Event,
    context: CalendarRowContext,
) {
    val variant = MaterialTheme.colorScheme.onSurfaceVariant
    val (icon, text, tint) =
        when (val queued = row.queued) {
            QueueMark.Waiting ->
                Triple(
                    ImageVector.vectorResource(R.drawable.ic_calendar_waiting),
                    stringResource(R.string.calendar_waiting),
                    variant,
                )
            is QueueMark.Refused ->
                Triple(
                    Icons.Default.Warning,
                    stringResource(R.string.calendar_refused, queued.reason),
                    context.colors.now,
                )
            null ->
                when (val detail = row.detail) {
                    is EventDetail.CancelledBy ->
                        Triple(
                            ImageVector.vectorResource(R.drawable.ic_calendar_cancelled),
                            detail.name?.let { stringResource(R.string.calendar_cancelled_by, it) }
                                ?: stringResource(R.string.calendar_cancelled),
                            variant,
                        )
                    is EventDetail.InvitedBy ->
                        Triple(
                            Icons.Default.Person,
                            stringResource(R.string.calendar_invited_you, detail.name),
                            variant,
                        )
                    EventDetail.VideoCall ->
                        Triple(
                            ImageVector.vectorResource(R.drawable.ic_calendar_video),
                            stringResource(R.string.calendar_video_call),
                            variant,
                        )
                    is EventDetail.Place -> Triple(Icons.Default.Place, detail.text, variant)
                    EventDetail.Free -> Triple(null, stringResource(R.string.calendar_free), variant)
                    EventDetail.None -> Triple(null, "", variant)
                }
        }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = tint,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Pill(
    pill: EventPill,
    colors: CalendarColors,
) {
    val (text, container, content) =
        when (pill) {
            is EventPill.Running ->
                Triple(
                    CalendarRelativeText.pill(TodayMarks.Mark.Running(pill.minutesLeft))!!,
                    colors.nowContainer,
                    colors.now,
                )
            is EventPill.Next ->
                Triple(
                    CalendarRelativeText.pill(TodayMarks.Mark.Next(pill.minutesUntil))!!,
                    colors.nextContainer,
                    colors.next,
                )
            EventPill.Answer ->
                Triple(
                    stringResource(R.string.calendar_pill_answer),
                    colors.waitsContainer,
                    colors.waits,
                )
        }
    Surface(shape = RoundedCornerShape(50), color = container) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = content,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = PILL_PADDING, vertical = PILL_PADDING_VERTICAL),
        )
    }
}

@Composable
private fun DayTitleRow(
    row: CalendarRow.DayTitle,
    context: CalendarRowContext,
) {
    val relative =
        when (row.fromToday) {
            0 -> stringResource(R.string.calendar_day_today)
            1 -> stringResource(R.string.calendar_day_tomorrow)
            -1 -> stringResource(R.string.calendar_day_yesterday)
            else -> null
        }
    val date = context.format.dayTitle(row.day)
    val strong = if (row.day == context.today) context.colors.now else MaterialTheme.colorScheme.onSurfaceVariant
    val distance = MaterialTheme.colorScheme.outline
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = strong)) {
                append(if (relative != null) "$relative · $date" else date)
            }
            if (relative == null) {
                withStyle(SpanStyle(color = distance)) { append("  " + CalendarRelativeText.dayHeader(row.fromToday)) }
            }
        },
        style = MaterialTheme.typography.titleSmall,
        maxLines = if (context.metrics.stacked) 2 else 1,
        overflow = TextOverflow.Ellipsis,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = CalendarRowMetrics.EDGE, end = CalendarRowMetrics.EDGE, top = 16.dp, bottom = 6.dp),
    )
}

@Composable
private fun MonthTitleRow(
    row: CalendarRow.MonthTitle,
    context: CalendarRowContext,
) {
    Text(
        context.format.monthWithYear(row.month),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        modifier = Modifier.padding(start = CalendarRowMetrics.EDGE, top = 20.dp),
    )
}

@Composable
private fun NowLineRow(
    row: CalendarRow.NowLine,
    context: CalendarRowContext,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .padding(horizontal = CalendarRowMetrics.EDGE),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            context.format.time(row.now),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = context.colors.now,
            textAlign = TextAlign.End,
            maxLines = 1,
            softWrap = false,
            modifier = if (context.metrics.stacked) Modifier else Modifier.width(context.metrics.timeColumn),
        )
        Spacer(Modifier.width(CalendarRowMetrics.GAP))
        Box(
            Modifier
                .weight(1f)
                .height(2.dp)
                .background(context.colors.now),
        )
    }
}

@Composable
private fun FreeDayRow(
    row: CalendarRow.FreeDay,
    context: CalendarRowContext,
) {
    Text(
        stringResource(if (row.isToday) R.string.calendar_nothing_today else R.string.calendar_nothing_planned),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        modifier = Modifier.padding(start = context.metrics.textStart, top = 8.dp),
    )
}

@Composable
private fun MonthUnknownRow(
    row: CalendarRow.MonthUnknown,
    context: CalendarRowContext,
) {
    val variant = MaterialTheme.colorScheme.onSurfaceVariant
    val format = context.format
    val text = Modifier.padding(start = context.metrics.textStart, end = CalendarRowMetrics.EDGE, top = 8.dp)
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        when (val reason = row.reason) {
            CalendarRow.MonthUnknown.Reason.Loading -> {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = CalendarRowMetrics.EDGE),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Default.Refresh,
                        contentDescription = null,
                        tint = variant,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.calendar_loading_month, format.monthWithYear(row.month)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = variant,
                        maxLines = 1,
                    )
                }
                Placeholders(CalendarRowMetrics.PLACEHOLDERS, context.metrics, Modifier.padding(top = 8.dp))
            }
            CalendarRow.MonthUnknown.Reason.NotSaved ->
                Column(text) {
                    val single = row.month == row.through
                    val title =
                        if (single) {
                            stringResource(R.string.calendar_not_saved_title, format.monthWithYear(row.month, true))
                        } else {
                            stringResource(
                                R.string.calendar_not_saved_run_title,
                                format.monthSpan(row.month, row.through),
                            )
                        }
                    Text(
                        title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        stringResource(
                            if (single) R.string.calendar_not_saved_body else R.string.calendar_not_saved_run_body,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = variant,
                    )
                }
            is CalendarRow.MonthUnknown.Reason.Failed ->
                Column(text) {
                    Text(
                        stringResource(
                            R.string.calendar_failed_month,
                            format.monthWithYear(row.month, alwaysYear = true),
                            reason.message,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = variant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    TextButton(
                        onClick = { context.onRetryMonth(row.month) },
                        modifier = Modifier.testTag(CalendarTags.retry(row.month)),
                    ) { Text(stringResource(R.string.calendar_try_again)) }
                }
        }
    }
}

@Composable
fun Placeholders(
    count: Int,
    metrics: CalendarRowMetrics,
    modifier: Modifier = Modifier,
) {
    val shade = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
    Column(modifier) {
        repeat(count) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(CalendarRowMetrics.PLACEHOLDER)
                    .padding(horizontal = CalendarRowMetrics.EDGE, vertical = 6.dp),
            ) {
                if (!metrics.stacked) {
                    Box(
                        Modifier
                            .width(metrics.timeColumn)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(8.dp))
                            .background(shade),
                    )
                    Spacer(Modifier.width(CalendarRowMetrics.GAP))
                }
                Box(
                    Modifier
                        .width(CalendarRowMetrics.BAR)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(2.dp))
                        .background(shade),
                )
                Spacer(Modifier.width(CalendarRowMetrics.GAP))
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                    Box(
                        Modifier
                            .fillMaxWidth(0.7f)
                            .height(16.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(shade),
                    )
                    Box(
                        Modifier
                            .fillMaxWidth(0.4f)
                            .height(12.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(shade),
                    )
                }
            }
        }
    }
}

@Composable
private fun EdgeRow(
    row: CalendarRow.Edge,
    context: CalendarRowContext,
) {
    val from =
        if (context.center ==
            context.today
        ) {
            stringResource(R.string.calendar_edge_today)
        } else {
            context.format.dayTitle(context.center)
        }
    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp)) {
        if (!row.atStart) Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
        Text(
            stringResource(if (row.atStart) R.string.calendar_edge_start else R.string.calendar_edge_end, from),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
        )
        if (row.atStart) Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
    }
}

/** The two lines of the time column: start over end, or what the day is of a longer event. */
@Composable
private fun CalendarFormat.timeLines(entry: CalendarDayEntry): Pair<String, String?> {
    val allDay = stringResource(R.string.calendar_all_day)
    val occurrence = entry.occurrence
    return when (val segment = entry.segment) {
        is CalendarDayEntry.Segment.AllDay ->
            allDay to
                if (segment.count > 1) stringResource(R.string.calendar_day_of, segment.index, segment.count) else null
        is CalendarDayEntry.Segment.Continues ->
            allDay to
                stringResource(R.string.calendar_day_of, segment.index, segment.count)
        CalendarDayEntry.Segment.Timed ->
            time(occurrence.start) to
                time(occurrence.end).takeIf { occurrence.end > occurrence.start }
        CalendarDayEntry.Segment.Starts -> time(occurrence.start) to weekdayTime(occurrence.end)
        CalendarDayEntry.Segment.Ends -> stringResource(R.string.calendar_until) to time(occurrence.end)
    }
}

/** The time column's two lines as the one line a stacked row has above its title. */
private fun timeSpan(
    entry: CalendarDayEntry,
    top: String,
    bottom: String?,
): String =
    when {
        bottom == null -> top
        entry.segment == CalendarDayEntry.Segment.Ends -> "$top $bottom"
        entry.segment.isAllDayRow -> "$top · $bottom"
        else -> "$top – $bottom"
    }

@Composable
fun waitingText(count: Int): String = pluralStringResource(R.plurals.calendar_waiting_count, count, count)
