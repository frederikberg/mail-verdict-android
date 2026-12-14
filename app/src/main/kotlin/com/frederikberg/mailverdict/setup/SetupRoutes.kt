package com.frederikberg.mailverdict.setup

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.frederikberg.mailverdict.kit.settings.AccountOrderStore
import com.frederikberg.mailverdict.kit.settings.UnifiedSetupStore
import kotlinx.coroutines.launch

/** The unified views screen wired to its store. */
@Composable
fun UnifiedViewsRoute(
    store: UnifiedSetupStore,
    onBack: () -> Unit,
) {
    val state by store.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(store) { store.load() }
    UnifiedViewsScreen(
        state = state,
        snackbar = snackbar,
        callbacks =
            UnifiedViewsCallbacks(
                onBack = onBack,
                onRetry = { scope.launch { store.load() } },
                create = store::createView,
                rename = store::renameView,
                setEmoji = store::setViewEmoji,
                delete = store::deleteView,
                move = store::moveView,
                toggleFolderView = store::toggleFolderView,
            ),
    )
}

/** The account order screen wired to its store. */
@Composable
fun AccountOrderRoute(
    store: AccountOrderStore,
    onBack: () -> Unit,
) {
    val state by store.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(store) { store.load() }
    AccountOrderScreen(
        state = state,
        snackbar = snackbar,
        callbacks =
            AccountOrderCallbacks(
                onBack = onBack,
                onRetry = { scope.launch { store.load() } },
                move = store::move,
            ),
    )
}
