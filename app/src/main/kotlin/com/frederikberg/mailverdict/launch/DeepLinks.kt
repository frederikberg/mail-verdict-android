package com.frederikberg.mailverdict.launch

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A destination the app was asked to open from outside (a notification tap, a mailto link, a shortcut
 * or a Quick Settings tile) and has not yet shown. The activity offers it, whichever screen is on top
 * consumes it once, so a rotation or a recreated activity never replays it, and a target offered while
 * signed out waits for the sign-in.
 */
class DeepLinks {
    private val _pending = MutableStateFlow<LaunchTarget?>(null)
    val pending: StateFlow<LaunchTarget?> = _pending.asStateFlow()

    fun offer(target: LaunchTarget?) {
        if (target != null) _pending.value = target
    }

    fun consume(target: LaunchTarget) {
        _pending.value = _pending.value.takeIf { it != target }
    }
}
