package com.frederikberg.mailverdict.security

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.kit.unlock.DeviceSetupStore
import com.frederikberg.mailverdict.kit.unlock.SetupStep
import kotlinx.coroutines.launch

/** The set-up wired to its store. What a tap starts runs in the app's scope: a rotation in the middle changes nothing. */
@Composable
fun DeviceSetupRoute(
    graph: AppGraph,
    setup: DeviceSetupStore,
    serverUrl: String,
) {
    val state by setup.state.collectAsState()
    val typing = viewModel<MailKeyTyping>(key = "device-setup")
    val step = state.step
    LaunchedEffect(step::class) { typing.text = "" }
    SecureWindow(
        active = !graph.fixtureMode && (step is SetupStep.ShowingMailKey || step is SetupStep.EnteringMailKey),
    )

    fun run(work: suspend DeviceSetupStore.() -> Unit): () -> Unit = { graph.appScope.launch { setup.work() } }
    val submit = { text: String ->
        graph.appScope.launch {
            if (setup.state.value.step is SetupStep.ShowingMailKey) setup.check(text) else setup.enter(text)
        }
        Unit
    }
    DeviceSetupScreen(
        state = state,
        typing = typing,
        keeping =
            rememberMailKeyKeeping(
                (step as? SetupStep.ShowingMailKey)?.mailKey,
                state.account.orEmpty(),
                serverUrl,
                setup::kept,
            ),
        filling =
            rememberMailKeyFilling {
                typing.text = it
                submit(it)
            },
        callbacks =
            DeviceSetupCallbacks(
                onSignOut = graph.session::signOut,
                onRetry = run { start() },
                onCheck = { submit(typing.text) },
                onContinue = run { finishWithMailKey() },
                onKeepEarlierKey = setup::keepEarlierShownKey,
                onUseAi = setup::useAi,
                onSetUpHere = run { setUpHere() },
                onAskAnotherDevice = run { askAnotherDevice() },
                onStopWaiting = run { stopWaiting() },
                onUseMailKey = setup::chooseMailKey,
                onEnter = { submit(typing.text) },
                onChooseAgain = setup::chooseAgain,
                onNothingLeft = run { showWhatStartingOverMeans() },
                onStartOver = run { startOver() },
                onReopen = run { reopen() },
                onLeaveEarlier = run { leaveEarlier() },
            ),
    )
}
