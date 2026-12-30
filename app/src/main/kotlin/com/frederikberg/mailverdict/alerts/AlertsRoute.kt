package com.frederikberg.mailverdict.alerts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.kit.alerts.AlertKinds
import com.frederikberg.mailverdict.kit.alerts.AlertsStore
import com.frederikberg.mailverdict.kit.push.PushPayload
import com.frederikberg.mailverdict.kit.push.PushStatus
import com.frederikberg.mailverdict.kit.push.PushTarget
import com.frederikberg.mailverdict.launch.LaunchTarget
import com.frederikberg.mailverdict.push.PushNotifier
import kotlinx.coroutines.launch

@Composable
fun AlertsRoute(
    graph: AppGraph,
    store: AlertsStore,
    onOpenMessage: (messageId: String) -> Unit,
    onOpenChat: (chatId: String) -> Unit,
    onOpenWaitingDevice: () -> Unit,
    onOpenPushSettings: () -> Unit,
    onBack: () -> Unit,
    onOpenUnsent: (outboxId: String) -> Unit = {},
    /** Messages sent or saved from this phone, which offer no Open any more. */
    answered: Set<String> = emptySet(),
) {
    val context = LocalContext.current.applicationContext
    val notifier = remember { PushNotifier(context) }
    val scope = rememberCoroutineScope()
    val state by store.state.collectAsState()
    val pushStatus by graph.push.status.collectAsState()

    LaunchedEffect(store) {
        store.load()
        graph.push.refresh()
    }

    AlertsScreen(
        state = state,
        answered = answered,
        showPushBanner =
            pushStatus.let {
                it !is PushStatus.Registered &&
                    it !is PushStatus.Loading &&
                    it !is PushStatus.ServerUnavailable
            },
        callbacks =
            AlertsCallbacks(
                onBack = onBack,
                onOpen = { alert ->
                    scope.launch {
                        // It is answered with the device, not by having been read.
                        if (alert.kind == AlertKinds.DEVICE_APPROVAL) {
                            onOpenWaitingDevice()
                            return@launch
                        }
                        val messageId = store.open(alert)
                        notifier.cancel(alert.id)
                        if (messageId != null) {
                            onOpenMessage(messageId)
                            return@launch
                        }
                        // An alert of a chat waiting for its answer opens that chat.
                        PushPayload.chatIdOf(alert.url)?.let(onOpenChat)
                        // Anywhere else its link leads is a notification tap's way there.
                        val page = PushPayload(url = alert.url, kind = alert.kind).target
                        if (page != PushTarget.Alerts && page !is PushTarget.Chat) {
                            graph.deepLinks.offer(LaunchTarget.Notification(page))
                        }
                    }
                },
                onDismiss = { alert ->
                    scope.launch {
                        store.dismiss(alert.id)
                        notifier.cancel(alert.id)
                    }
                },
                onDismissAll = { system ->
                    scope.launch { if (system) store.dismissAllSystem() else store.dismissAllMail() }
                },
                onAcknowledge = { notification -> scope.launch { store.acknowledge(notification) } },
                onOpenPushSettings = onOpenPushSettings,
                onOpenUnsent = onOpenUnsent,
            ),
    )
}
