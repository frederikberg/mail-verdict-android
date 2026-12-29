package com.frederikberg.mailverdict.security

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.ai.rememberAiProviders
import com.frederikberg.mailverdict.contract.OperatorView
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.kit.unlock.SecurityStore
import com.frederikberg.mailverdict.kit.unlock.operatorView
import kotlinx.coroutines.launch

/** One per sign-in, so a Mail Key just made survives a rotation of the page that shows it. */
fun AppGraph.securityStore(connection: Connection): SecurityStore =
    connectionStores.get(connection, "security") { SecurityStore(connection.api, connection.prover) }

/** Settings > Security wired to its store, with the two pages about the Mail Key in its place while they are open. */
@Composable
fun SecurityRoute(
    graph: AppGraph,
    connection: Connection,
    onOpenOperatorView: () -> Unit,
    onBack: () -> Unit,
) {
    val store = remember(connection) { graph.securityStore(connection) }
    val state by store.state.collectAsState()
    val waysIn by connection.waysIn.state.collectAsState()
    val me by connection.me.me.collectAsState()
    val account = me?.let { it.email ?: it.displayName }.orEmpty()
    val typing = viewModel<MailKeyTyping>()
    var checking by rememberSaveable { mutableStateOf(false) }
    var kept by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(store) {
        launch { store.follow(connection.liveEventHub.events) }
        store.load()
        connection.aiProviders.load()
    }

    // What a tap starts goes on when the page is left: a removed device is removed.
    fun run(work: suspend SecurityStore.() -> Unit) {
        graph.appScope.launch { store.work() }
    }

    val mailKey = state.newMailKey
    SecureWindow(active = !graph.fixtureMode && (mailKey != null || checking))
    val keeping = rememberMailKeyKeeping(mailKey, account, connection.serverUrl) { kept = true }
    if (mailKey != null) {
        val mayLeave = kept || state.newMailKeyIsProven

        fun done() {
            kept = false
            typing.text = ""
            store.doneWithNewMailKey()
        }
        val filling =
            rememberMailKeyFilling {
                typing.text = it
                run { checkNewMailKey(it) }
            }
        BackHandler { if (mayLeave) done() }
        NewMailKeyScreen(
            mailKey,
            keeping,
            mayLeave,
            proof = {
                MailKeyProof(
                    account,
                    mailKey,
                    state.newMailKeyIsProven,
                    typing,
                    filling,
                    state.problem,
                    !state.isBusy,
                    onCheck = { run { checkNewMailKey(typing.text) } },
                )
            },
            onDone = ::done,
        )
        return
    }
    if (checking) {
        fun close() {
            checking = false
            typing.text = ""
            store.clearProblem()
        }

        fun check(text: String) = run { if (prove(text)) close() }
        val filling =
            rememberMailKeyFilling {
                typing.text = it
                check(it)
            }
        BackHandler(onBack = ::close)
        CheckMailKeyScreen(account, typing, filling, state, onCheck = { check(typing.text) }, onBack = ::close)
        return
    }
    val ai = rememberAiProviders(graph, connection)
    SecurityScreen(
        state = state,
        ai = ai.state,
        waiting = waysIn.waiting,
        callbacks =
            SecurityCallbacks(
                onBack = onBack,
                onRetry = { run { load() } },
                onCheckKey = {
                    store.clearProblem()
                    checking = true
                },
                onNewKey = {
                    kept = false
                    typing.text = ""
                    run { makeMailKey() }
                },
                onLetIn = connection.waysIn::askAgain,
                onRename = { device, name -> run { rename(device, name) } },
                onRemove = { run { remove(it) } },
                onRemoveLost = { run { removeLost(it) } },
                onChangeLocks = { run { changeLocks() } },
                onRemoveAgent = { run { remove(it) } },
                onOpenEarlier = graph.session::openEarlierMailbox,
                onOpenOperatorView = onOpenOperatorView,
                onAiAnswer = ai.onAnswer,
            ),
    )
}

/** Read each time the page opens: it follows the server, and says something else while the operator holds a key. */
@Composable
fun OperatorViewRoute(
    connection: Connection,
    onBack: () -> Unit,
) {
    var attempt by remember { mutableStateOf(0) }
    var answer by remember { mutableStateOf<Result<OperatorView>?>(null) }
    LaunchedEffect(connection, attempt) {
        answer = null
        answer = connection.api.operatorView()
    }
    OperatorViewScreen(
        view = answer?.getOrNull(),
        problem = (answer?.exceptionOrNull() as? ApiError)?.userMessage,
        onRetry = { attempt++ },
        onBack = onBack,
    )
}
