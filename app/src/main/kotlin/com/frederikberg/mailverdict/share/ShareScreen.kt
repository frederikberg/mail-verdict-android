package com.frederikberg.mailverdict.share

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.AccountResponse
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.kit.share.ApiShareBackend
import com.frederikberg.mailverdict.kit.share.ShareDestination
import com.frederikberg.mailverdict.kit.share.SharePhase
import com.frederikberg.mailverdict.kit.share.ShareState
import com.frederikberg.mailverdict.kit.share.ShareStore
import com.frederikberg.mailverdict.kit.share.SharedFiles
import kotlinx.coroutines.delay

object ShareTags {
    const val CLOSE = "share-close"
    const val ORDERS = "share-orders"
    const val RETRY = "share-retry"
    const val OPEN_APP = "share-open-app"

    fun account(id: String) = "share-account-$id"
}

/** How long the confirmation stays before the screen hands back to the app that shared. */
private const val DONE_MILLIS = 1_200L

/**
 * The share screen of one share, [shareId], kept across a recreated screen for as long as the sign-in
 * lasts. Its sending outlives the screen, so leaving it does not stop files already on their way; a
 * failure after the screen was left becomes a notification. [reopened] is a tap on that notification,
 * and [onGone] runs when the share it names no longer exists.
 */
@Composable
fun ShareRoute(
    graph: AppGraph,
    connection: Connection,
    shareId: String,
    reopened: Boolean,
    notifier: ShareFailureNotifier,
    read: () -> SharedFiles,
    onGone: () -> Unit,
    onClose: () -> Unit,
) {
    val key = "share:$shareId"
    if (reopened && remember(connection) { graph.connectionStores.find<ShareStore>(connection, key) } == null) {
        LaunchedEffect(Unit) { onGone() }
        return
    }
    val store =
        remember(connection, shareId) {
            graph.connectionStores.get(connection, key) { scope ->
                ShareStore(
                    ApiShareBackend(connection.api),
                    graph.preferences,
                    graph.preferences,
                    scope,
                    onUnattendedFailure = { notifier.show(shareId, it) },
                )
            }
        }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(store, lifecycle) {
        val observer =
            LifecycleEventObserver {
                _,
                _,
                ->
                store.setAttended(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
            }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            store.setAttended(false)
        }
    }
    LaunchedEffect(store) { store.start(read) }
    val state by store.state.collectAsState()
    if (state.phase is SharePhase.Sent) {
        LaunchedEffect(Unit) {
            delay(DONE_MILLIS)
            onClose()
        }
    }
    ShareScreen(state, onSend = { store.send(it) }, onClose = onClose)
}

/** Pick Orders or an account for a new draft, then watch the files go. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareScreen(
    state: ShareState,
    onSend: (ShareDestination) -> Unit,
    onClose: () -> Unit,
) {
    ShareFrame(onClose) {
        when (val phase = state.phase) {
            SharePhase.Reading -> Waiting(stringResource(R.string.share_reading))
            SharePhase.Choosing -> Chooser(state, onSend)
            is SharePhase.Sending -> Sending(phase)
            is SharePhase.Sent ->
                Outcome(
                    rememberVectorPainter(Icons.Default.CheckCircle),
                    stringResource(R.string.share_done),
                    sentMessage(phase.destination),
                )
            is SharePhase.Failed ->
                Outcome(
                    rememberVectorPainter(Icons.Default.Warning),
                    stringResource(R.string.share_failed),
                    phase.message,
                ) {
                    Button(onClick = { onSend(phase.destination) }, modifier = Modifier.testTag(ShareTags.RETRY)) {
                        Text(stringResource(R.string.share_retry))
                    }
                }
        }
    }
}

/** What a share opened without a sign-in shows: sending needs the app's own. */
@Composable
fun ShareNotSignedInScreen(
    onOpenApp: () -> Unit,
    onClose: () -> Unit,
) {
    ShareFrame(onClose) {
        Outcome(
            rememberVectorPainter(Icons.Default.Warning),
            stringResource(R.string.share_not_signed_in),
            stringResource(R.string.share_not_signed_in_help),
        ) {
            Button(onClick = onOpenApp, modifier = Modifier.testTag(ShareTags.OPEN_APP)) {
                Text(stringResource(R.string.share_open_app))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShareFrame(
    onClose: () -> Unit,
    content: @Composable () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                navigationIcon = {
                    IconButton(onClick = onClose, modifier = Modifier.testTag(ShareTags.CLOSE)) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.share_cancel))
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) { content() }
    }
}

@Composable
private fun Chooser(
    state: ShareState,
    onSend: (ShareDestination) -> Unit,
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
        if (state.previousAttemptDied) {
            Note(stringResource(R.string.share_previous_died), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
        state.items.forEach { item ->
            Text(
                item.name,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        state.refusal?.let { Help(it) }
        if (state.items.isEmpty()) return@Column
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Choice(
            painterResource(R.drawable.ic_launch_tickets),
            stringResource(R.string.share_add_to_orders),
            enabled = true,
            tag = ShareTags.ORDERS,
        ) { onSend(ShareDestination.Orders) }
        Help(stringResource(R.string.share_orders_help))
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Text(
            stringResource(R.string.share_new_mail_in),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        val accountsError = state.accountsError
        when {
            accountsError != null -> Help(accountsError)
            !state.accountsLoaded ->
                CircularProgressIndicator(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).size(24.dp))
            state.accounts.isEmpty() -> Help(stringResource(R.string.share_no_accounts))
        }
        val refusal = state.draftRefusal
        val pencil = rememberVectorPainter(Icons.Default.Edit)
        state.accounts.forEach { account ->
            Choice(pencil, title(account), enabled = refusal == null, tag = ShareTags.account(account.id)) {
                onSend(ShareDestination.Draft(account.id, account.name))
            }
        }
        Help(refusal ?: stringResource(R.string.share_draft_help))
    }
}

@Composable
private fun Choice(
    icon: Painter,
    label: String,
    enabled: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    val alpha = if (enabled) 1f else DISABLED_ALPHA
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .testTag(tag)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary.copy(alpha = alpha))
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Help(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

@Composable
private fun Note(
    text: String,
    modifier: Modifier,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Waiting(label: String) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator()
        Spacer(Modifier.size(16.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun Sending(phase: SharePhase.Sending) {
    val label =
        when (phase.destination) {
            ShareDestination.Orders ->
                stringResource(R.string.share_adding, minOf(phase.done + 1, phase.total), phase.total)
            is ShareDestination.Draft -> stringResource(R.string.share_saving_draft)
        }
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.size(16.dp))
        when (phase.destination) {
            ShareDestination.Orders ->
                LinearProgressIndicator(
                    progress = { phase.done.toFloat() / maxOf(phase.total, 1) },
                    modifier = Modifier.fillMaxWidth(),
                )
            is ShareDestination.Draft -> LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Outcome(
    icon: Painter,
    title: String,
    message: String,
    action: @Composable () -> Unit = {},
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        action()
    }
}

@Composable
private fun sentMessage(destination: ShareDestination): String =
    when (destination) {
        ShareDestination.Orders -> stringResource(R.string.share_sent_orders)
        is ShareDestination.Draft -> stringResource(R.string.share_sent_draft, destination.accountName)
    }

private fun title(account: AccountResponse): String =
    account.emoji?.takeIf { it.isNotEmpty() }?.let { "$it ${account.name}" } ?: account.name

private const val DISABLED_ALPHA = 0.38f
