package com.frederikberg.mailverdict.settings

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The writes of a settings screen. They run in [scope], which outlives the screen: a field is written as the person goes
 * back, and that must not end with the screen. A refusal is said on the screen, or by [onRefusedLater] once it is gone.
 */
class SettingWrites(
    private val scope: CoroutineScope,
    private val onRefusedLater: (String) -> Unit = {},
) {
    private var shown = true

    fun write(
        snackbar: SnackbarHostState,
        change: suspend () -> WriteOutcome,
    ) {
        scope.launch {
            val outcome = change()
            if (outcome is WriteOutcome.Failed) {
                if (shown) snackbar.showSnackbar(outcome.message) else onRefusedLater(outcome.message)
            }
        }
    }

    internal fun left() {
        shown = false
    }
}

@Composable
fun rememberSettingWrites(
    scope: CoroutineScope = rememberCoroutineScope(),
    onRefusedLater: (String) -> Unit = {},
): SettingWrites {
    val writes = remember(scope) { SettingWrites(scope, onRefusedLater) }
    DisposableEffect(writes) { onDispose { writes.left() } }
    return writes
}
