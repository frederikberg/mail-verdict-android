package com.frederikberg.mailverdict.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.kit.shell.ShellSlot

/**
 * The one slot above the bottom edge of an area's root: a toast alone while it shows, otherwise [today] and
 * the [capsule] side by side, the capsule told to be short while Today is beside it. Draws nothing when nothing
 * is due.
 */
@Composable
fun ShellSlot(
    toastShowing: Boolean,
    todayWanted: Boolean,
    capsule: (@Composable (besideToday: Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    today: @Composable () -> Unit = {},
) {
    val layout = ShellSlot.layout(toastShowing, todayWanted)
    val showsCapsule = layout.showsCapsule && capsule != null
    if (!layout.showsToday && !showsCapsule) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (layout.showsToday) today()
        if (showsCapsule) capsule?.invoke(layout.capsuleBesideToday)
    }
}
