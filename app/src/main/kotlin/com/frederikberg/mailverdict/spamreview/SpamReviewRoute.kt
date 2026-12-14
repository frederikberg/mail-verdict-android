package com.frederikberg.mailverdict.spamreview

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.SpamReviewItem
import com.frederikberg.mailverdict.kit.api.listAccounts
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import com.frederikberg.mailverdict.kit.session.Connection
import kotlinx.coroutines.launch

/** The spam review queue wired to its store; a row opens the reader paging through the queue. */
@Composable
fun SpamReviewRoute(
    graph: AppGraph,
    connection: Connection,
    onBack: () -> Unit,
    onOpen: (SpamReviewItem) -> Unit,
) {
    val resources = LocalResources.current
    val store = remember(connection) { graph.spamReviewStore(connection) }
    val state by store.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var deciding by remember { mutableStateOf(emptySet<String>()) }
    var accountNames by remember(connection) { mutableStateOf(emptyMap<String, String>()) }
    LaunchedEffect(store) { store.load() }
    LaunchedEffect(connection) {
        accountNames =
            runCatching { connection.api.listAccounts().associate { it.id to it.name } }.getOrDefault(emptyMap())
    }

    SpamReviewScreen(
        state = state,
        accountNames = accountNames,
        deciding = deciding,
        snackbar = snackbar,
        callbacks =
            SpamReviewCallbacks(
                onBack = onBack,
                onRetry = { scope.launch { store.load() } },
                onOpen = onOpen,
                onDecide = { item, isSpam ->
                    if (item.messageId !in deciding) {
                        deciding = deciding + item.messageId
                        scope.launch {
                            val outcome = store.decide(item, isSpam)
                            deciding = deciding - item.messageId
                            if (outcome is WriteOutcome.Failed) {
                                snackbar.showSnackbar(
                                    resources.getString(R.string.spamreview_decide_failed, outcome.message),
                                )
                            }
                        }
                    }
                },
                onDecideAll = { isSpam ->
                    scope.launch {
                        val result = store.decideAll(isSpam)
                        val message =
                            when {
                                result.failed > 0 ->
                                    resources.getString(
                                        if (isSpam) {
                                            R.string.spamreview_bulk_spam_failed
                                        } else {
                                            R.string.spamreview_bulk_not_spam_failed
                                        },
                                        result.failed,
                                        result.attempted,
                                    )
                                else ->
                                    resources.getQuantityString(
                                        if (isSpam) {
                                            R.plurals.spamreview_bulk_spam_done
                                        } else {
                                            R.plurals.spamreview_bulk_not_spam_done
                                        },
                                        result.succeeded,
                                        result.succeeded,
                                    )
                            }
                        snackbar.showSnackbar(message)
                    }
                },
                onLoadMore = { scope.launch { store.loadMore() } },
            ),
    )
}
