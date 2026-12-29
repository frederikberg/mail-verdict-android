package com.frederikberg.mailverdict.security

import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect

/**
 * While shown, the window takes part in no screenshot, screen recording or list of recent apps: a Mail Key is on it. Off
 * ([active] false) in a fixture run, whose key is invented and whose pictures are wanted.
 */
@Composable
fun SecureWindow(active: Boolean) {
    val window = LocalActivity.current?.window
    DisposableEffect(window, active) {
        if (active) window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { if (active) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}
