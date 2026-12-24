package com.frederikberg.mailverdict.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import java.util.WeakHashMap

/**
 * While this screen shows, the keyboard leaves the window in place and the screen moves its own content above it
 * (`imePadding`): without it the system pans the whole window, and the top bar slides under the status bar. The
 * window's mode before is put back when the last screen asking for it goes, so every other screen keeps its own,
 * also when one such screen opens while another is still leaving.
 */
@Composable
fun KeyboardLeavesTheWindowInPlace() {
    val window = LocalContext.current.findActivity()?.window ?: return
    DisposableEffect(window) {
        val holder = synchronized(holders) { holders.getOrPut(window) { Holder(window.attributes.softInputMode) } }
        if (holder.count++ == 0) {
            window.setSoftInputMode(
                (holder.before and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST.inv()) or
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
            )
        }
        onDispose {
            if (--holder.count == 0) {
                synchronized(holders) { holders.remove(window) }
                window.setSoftInputMode(holder.before)
            }
        }
    }
}

/** The screens holding a window's resize, and the mode the first of them found. */
private class Holder(
    val before: Int,
) {
    var count = 0
}

private val holders = WeakHashMap<Window, Holder>()

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
