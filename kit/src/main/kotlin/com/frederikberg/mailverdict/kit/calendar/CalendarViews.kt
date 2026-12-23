package com.frederikberg.mailverdict.kit.calendar

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.DayOfWeek
import java.time.LocalDate

/** The calendar's five ways of showing time. The List is the default. */
enum class CalendarView(
    val title: String,
    /** How many day columns a time grid has; null for the List and the month view. */
    val gridColumns: Int?,
) {
    List("List", null),
    Day("Day", 1),
    ThreeDays("3 Days", 3),
    Week("Week", 7),
    Month("Month", null),
    ;

    /**
     * The first day a grid shows when [selected] is the selected day: the day itself in Day and 3 Days, the start
     * of its week (the phone's week start) in Week.
     */
    fun firstDay(
        selected: LocalDate,
        firstDayOfWeek: DayOfWeek,
    ): LocalDate {
        if (this != Week) return selected
        return selected.minusDays(((selected.dayOfWeek.value - firstDayOfWeek.value + 7) % 7).toLong())
    }

    companion object {
        fun named(name: String?): CalendarView? = entries.firstOrNull { it.name == name }
    }
}

/** Where the phone keeps the view chosen last and the day view (List or Day) used last. */
interface CalendarViewMemory {
    fun read(): Pair<String?, String?>

    fun write(
        view: String,
        dayView: String,
    )
}

class MemoryCalendarViewMemory : CalendarViewMemory {
    private var saved: Pair<String?, String?> = null to null

    override fun read() = saved

    override fun write(
        view: String,
        dayView: String,
    ) {
        saved = view to dayView
    }
}

/**
 * Which view the calendar shows: [current]; [lastDayView], List or Day, where a day tapped in the month view
 * opens; and [drillFrom], the view a day was opened from, the way back to it.
 */
data class CalendarViewState(
    val current: CalendarView,
    val lastDayView: CalendarView,
    val drillFrom: CalendarView? = null,
) {
    /** What the way back says: "Week", "Month". The title beside it already names the month. */
    val backTitle: String? get() = drillFrom?.title
}

/**
 * Which view the calendar shows, remembered on this phone; the List by default. The day stays the calendar store's
 * selected day whichever view shows it, so switching views never loses the day. Opening a day from Week, 3 Days or
 * Month is a step into it, not a new choice: the view remembered stays the one chosen, and the day shows one way
 * back, named by the view it returns to.
 *
 * Every change answers whether the List comes to the screen, which then opens on the selected day.
 */
class CalendarViewChoice(
    private val memory: CalendarViewMemory,
) {
    private val _state =
        memory.read().let { (view, dayView) ->
            MutableStateFlow(
                CalendarViewState(
                    CalendarView.named(view) ?: CalendarView.List,
                    CalendarView.named(dayView)?.takeIf { it == CalendarView.List || it == CalendarView.Day }
                        ?: CalendarView.List,
                ),
            )
        }
    val state: StateFlow<CalendarViewState> = _state.asStateFlow()

    /** The person chose [view] from the view menu; it ends any step into a day. */
    fun select(view: CalendarView): Boolean {
        val before = _state.value
        val dayView = if (view == CalendarView.List || view == CalendarView.Day) view else before.lastDayView
        _state.value = CalendarViewState(view, dayView)
        memory.write(view.name, dayView.name)
        return view == CalendarView.List && before.current != CalendarView.List
    }

    /**
     * A day tapped in the month view, or a day header tapped in 3 Days or Week (the caller has made it the selected
     * day): it opens in [view], by default List or Day, whichever was used last, with the way back to where it was
     * opened from. Nothing is remembered.
     */
    fun open(view: CalendarView? = null): Boolean {
        val before = _state.value
        val from = before.drillFrom ?: before.current
        val to = view ?: before.lastDayView
        _state.value = before.copy(current = to, drillFrom = from.takeIf { it != to })
        return to == CalendarView.List && before.current != CalendarView.List
    }

    /** Back to the view the day was opened from, on the same day. */
    fun back(): Boolean {
        val before = _state.value
        val from = before.drillFrom ?: return false
        _state.value = before.copy(current = from, drillFrom = null)
        return from == CalendarView.List
    }
}
