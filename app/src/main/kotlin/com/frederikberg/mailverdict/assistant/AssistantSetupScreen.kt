package com.frederikberg.mailverdict.assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.ChatCreateRequest
import com.frederikberg.mailverdict.contract.ChatStarter
import com.frederikberg.mailverdict.contract.ChatStarterKind
import com.frederikberg.mailverdict.kit.session.Connection
import com.frederikberg.mailverdict.ui.FormTextField
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.util.UUID

object AssistantSetupTags {
    const val EMAIL = "assistant-setup-email"
    const val CONNECT = "assistant-setup-connect"
    const val ERROR = "assistant-setup-error"
    const val MANUAL = "assistant-setup-manual"
    const val CALENDARS = "assistant-setup-calendars"
}

/** Step one of adding a mail account: the address typed so far and the call that opens the setup chat from it. */
class MailSetup(
    val email: String,
    val working: Boolean,
    val error: String?,
    val onEmail: (String) -> Unit,
    val onConnect: () -> Unit,
)

/**
 * The address alone opens a chat in which the assistant speaks first, says what the provider needs and
 * asks for the password in a key field; [onCreated] gets the chat's id.
 */
@Composable
fun rememberMailSetup(
    graph: AppGraph,
    connection: Connection,
    onCreated: (chatId: String) -> Unit,
): MailSetup {
    val store = remember(connection) { graph.assistantChatsStore(connection) }
    val scope = rememberCoroutineScope()
    var email by rememberSaveable { mutableStateOf("") }
    var clientId by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    return MailSetup(
        email = email,
        working = working,
        error = error,
        onEmail = {
            email = it
            clientId = UUID.randomUUID().toString()
        },
        onConnect = {
            working = true
            error = null
            scope.launch {
                val result =
                    store.open(
                        ChatCreateRequest(
                            starter = ChatStarter(ChatStarterKind.SetupMail, email = email.trim()),
                            timezone = ZoneId.systemDefault().id,
                            clientId = clientId,
                        ),
                    )
                working = false
                result.onSuccess { onCreated(it.id) }.onFailure { error = it.message }
            }
        },
    )
}

/**
 * Adding a mail account through the assistant ([rememberMailSetup]). Calendars and contacts start as a
 * chat the person opens in their own words.
 */
@Composable
fun AssistantSetupRoute(
    graph: AppGraph,
    connection: Connection,
    onBack: () -> Unit,
    onManual: () -> Unit,
    onCalendars: () -> Unit,
    onCreated: (chatId: String) -> Unit,
) {
    val setup = rememberMailSetup(graph, connection, onCreated)
    AssistantSetupScreen(
        email = setup.email,
        working = setup.working,
        error = setup.error,
        onEmail = setup.onEmail,
        onBack = onBack,
        onManual = onManual,
        onCalendars = onCalendars,
        onConnect = setup.onConnect,
    )
}

/** The address field, the button that starts the setup and what went wrong, shared by every screen that asks. */
@Composable
fun MailAddressFields(
    email: String,
    working: Boolean,
    error: String?,
    onEmail: (String) -> Unit,
    onConnect: () -> Unit,
    label: String,
    help: String,
    connectLabel: String,
    modifier: Modifier = Modifier,
    fieldModifier: Modifier = Modifier,
) {
    val ready = !working && '@' in email
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FormTextField(
            email,
            onEmail,
            label,
            AssistantSetupTags.EMAIL,
            modifier = fieldModifier,
            keyboardType = KeyboardType.Email,
            supporting = help,
            enabled = !working,
            onDone = { if (ready) onConnect() },
        )
        Button(
            onClick = onConnect,
            enabled = ready,
            modifier = Modifier.fillMaxWidth().testTag(AssistantSetupTags.CONNECT),
        ) {
            if (working) {
                CircularProgressIndicator(
                    Modifier.padding(2.dp),
                )
            } else {
                Text(connectLabel)
            }
        }
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag(AssistantSetupTags.ERROR))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssistantSetupScreen(
    email: String,
    working: Boolean,
    error: String?,
    onEmail: (String) -> Unit,
    onBack: () -> Unit,
    onManual: () -> Unit,
    onCalendars: () -> Unit,
    onConnect: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.assistant_setup_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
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
            Text(stringResource(R.string.assistant_setup_intro), style = MaterialTheme.typography.bodyMedium)
            MailAddressFields(
                email,
                working,
                error,
                onEmail,
                onConnect,
                stringResource(R.string.assistant_setup_email),
                stringResource(R.string.assistant_setup_email_help),
                stringResource(R.string.assistant_setup_connect),
            )
            TextButton(onClick = onManual, modifier = Modifier.testTag(AssistantSetupTags.MANUAL)) {
                Text(stringResource(R.string.assistant_setup_manual))
            }
            TextButton(onClick = onCalendars, modifier = Modifier.testTag(AssistantSetupTags.CALENDARS)) {
                Text(stringResource(R.string.assistant_setup_calendars))
            }
        }
    }
}
