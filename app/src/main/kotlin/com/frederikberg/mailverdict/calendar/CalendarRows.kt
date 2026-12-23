package com.frederikberg.mailverdict.calendar

import android.content.res.Resources
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MailOutline
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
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
 * The height of every List row, from the type metrics, the font scale and the row's own words, so a row's
 * place is arithmetic: nothing above the reader is measured late, and a range landing above them is
 * inserted at a height known before it is laid out. Every row draws inside its slot and clips to it.
 *
 * [timeColumn] is as wide as the widest time this phone writes at this text size, so no time is ever
 * cut or shrunk. Where that column, or a pill beside the title, would take too much of the width (large
 * text, a 12-hour clock), the rows are [stacked]: the times go on a line of their own above the title,
 * the title may take two lines, and a row's pill goes on a line of its own under it, which only a row
 * with a pill has. Beside the time column too, a row whose title would not fit one line beside the widest
 * pill takes its pill under it ([pillBelow]), so the event's name is never what gives way.
 *
 * A row whose words can wrap (a day's title, a stacked event's title, a free day, a month's missing
 * events) gets as many lines as its words take at this width, counted by [lines] with the same text
 * measurer and the same width its row lays the words out at.
 */
class CalendarRowMetrics(
    val event: Dp,
    val monthTitle: Dp,
    val nowLine: Dp,
    val unknownMonth: Dp,
    val edge: Dp,
    val syncing: Dp,
    val timeColumn: Dp,
    val stacked: Boolean,
    /** The height a pill takes on its own line in a stacked row. */
    val pillLine: Dp,
    /** The height of [n] lines of the List's text styles. */
    private val titleSmallLines: (Int) -> Dp,
    private val titleMediumLines: (Int) -> Dp,
    private val bodyMediumLines: (Int) -> Dp,
    /** How many lines a row's wrapping words take; 1 for a row that has none. */
    val lines: (CalendarRow) -> Int,
    /** A row beside the time column whose title needs the width a pill would take: its pill goes under it. */
    private val titleNeedsPillWidth: (CalendarRow.Event) -> Boolean = { false },
) {
    /** Whether [row] draws its pill on a line of its own under the title. */
    fun pillBelow(row: CalendarRow.Event): Boolean = row.showsPill && (stacked || titleNeedsPillWidth(row))

    fun heightOf(row: CalendarRow): Dp =
        when (row) {
            is CalendarRow.Event ->
                if (stacked) {
                    event + titleMediumLines(lines(row)) - titleMediumLines(1) + (if (row.showsPill) pillLine else 0.dp)
                } else {
                    event + (if (pillBelow(row)) pillLine else 0.dp)
                }
            is CalendarRow.DayTitle -> titleSmallLines(lines(row)) + 22.dp
            is CalendarRow.MonthTitle -> monthTitle
            is CalendarRow.Truncated -> maxOf(bodyMediumLines(lines(row)) + 20.dp, 48.dp) + 8.dp
            is CalendarRow.NowLine -> nowLine
            is CalendarRow.FreeDay -> bodyMediumLines(lines(row)) + 16.dp
            is CalendarRow.MonthUnknown -> unknownMonth
            is CalendarRow.Edge -> edge
            CalendarRow.Syncing -> syncing
        }

    /** Whether [this] row draws its pill: a queued event has none. */
    private val CalendarRow.Event.showsPill: Boolean get() = pill != null && queued == null

    /** Where a row's colour bar starts: after the time column, or at the edge. */
    val barStart: Dp get() = EDGE + (if (stacked) 0.dp else timeColumn + GAP)

    /** Where a row's title starts: after the time column and the colour bar, or after the bar alone. */
    val textStart: Dp get() = barStart + BAR + GAP

    companion object {
        val PLACEHOLDER = 52.dp
        const val PLACEHOLDERS = 3
        const val SYNC_PLACEHOLDERS = 4
        val EDGE = 16.dp
        val GAP = 12.dp
        val BAR = 4.dp

        /** A stacked event's title, and a day's title, take at most this many lines. */
        const val TITLE_LINES = 2

        /** Inside the card of a month's missing events: its padding and its icon. */
        val TRUNCATED_PADDING = 12.dp
        val TRUNCATED_ICON = 18.dp
    }
}

/** The rows' words that wrap, written once for drawing a row and for counting its lines. */
class CalendarRowWords(
    private val resources: Resources,
    private val format: CalendarFormat,
) {
    private val today = resources.getString(R.string.calendar_day_today)
    private val tomorrow = resources.getString(R.string.calendar_day_tomorrow)
    private val yesterday = resources.getString(R.string.calendar_day_yesterday)
    private val loadAgain = resources.getString(R.string.calendar_load_again)

    /** "Today · Tuesday 22 December", or the date and how far away it is ("in 3 weeks", never broken). */
    fun dayTitle(
        row: CalendarRow.DayTitle,
        strong: Color = Color.Unspecified,
        distance: Color = Color.Unspecified,
    ): AnnotatedString {
        val relative =
            when (row.fromToday) {
                0 -> today
                1 -> tomorrow
                -1 -> yesterday
                else -> null
            }
        val date = format.dayTitle(row.day)
        return buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = strong)) {
                append(if (relative != null) "$relative · $date" else date)
            }
            if (relative == null) {
                append("  ")
                // Non-breaking spaces: "in 24 months" moves to the next line whole rather than breaking inside.
                withStyle(SpanStyle(color = distance)) {
                    append(CalendarRelativeText.dayHeader(row.fromToday).replace(' ', '\u00A0'))
                }
            }
        }
    }

    /** "Some events may be missing in January 2027. Load again", the action in [action]'s colour. */
    fun truncated(
        month: YearMonth,
        action: Color = Color.Unspecified,
    ): AnnotatedString =
        buildAnnotatedString {
            append(resources.getString(R.string.calendar_truncated, format.monthWithYear(month)))
            append(" ")
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = action)) { append(loadAgain) }
        }

    fun freeDay(row: CalendarRow.FreeDay): String =
        resources.getString(
            when {
                row.unfinished && row.isToday -> R.string.calendar_nothing_known_today
                row.unfinished -> R.string.calendar_nothing_known
                row.isToday -> R.string.calendar_nothing_today
                else -> R.string.calendar_nothing_planned
            },
        )
}

@Composable
fun rememberCalendarRowWords(format: CalendarFormat): CalendarRowWords {
    val resources = LocalContext.current.resources
    val configuration = LocalConfiguration.current
    return remember(resources, configuration, format) { CalendarRowWords(resources, format) }
}

@Composable
fun rememberCalendarRowMetrics(format: CalendarFormat): CalendarRowMetrics {
    val typography = MaterialTheme.typography
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val words = rememberCalendarRowWords(format)
    val allDay = stringResource(R.string.calendar_all_day)
    val until = stringResource(R.string.calendar_until)
    val dayOf = stringResource(R.string.calendar_day_of, 3, 3)
    // The widest pill of each kind a row can carry, as the kit words it.
    val pillsByKind =
        listOfNotNull(
            CalendarRelativeText.pill(TodayMarks.Mark.Running(59)),
            CalendarRelativeText.pill(TodayMarks.Mark.Next(59)),
            stringResource(R.string.calendar_pill_answer),
        )
    val longestPill = pillsByKind.maxBy { it.length }
    return remember(typography, density, format, screenWidth, words, allDay, until, dayOf, pillsByKind) {
        // Measured as a Text lays the lines out, which at large sizes is not the line height scaled linearly.
        fun TextStyle.lines(): (Int) -> Dp {
            val heights =
                (1..5).map { n ->
                    with(density) {
                        measurer
                            .measure(List(n) { "Hg" }.joinToString("\n"), this@lines)
                            .size.height
                            .toDp()
                    }
                }
            return { n -> heights[n.coerceIn(1, heights.size) - 1] }
        }

        fun TextStyle.line(): Dp = lines()(1)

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
        val pill =
            maxOf(
                pillStyle.widest(listOf(longestPill)) + PILL_PADDING * 2,
                pillStyle.widest(listOf(pillsByKind.last())) + PILL_PADDING * 2 + ANSWER_MARK,
            )
        val titleWidth =
            screenWidth - CalendarRowMetrics.EDGE * 2 - timeColumn - CalendarRowMetrics.GAP * 2 - CalendarRowMetrics.BAR
        val stacked = timeColumn > screenWidth * 0.28f || pill > titleWidth * 0.5f
        val pillLine = pillStyle.line() + PILL_PADDING_VERTICAL * 2
        val title = maxOf(typography.titleMedium.line(), pillLine)
        val detail = typography.bodyMedium.line()
        val edge = CalendarRowMetrics.EDGE
        val textStart =
            edge + (if (stacked) 0.dp else timeColumn + CalendarRowMetrics.GAP) +
                CalendarRowMetrics.BAR + CalendarRowMetrics.GAP

        // The width each wrapping text is laid out at by its row, a little less so rounding never wraps a
        // line the row then has no room for.
        fun Dp.px(): Int = with(density) { roundToPx() } - 2
        val dayTitleWidth = (screenWidth - edge * 2).px()
        val stackedTitleWidth = (screenWidth - edge * 2 - CalendarRowMetrics.BAR - CalendarRowMetrics.GAP).px()
        val freeDayWidth = (screenWidth - textStart - edge).px()
        val truncatedWidth =
            (
                screenWidth - edge * 2 - CalendarRowMetrics.TRUNCATED_PADDING * 2 - CalendarRowMetrics.TRUNCATED_ICON -
                    CalendarRowMetrics.GAP
            ).px()
        val counted = HashMap<String, Int>()

        fun count(
            key: String,
            text: AnnotatedString,
            style: TextStyle,
            width: Int,
            maxLines: Int,
        ): Int =
            counted.getOrPut(key) {
                measurer
                    .measure(
                        text,
                        style,
                        maxLines = maxLines,
                        constraints = Constraints(maxWidth = width),
                    ).lineCount
            }
        val lines = { row: CalendarRow ->
            when (row) {
                is CalendarRow.DayTitle ->
                    words.dayTitle(row).let {
                        count("d:${it.text}", it, typography.titleSmall, dayTitleWidth, CalendarRowMetrics.TITLE_LINES)
                    }
                is CalendarRow.Event ->
                    if (stacked) {
                        val style = typography.titleMedium.copy(fontWeight = titleWeight(row))
                        val text = row.event.summary
                        count(
                            "e:${style.fontWeight?.weight}:$text",
                            AnnotatedString(text),
                            style,
                            stackedTitleWidth,
                            CalendarRowMetrics.TITLE_LINES,
                        )
                    } else {
                        1
                    }
                is CalendarRow.FreeDay ->
                    words.freeDay(row).let {
                        count(
                            "f:$it",
                            AnnotatedString(it),
                            typography.bodyMedium,
                            freeDayWidth,
                            CalendarRowMetrics.TITLE_LINES,
                        )
                    }
                is CalendarRow.Truncated ->
                    words.truncated(row.month).let {
                        count("t:${it.text}", it, typography.bodyMedium, truncatedWidth, TRUNCATED_LINES)
                    }
                else -> 1
            }
        }
        // Beside the time column: the title's one line, the repeat symbol and the widest pill of the row's kind,
        // each with its gap; the kind, not the minutes in it, so a row keeps its height while its pill counts down.
        val kindPills =
            pillsByKind.mapIndexed { index, words ->
                pillStyle.widest(listOf(words)) + PILL_PADDING * 2 + if (index == 2) ANSWER_MARK else 0.dp
            }
        val repeatWidth = with(density) { (16.dp + 8.dp).roundToPx() }
        val titleNeedsPillWidth = { row: CalendarRow.Event ->
            val kindPill =
                when (row.pill) {
                    is EventPill.Running -> kindPills[0]
                    is EventPill.Next -> kindPills[1]
                    else -> kindPills[2]
                }
            val besideTitleWidth = (titleWidth - kindPill - 8.dp).px()
            val style = typography.titleMedium.copy(fontWeight = titleWeight(row))
            val text = row.event.summary
            val width =
                counted.getOrPut("w:${style.fontWeight?.weight}:$text") {
                    measurer.measure(AnnotatedString(text), style, maxLines = 1, softWrap = false).size.width
                }
            width + (if (row.look.recurring) repeatWidth else 0) > besideTitleWidth
        }
        CalendarRowMetrics(
            event =
                if (stacked) {
                    typography.labelLarge.line() + 2.dp + typography.titleMedium.line() + 2.dp + detail + 20.dp
                } else {
                    maxOf(title + detail + 2.dp, typography.labelLarge.line() + typography.bodySmall.line()) + 20.dp
                },
            monthTitle = typography.titleMedium.line() + 24.dp,
            nowLine = typography.labelSmall.line() + 6.dp,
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
            titleSmallLines = typography.titleSmall.lines(),
            titleMediumLines = typography.titleMedium.lines(),
            bodyMediumLines = typography.bodyMedium.lines(),
            lines = lines,
            titleNeedsPillWidth = titleNeedsPillWidth,
        )
    }
}

private val PILL_PADDING = 10.dp

/** The envelope in front of "No answer", and the room it takes with its gap. */
private val ANSWER_ICON = 14.dp
private val ANSWER_MARK = 18.dp
private val PILL_PADDING_VERTICAL = 4.dp
private const val TRUNCATED_LINES = 5

/** A Free event's title is in regular weight, every other one semibold. */
private fun titleWeight(
    row: CalendarRow.Event,
): FontWeight = if (row.look.free) FontWeight.Normal else FontWeight.SemiBold

/** What the rows need beyond the row itself. */
class CalendarRowContext(
    val today: LocalDate,
    val center: LocalDate,
    val format: CalendarFormat,
    val colors: CalendarColors,
    val metrics: CalendarRowMetrics,
    val words: CalendarRowWords,
    val onOpenEvent: ((CalendarRow.Event) -> Unit)?,
    val onRetryMonth: (YearMonth) -> Unit,
    val onReloadMonth: (YearMonth) -> Unit,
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
            is CalendarRow.Truncated -> TruncatedRow(row, context)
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
    // Dimmed says only "over already today": an event waiting on this phone is said by its hourglass line.
    val dimmed = row.finished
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
                Title(row, maxLines = context.metrics.lines(row))
            } else {
                Marks(row, context, pill = !metrics.pillBelow(row)) { Title(row, it) }
            }
            Spacer(Modifier.height(2.dp))
            DetailLine(row, context)
            val pill = row.pill
            if (metrics.pillBelow(row) && pill != null) {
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
    maxLines: Int = 1,
) {
    Text(
        row.event.summary.ifBlank { " " },
        style = MaterialTheme.typography.titleMedium,
        fontWeight = titleWeight(row),
        textDecoration = if (row.look.struck) TextDecoration.LineThrough else null,
        maxLines = maxLines,
        softWrap = maxLines > 1,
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
                    ImageVector.vectorResource(R.drawable.ic_calendar_not_sent),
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
                    is EventDetail.Birthday ->
                        Triple(
                            ImageVector.vectorResource(R.drawable.ic_contact_birthday),
                            detail.age ?: stringResource(R.string.calendar_birthday),
                            variant,
                        )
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
    // "No answer" waits for the person: amber, with its outline and an envelope, which still tell it when a warm
    // wallpaper makes the page itself near amber.
    val answer = pill == EventPill.Answer
    Surface(
        shape = RoundedCornerShape(50),
        color = container,
        border = if (answer) BorderStroke(1.dp, colors.waitsOutline) else null,
    ) {
        Row(
            Modifier.padding(horizontal = PILL_PADDING, vertical = PILL_PADDING_VERTICAL),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (answer) {
                Icon(
                    Icons.Default.MailOutline,
                    contentDescription = null,
                    tint = content,
                    modifier = Modifier.padding(end = ANSWER_MARK - ANSWER_ICON).size(ANSWER_ICON),
                )
            }
            Text(
                text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = content,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun DayTitleRow(
    row: CalendarRow.DayTitle,
    context: CalendarRowContext,
) {
    val strong = if (row.day == context.today) context.colors.now else MaterialTheme.colorScheme.onSurfaceVariant
    Text(
        context.words.dayTitle(row, strong, MaterialTheme.colorScheme.outline),
        style = MaterialTheme.typography.titleSmall,
        maxLines = CalendarRowMetrics.TITLE_LINES,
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

/**
 * Under a month's name: the server could not finish the month. Grey, like the other lines about the copy on
 * the phone (amber is for what waits for the person); the whole row reads the month again.
 */
@Composable
private fun TruncatedRow(
    row: CalendarRow.Truncated,
    context: CalendarRowContext,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = CalendarRowMetrics.EDGE, vertical = 4.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable { context.onReloadMonth(row.month) },
    ) {
        Row(
            Modifier.padding(horizontal = CalendarRowMetrics.TRUNCATED_PADDING, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Default.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(CalendarRowMetrics.TRUNCATED_ICON),
            )
            Spacer(Modifier.width(CalendarRowMetrics.GAP))
            Text(
                context.words.truncated(row.month, MaterialTheme.colorScheme.primary),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = context.metrics.lines(row),
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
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
        context.words.freeDay(row),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = context.metrics.lines(row),
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = context.metrics.textStart, end = CalendarRowMetrics.EDGE, top = 8.dp),
    )
}

@Composable
private fun MonthUnknownRow(
    row: CalendarRow.MonthUnknown,
    context: CalendarRowContext,
) {
    val variant = MaterialTheme.colorScheme.onSurfaceVariant
    val format = context.format
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        when (val reason = row.reason) {
            CalendarRow.MonthUnknown.Reason.Loading -> {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = CalendarRowMetrics.EDGE),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // A spinner, not a circular arrow: nothing here is a button.
                    CircularProgressIndicator(
                        color = variant,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(10.dp))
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
                NotKnown(context.metrics) {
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
                NotKnown(context.metrics) {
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

/**
 * A month that is not known, in words, with the strips' mark for "not known" (a hollow ring) where an event
 * row has its colour bar: the ring under a strip's day is explained where it is drawn.
 */
@Composable
private fun NotKnown(
    metrics: CalendarRowMetrics,
    words: @Composable ColumnScope.() -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, end = CalendarRowMetrics.EDGE)) {
        Spacer(Modifier.width(metrics.barStart + CalendarRowMetrics.BAR / 2 - RING / 2))
        Box(
            Modifier
                .padding(top = 7.dp)
                .size(RING)
                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
        )
        Spacer(Modifier.width(metrics.textStart - metrics.barStart - CalendarRowMetrics.BAR / 2 - RING / 2))
        Column(content = words)
    }
}

private val RING = 7.dp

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
