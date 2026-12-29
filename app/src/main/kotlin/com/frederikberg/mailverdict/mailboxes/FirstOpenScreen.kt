package com.frederikberg.mailverdict.mailboxes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.ai.AiProviderQuestion
import com.frederikberg.mailverdict.ai.AiProvidersUi
import com.frederikberg.mailverdict.ai.rememberAiProviders
import com.frederikberg.mailverdict.assistant.AssistantSetupTags
import com.frederikberg.mailverdict.assistant.MailAddressFields
import com.frederikberg.mailverdict.assistant.rememberMailSetup
import com.frederikberg.mailverdict.kit.assistant.setsUpAccounts
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.nav.rememberAssistantState

object FirstOpenTags {
    const val BY_HAND_ONLY = "first-open-by-hand-only"
}

/**
 * What the overview shows a person with no mail account: the address field that opens the assistant's
 * setup chat ([onCreated] gets the chat), or, where the assistant is known not to set accounts up, the
 * way to the account form ([onByHand]).
 */
@Composable
fun FirstOpenRoute(
    graph: AppGraph,
    connection: Connection,
    onOpenSettings: () -> Unit,
    onCreated: (chatId: String) -> Unit,
    onByHand: () -> Unit,
) {
    val assistant = rememberAssistantState(graph, connection)
    val setup = rememberMailSetup(graph, connection, onCreated)
    FirstOpenScreen(
        ai = rememberAiProviders(graph, connection),
        email = setup.email,
        working = setup.working,
        error = setup.error,
        byHandOnly = assistant != null && !assistant.setsUpAccounts,
        onEmail = setup.onEmail,
        onConnect = setup.onConnect,
        onByHand = onByHand,
        onOpenSettings = onOpenSettings,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FirstOpenScreen(
    email: String,
    working: Boolean,
    error: String?,
    byHandOnly: Boolean,
    onEmail: (String) -> Unit,
    onConnect: () -> Unit,
    onByHand: () -> Unit,
    onOpenSettings: () -> Unit,
    ai: AiProvidersUi? = null,
) {
    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.mailboxes_title)) },
                actions = {
                    IconButton(onClick = onOpenSettings, modifier = Modifier.testTag(MailboxesTags.SETTINGS)) {
                        Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.mailboxes_settings))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ai?.let { AiProviderQuestion(it) }
            if (byHandOnly) {
                Text(stringResource(R.string.mailboxes_no_accounts), style = MaterialTheme.typography.bodyMedium)
                Button(onClick = onByHand, modifier = Modifier.fillMaxWidth().testTag(FirstOpenTags.BY_HAND_ONLY)) {
                    Text(stringResource(R.string.first_open_add_by_hand))
                }
            } else {
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { focus.requestFocus() }
                MailAddressFields(
                    email,
                    working,
                    error,
                    onEmail,
                    onConnect,
                    stringResource(R.string.first_open_email),
                    stringResource(R.string.first_open_help),
                    stringResource(R.string.first_open_continue),
                    fieldModifier = Modifier.focusRequester(focus),
                )
                TextButton(onClick = onByHand, modifier = Modifier.testTag(AssistantSetupTags.MANUAL)) {
                    Text(stringResource(R.string.assistant_setup_manual))
                }
            }
        }
    }
}
