package com.frederikberg.mailverdict.accounts

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.frederikberg.mailverdict.kit.accounts.ImageExceptionsStore
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import kotlinx.coroutines.launch

/** The image exceptions screen wired to its store; a refused removal is said in a snackbar. */
@Composable
fun ImageExceptionsRoute(
    store: ImageExceptionsStore,
    onBack: () -> Unit,
) {
    val state by store.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(store) { store.load() }
    ImageExceptionsScreen(
        state = state,
        snackbar = snackbar,
        callbacks =
            ImageExceptionsCallbacks(
                onBack = onBack,
                onRetry = { scope.launch { store.load() } },
                onRemove = { exception ->
                    scope.launch {
                        val outcome = store.delete(exception)
                        if (outcome is WriteOutcome.Failed) snackbar.showSnackbar(outcome.message)
                    }
                },
            ),
    )
}
