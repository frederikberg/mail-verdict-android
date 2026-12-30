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
import com.frederikberg.mailverdict.actions.CollectQueueNotices
import com.frederikberg.mailverdict.contract.AccountResponse
import com.frederikberg.mailverdict.contract.SpamReviewItem
import com.frederikberg.mailverdict.kit.actions.IntentRequest
import com.frederikberg.mailverdict.kit.actions.TriageAction
import com.frederikberg.mailverdict.kit.actions.TriageRequests
import com.frederikberg.mailverdict.kit.api.listAccounts
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.maillist.mailArea
import kotlinx.coroutines.launch

/** The spam review queue wired to its store; a row opens the reader paging through the queue. */
@Composable
fun SpamReviewRoute(
    graph: AppGraph,
    connection: Connection,
    onBack: () -> Unit,
    onOpen: (SpamReviewItem) -> Unit,
    onOpenRules: () -> Unit = {},
) {
    val resources = LocalResources.current
    val store = remember(connection) { graph.spamReviewStore(connection) }
    val state by store.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var deciding by remember { mutableStateOf(emptySet<String>()) }
    var accounts by remember(connection) { mutableStateOf(emptyList<AccountResponse>()) }
    val accountNames = remember(accounts) { accounts.associate { it.id to it.name } }
    // A ruling that moves the mail is one of the app's mail actions: it is undone, and refused, like any other.
    val actions = remember(connection) { graph.mailArea(connection).actions }
    CollectQueueNotices(actions.notices, snackbar, actions::undo) { actions.retry(listOf(it)) }
    LaunchedEffect(store) { store.load() }
    LaunchedEffect(connection) {
        accounts = runCatching { connection.api.listAccounts() }.getOrDefault(emptyList())
    }

    SpamReviewScreen(
        state = state,
        accountNames = accountNames,
        deciding = deciding,
        snackbar = snackbar,
        switchedOff = accounts.isNotEmpty() && accounts.none { it.spamEnabled },
        callbacks =
            SpamReviewCallbacks(
                onBack = onBack,
                onRetry = { scope.launch { store.load() } },
                onOpen = onOpen,
                onOpenRules = onOpenRules,
                onDecide = { item, isSpam ->
                    if (isSpam != item.isJunk) {
                        val action = if (isSpam) TriageAction.Spam else TriageAction.NotSpam
                        actions.enqueue(
                            IntentRequest(
                                item.accountId,
                                action,
                                listOf(item.messageId),
                                originFolderIds = mapOf(item.messageId to item.folderId),
                            ),
                            undoNotice = TriageRequests.undoNotice(action),
                        )
                        store.ruled(item.messageId)
                    } else if (item.messageId !in deciding) {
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
