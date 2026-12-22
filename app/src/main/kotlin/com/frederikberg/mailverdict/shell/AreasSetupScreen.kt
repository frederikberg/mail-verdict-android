package com.frederikberg.mailverdict.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.assistant.assistantChatsStore
import com.frederikberg.mailverdict.kit.assistant.setsUpAccounts
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.kit.shell.AreasSetupOffer

object AreasSetupTags {
    const val SCREEN = "areas-setup"
    const val ASSISTANT = "areas-setup-assistant"
    const val WEB = "areas-setup-web"
    const val NOT_INTERESTED = "areas-setup-not-interested"
}

/**
 * The set-up page wired: the assistant's set-up chat where the assistant can set accounts up, MailVerdict on
 * the web otherwise, and "Not interested" while the row is still on Mailboxes.
 */
@Composable
fun AreasSetupRoute(
    graph: AppGraph,
    connection: Connection,
    onBack: () -> Unit,
    onSetUpWithAssistant: () -> Unit,
) {
    val assistant = remember(connection) { graph.assistantChatsStore(connection) }
    LaunchedEffect(assistant) { assistant.refreshState() }
    val assistantState by assistant.state.collectAsState()
    val shell by graph.shell.state.collectAsState()
    val uri = LocalUriHandler.current
    AreasSetupScreen(
        offer = AreasSetupOffer.make(assistantState.assistant.setsUpAccounts, connection.serverUrl),
        onBack = onBack,
        onSetUpWithAssistant = onSetUpWithAssistant,
        onOpenWeb = { uri.openUri(it) },
        onNotInterested =
            if (shell.showsSetupRow) {
                {
                    graph.shell.dismissSetupRow()
                    onBack()
                }
            } else {
                null
            },
    )
}

/**
 * What a person without a calendar server sees, from the row on Mailboxes or from Settings: what the two areas
 * are, and one way to connect a server that always has something to press. [onNotInterested] is null where
 * there is nothing left to put away.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AreasSetupScreen(
    offer: AreasSetupOffer,
    onBack: () -> Unit,
    onSetUpWithAssistant: () -> Unit,
    onOpenWeb: (String) -> Unit,
    onNotInterested: (() -> Unit)?,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
        modifier = Modifier.testTag(AreasSetupTags.SCREEN),
    ) { padding ->
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 32.dp, vertical = 24.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .size(80.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(24.dp)),
            ) {
                Icon(
                    painterResource(R.drawable.ic_shell_calendar),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(40.dp),
                )
            }
            Spacer(Modifier.height(20.dp))
            Text(
                stringResource(R.string.areas_setup_title),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.areas_setup_text),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(28.dp))
            Offer(offer, onSetUpWithAssistant, onOpenWeb)
            if (onNotInterested != null) {
                Spacer(Modifier.height(24.dp))
                TextButton(onClick = onNotInterested, modifier = Modifier.testTag(AreasSetupTags.NOT_INTERESTED)) {
                    Text(stringResource(R.string.areas_setup_not_interested))
                }
                Text(
                    stringResource(R.string.areas_setup_not_interested_text),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun Offer(
    offer: AreasSetupOffer,
    onSetUpWithAssistant: () -> Unit,
    onOpenWeb: (String) -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        when (offer) {
            AreasSetupOffer.Assistant -> {
                Button(
                    onClick = onSetUpWithAssistant,
                    modifier = Modifier.fillMaxWidth().testTag(AreasSetupTags.ASSISTANT),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_launch_assistant),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.areas_setup_assistant))
                }
                Hint(R.string.areas_setup_assistant_hint)
            }
            is AreasSetupOffer.Web -> {
                Button(
                    onClick = { onOpenWeb(offer.url) },
                    modifier = Modifier.fillMaxWidth().testTag(AreasSetupTags.WEB),
                ) { Text(stringResource(R.string.areas_setup_web)) }
                Hint(R.string.areas_setup_web_hint)
            }
            AreasSetupOffer.Unavailable -> Hint(R.string.areas_setup_unavailable)
        }
    }
}

@Composable
private fun Hint(text: Int) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}
