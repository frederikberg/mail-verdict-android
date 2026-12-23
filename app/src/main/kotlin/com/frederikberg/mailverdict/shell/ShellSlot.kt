package com.frederikberg.mailverdict.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.kit.shell.ShellSlot

/**
 * The one slot above the bottom edge of an area's root: a toast alone while it shows, otherwise the [capsule]
 * and [today] side by side, the capsule told when to take its short form. Draws nothing when nothing is due.
 * [fontScale] is the text size of the rows the slot lies on, which a screen capping its own chrome passes in.
 */
@Composable
fun ShellSlot(
    toastShowing: Boolean,
    todayWanted: Boolean,
    capsule: (@Composable (short: Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    fontScale: Float = LocalDensity.current.fontScale,
    today: @Composable () -> Unit = {},
) {
    val layout = ShellSlot.layout(toastShowing, todayWanted, fontScale)
    val showsCapsule = layout.showsCapsule && capsule != null
    if (!layout.showsToday && !showsCapsule) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (showsCapsule) capsule(layout.shortCapsule)
        if (layout.showsToday) today()
    }
}
