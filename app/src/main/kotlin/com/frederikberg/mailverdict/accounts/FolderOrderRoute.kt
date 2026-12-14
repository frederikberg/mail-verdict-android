package com.frederikberg.mailverdict.accounts

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.frederikberg.mailverdict.kit.accounts.FolderOrderStore
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import kotlinx.coroutines.launch

/** The folder order screen wired to its store; a refused change is said in a snackbar. */
@Composable
fun FolderOrderRoute(
    store: FolderOrderStore,
    onBack: () -> Unit,
) {
    val state by store.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(store) { store.load() }

    fun run(block: suspend () -> WriteOutcome) {
        scope.launch {
            val outcome = block()
            if (outcome is WriteOutcome.Failed) snackbar.showSnackbar(outcome.message)
        }
    }

    FolderOrderScreen(
        state = state,
        snackbar = snackbar,
        callbacks =
            FolderOrderCallbacks(
                onBack = onBack,
                onRetry = { scope.launch { store.load() } },
                onMove = { folderId, toIndex -> run { store.move(folderId, toIndex) } },
                onVisible = { folderId, visible -> run { store.setVisible(folderId, visible) } },
                onAi = { folderId, enabled -> run { store.setAiEnabled(folderId, enabled) } },
            ),
    )
}
