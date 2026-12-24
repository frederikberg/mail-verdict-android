package com.frederikberg.mailverdict.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.kit.calendar.BirthdayCalendar
import com.frederikberg.mailverdict.kit.calendar.BirthdayEntry
import com.frederikberg.mailverdict.kit.calendar.CalendarColor
import com.frederikberg.mailverdict.kit.calendar.CalendarListModel
import com.frederikberg.mailverdict.kit.calendar.EventKey
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

private const val WEEK_PAGES = 10_400
private const val MONTH_PAGES = 2_400
private const val MONTH_WEEKS = 6
private val WEEK_COLUMN = 40.dp
private val DAY_ROW = 52.dp

/**
 * What a strip shows of each day: the selection, today, the day's three states as dots, and its birthdays as a cake
 * beside the number, whose tap goes to [onBirthday] (null: the cake is a mark only).
 */
class StripDays(
    val today: LocalDate,
    val selected: LocalDate,
    val model: CalendarListModel,
    val format: CalendarFormat,
    val colors: CalendarColors,
    val showsWeekNumbers: Boolean,
    val onSelect: (LocalDate) -> Unit,
    val onBirthday: ((EventKey) -> Unit)? = null,
)

/**
 * The week holding the selected day, one page per week. A swipe the person makes to another week
 * selects the same weekday there; the selection moving for any other reason turns the strip with it
 * and selects nothing.
 */
@Composable
fun WeekStrip(days: StripDays) {
    val base = remember(days.today, days.format) { days.format.weekStart(days.today) }
    val pageOf = { day: LocalDate ->
        WEEK_PAGES / 2 + ChronoUnit.WEEKS.between(base, days.format.weekStart(day)).toInt()
    }
    val pager = rememberPagerState(initialPage = pageOf(days.selected)) { WEEK_PAGES }
    FollowSelection(pager, pageOf(days.selected)) { page ->
        days.onSelect(days.selected.plusWeeks((page - pageOf(days.selected)).toLong()))
    }
    Column(Modifier.fillMaxWidth().testTag(CalendarTags.WEEK_STRIP)) {
        WeekdayLetters(days.format)
        HorizontalPager(pager, Modifier.fillMaxWidth().height(DAY_ROW)) { page ->
            val start = base.plusWeeks((page - WEEK_PAGES / 2).toLong())
            WeekRow(start, days, month = null)
        }
    }
}

/**
 * The selected day's month, one page per month. A swipe the person makes to another month selects the
 * same day there (the last day of a shorter month), so the month on screen is always the month named
 * above it and the List goes with it. Every month has [MONTH_WEEKS] week rows, the weeks after it filling
 * the rest, so the strip is one height whichever month it shows and the List under it never moves.
 */
@Composable
fun MonthStrip(days: StripDays) {
    val base = remember(days.today) { YearMonth.from(days.today) }
    val selectedMonth = YearMonth.from(days.selected)
    val pageOf = { month: YearMonth -> MONTH_PAGES / 2 + ChronoUnit.MONTHS.between(base, month).toInt() }
    val pager = rememberPagerState(initialPage = pageOf(selectedMonth)) { MONTH_PAGES }
    FollowSelection(pager, pageOf(selectedMonth)) { page ->
        days.onSelect(days.selected.plusMonths((page - pageOf(selectedMonth)).toLong()))
    }
    Column(Modifier.fillMaxWidth().testTag(CalendarTags.MONTH_STRIP)) {
        WeekdayLetters(days.format)
        HorizontalPager(pager, Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) { page ->
            val month = base.plusMonths((page - MONTH_PAGES / 2).toLong())
            val first = days.format.weekStart(month.atDay(1))
            Column {
                repeat(MONTH_WEEKS) { WeekRow(first.plusWeeks(it.toLong()), days, month) }
            }
        }
    }
}

/**
 * The week strip or, when [open], the month strip, with the gesture that switches them: a pull down opens
 * the month, a push up closes it. Sideways swipes stay the pages'. Under the open month a handle shows
 * that it can be pushed back.
 */
@Composable
fun Strips(
    days: StripDays,
    open: Boolean,
    onOpen: (Boolean) -> Unit,
) {
    val density = LocalDensity.current
    var pulled by remember { mutableFloatStateOf(0f) }
    val toggle by rememberUpdatedState(onOpen)
    val isOpen by rememberUpdatedState(open)
    Column(
        Modifier
            .fillMaxWidth()
            .draggable(
                rememberDraggableState { pulled += it },
                Orientation.Vertical,
                onDragStarted = { pulled = 0f },
                onDragStopped = {
                    val threshold = with(density) { PULL.toPx() }
                    if (pulled > threshold && !isOpen) toggle(true)
                    if (pulled < -threshold && isOpen) toggle(false)
                    pulled = 0f
                },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (open) MonthStrip(days) else WeekStrip(days)
        if (open) {
            Box(
                Modifier
                    .padding(top = 4.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.outlineVariant)
                    .testTag(CalendarTags.HANDLE),
            )
        }
    }
}

private val PULL = 24.dp

/**
 * Turns [pager] to [selectedPage] whenever the selection moves. The pager only ever settles elsewhere
 * because the person swiped it, and that page goes to [onSwiped].
 */
@Composable
private fun FollowSelection(
    pager: PagerState,
    selectedPage: Int,
    onSwiped: (Int) -> Unit,
) {
    val swiped by rememberUpdatedState(onSwiped)
    val selected by rememberUpdatedState(selectedPage)
    LaunchedEffect(selectedPage) {
        if (pager.currentPage != selectedPage) pager.scrollToPage(selectedPage)
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { page -> if (page != selected) swiped(page) }
    }
}

@Composable
private fun WeekdayLetters(format: CalendarFormat) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Spacer(Modifier.width(WEEK_COLUMN))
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
}

@Composable
private fun WeekRow(
    start: LocalDate,
    days: StripDays,
    month: YearMonth?,
) {
    Row(Modifier.fillMaxWidth().height(DAY_ROW), verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (month == null) {
                stringResource(R.string.calendar_week_number, days.format.weekNumber(start))
            } else {
                "${days.format.weekNumber(start)}"
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(WEEK_COLUMN).weekNumber(days.showsWeekNumbers),
        )
        for (offset in 0L until 7L) {
            val day = start.plusDays(offset)
            DayCell(day, days, outside = month != null && YearMonth.from(day) != month, Modifier.weight(1f))
        }
    }
}

@Composable
private fun DayCell(
    day: LocalDate,
    days: StripDays,
    outside: Boolean,
    modifier: Modifier,
) {
    val isToday = day == days.today
    val isSelected = day == days.selected
    val ink = MaterialTheme.colorScheme.onSurface
    val circle =
        when {
            isSelected && isToday -> days.colors.now
            isSelected -> ink
            else -> Color.Transparent
        }
    val number =
        when {
            isSelected -> MaterialTheme.colorScheme.surface
            isToday -> days.colors.now
            outside -> MaterialTheme.colorScheme.outline
            else -> ink
        }
    val birthdays = days.model.dayBirthdays[day]
    Box(modifier.fillMaxHeight()) {
        Column(
            Modifier
                .fillMaxSize()
                .clickable { days.onSelect(day) }
                .testTag(CalendarTags.day(day)),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(circle), contentAlignment = Alignment.Center) {
                Text(
                    "${day.dayOfMonth}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = number,
                )
            }
            Spacer(Modifier.height(3.dp))
            Row(Modifier.height(6.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                if (!days.model.isKnown(day)) {
                    val notKnown = stringResource(R.string.calendar_day_not_known)
                    Box(
                        Modifier
                            .size(5.dp)
                            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                            .semantics { contentDescription = notKnown },
                    )
                } else {
                    for (color in days.model.dayColors[day].orEmpty()) {
                        Box(Modifier.size(5.dp).clip(CircleShape).background(Color(CalendarColor.argb(color))))
                    }
                    if (birthdays != null) CakeMark(Modifier.size(10.dp))
                }
            }
        }
        // The cake stands in the row of dots under the number, where a Birthdays dot would be, never on the number's
        // circle; its target is the band under the circle, so every tap on the number selects the day.
        if (birthdays != null) {
            BirthdayCake(
                birthdays,
                days.onBirthday,
                Modifier.align(Alignment.BottomCenter),
                target = DpSize(Dp.Unspecified, (DAY_ROW - 34.dp) / 2),
                mark = false,
            )
        }
    }
}

/**
 * A week number as this phone shows it: hidden, it keeps its room, so the days beside it stay where they are, and
 * TalkBack skips it.
 */
internal fun Modifier.weekNumber(shown: Boolean): Modifier = if (shown) this else alpha(0f).clearAndSetSemantics {}

/**
 * The cake beside a day's number on someone's birthday, in the Birthdays colour, in the strips and the grids' day
 * headers: it stands for the day's birthdays wherever the day's number is shown above a time grid, so a full day's
 * all-day area never hides one. A tap opens the person, or with several birthdays that day a menu naming each; with
 * no [onOpen] it is a mark that TalkBack reads with the day.
 */
@Composable
internal fun BirthdayCake(
    birthdays: List<BirthdayEntry>,
    onOpen: ((EventKey) -> Unit)?,
    modifier: Modifier = Modifier,
    /** Where a finger takes it, placed by the caller clear of the day's number; an unspecified width is the parent's. */
    target: DpSize = DpSize(CAKE_TARGET, CAKE_TARGET),
    /** False where the caller draws the mark elsewhere (the strip's row of dots). */
    mark: Boolean = true,
) {
    val words = birthdays.joinToString(", ") { it.title }
    var menu by remember { mutableStateOf(false) }
    // Compose widens a small target to the platform's 48 dp; here that would reach over the day's number, which
    // selects the day.
    val configuration = LocalViewConfiguration.current
    val exact =
        remember(configuration) {
            object : ViewConfiguration by configuration {
                override val minimumTouchTargetSize: DpSize get() = DpSize.Zero
            }
        }
    CompositionLocalProvider(LocalViewConfiguration provides exact) {
        Box(
            modifier
                .then(
                    if (target.width.isSpecified) {
                        Modifier.size(target)
                    } else {
                        Modifier.fillMaxWidth().height(target.height)
                    },
                ).then(
                    if (onOpen == null) {
                        Modifier.semantics { contentDescription = words }
                    } else {
                        Modifier
                            .clickable(onClickLabel = words, role = Role.Button) {
                                if (birthdays.size == 1) onOpen(birthdays.single().key) else menu = true
                            }.semantics { contentDescription = words }
                    },
                ).testTag(CalendarTags.birthdays(birthdays.first().day)),
            contentAlignment = Alignment.Center,
        ) {
            if (mark) CakeMark(Modifier.size(CAKE))
            if (onOpen != null) {
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    for (birthday in birthdays) {
                        DropdownMenuItem(
                            text = { Text(birthday.title) },
                            onClick = {
                                menu = false
                                onOpen(birthday.key)
                            },
                        )
                    }
                }
            }
        }
    }
}

/** The cake itself, in the Birthdays colour; what it stands for is said by its target. */
@Composable
private fun CakeMark(modifier: Modifier) {
    Icon(
        ImageVector.vectorResource(R.drawable.ic_contact_birthday),
        contentDescription = null,
        tint = Color(CalendarColor.argb(BirthdayCalendar.COLOR)),
        modifier = modifier,
    )
}

private val CAKE = 12.dp

/** The cake is small; its target is wider than the mark, as far as the day's column allows. */
internal val CAKE_TARGET = 24.dp
