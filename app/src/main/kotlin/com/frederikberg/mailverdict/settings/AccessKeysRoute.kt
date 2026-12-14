package com.frederikberg.mailverdict.settings

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.kit.settings.AccessKeysStore
import kotlinx.coroutines.launch

/** The person's access keys, kept in step with the server's `access_key.changed` events for as long as the connection lasts. */
fun AppGraph.accessKeysStore(connection: Connection): AccessKeysStore =
    connectionStores.get(connection, AccessKeysStore::class) { scope ->
        AccessKeysStore(connection.api, scope).also { it.follow(connection.liveEventHub.events) }
    }

/** The access keys screen wired to its store; a refused sign-out is said in a snackbar. */
@Composable
fun AccessKeysRoute(
    store: AccessKeysStore,
    onBack: () -> Unit,
) {
    val state by store.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(store) { store.load() }
    AccessKeysScreen(
        state = state,
        snackbar = snackbar,
        callbacks =
            AccessKeysCallbacks(
                onBack = onBack,
                onRetry = { scope.launch { store.load() } },
                onSignOut = { key ->
                    scope.launch {
                        val outcome = store.signOut(key)
                        if (outcome is WriteOutcome.Failed) snackbar.showSnackbar(outcome.message)
                    }
                },
            ),
    )
}
