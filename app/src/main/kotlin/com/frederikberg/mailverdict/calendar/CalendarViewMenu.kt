package com.frederikberg.mailverdict.calendar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.kit.calendar.CalendarGridInput
import com.frederikberg.mailverdict.kit.calendar.CalendarView
import com.frederikberg.mailverdict.kit.calendar.CalendarViewState

object CalendarViewTags {
    const val MENU = "calendar-view-menu"
    const val BACK = "calendar-view-back"

    fun entry(view: CalendarView) = "calendar-view:${view.name}"
}

/**
 * The views beside the List, as the calendar's screen draws them: which view shows and the way back from a day opened
 * in another; what the grids and the month view are drawn from ([input], null while the List shows); and what they ask
 * for. A screen without it draws the List alone, with no view menu.
 */
class CalendarViewsUi(
    val state: CalendarViewState,
    val input: CalendarGridInput?,
    /** A new block's length in a grid. */
    val newEventMinutes: Int,
    val onChoose: (CalendarView) -> Unit,
    val onBack: () -> Unit,
    val grid: CalendarGridCallbacks,
    val month: CalendarMonthCallbacks,
)

@Composable
fun viewTitle(view: CalendarView): String =
    stringResource(
        when (view) {
            CalendarView.List -> R.string.calendar_view_list
            CalendarView.Day -> R.string.calendar_view_day
            CalendarView.ThreeDays -> R.string.calendar_view_three_days
            CalendarView.Week -> R.string.calendar_view_week
            CalendarView.Month -> R.string.calendar_view_month
        },
    )

private fun viewIcon(view: CalendarView): Int =
    when (view) {
        CalendarView.List -> R.drawable.ic_calendar_view_list
        CalendarView.Day -> R.drawable.ic_calendar_view_day
        CalendarView.ThreeDays -> R.drawable.ic_calendar_view_three_days
        CalendarView.Week -> R.drawable.ic_calendar_view_week
        CalendarView.Month -> R.drawable.ic_calendar_view_month
    }

/** The view menu: its button names the view on screen; the menu ticks it, each view with a symbol of its own. */
@Composable
fun CalendarViewMenu(
    current: CalendarView,
    onChoose: (CalendarView) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val title = viewTitle(current)
    val label = stringResource(R.string.calendar_view_menu, title)
    Box {
        TextButton(
            onClick = { open = true },
            modifier = Modifier.semantics { contentDescription = label }.testTag(CalendarViewTags.MENU),
        ) {
            Text(title)
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (view in CalendarView.entries) {
                DropdownMenuItem(
                    text = { Text(viewTitle(view)) },
                    leadingIcon = { Icon(ImageVector.vectorResource(viewIcon(view)), contentDescription = null) },
                    trailingIcon = {
                        if (view == current) Icon(Icons.Default.Check, contentDescription = null)
                    },
                    onClick = {
                        open = false
                        onChoose(view)
                    },
                    modifier = Modifier.testTag(CalendarViewTags.entry(view)),
                )
            }
        }
    }
}

/** The way back from a day opened in Week, 3 Days or Month, named by the view it returns to: "‹ Week". */
@Composable
fun CalendarViewBack(
    to: CalendarView,
    onBack: () -> Unit,
) {
    val title = viewTitle(to)
    val label = stringResource(R.string.calendar_view_back, title)
    TextButton(
        onClick = onBack,
        modifier = Modifier.semantics { contentDescription = label }.testTag(CalendarViewTags.BACK),
    ) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(title)
    }
}
