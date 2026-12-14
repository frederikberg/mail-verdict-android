package com.frederikberg.mailverdict.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.kit.net.WriteOutcome
import com.frederikberg.mailverdict.kit.settings.AccountOrderState
import com.frederikberg.mailverdict.ui.DragGrip
import com.frederikberg.mailverdict.ui.ReorderableList
import kotlinx.coroutines.launch

object AccountOrderTags {
    const val LIST = "account-order-list"
    const val ERROR = "account-order-error"
    const val SINGLE = "account-order-single"

    fun row(id: String) = "account-order:$id"

    fun grip(id: String) = "account-order-grip:$id"
}

class AccountOrderCallbacks(
    val onBack: () -> Unit,
    val onRetry: () -> Unit,
    val move: suspend (accountId: String, to: Int) -> WriteOutcome,
)

/** The order every list of accounts shows, one setting for the whole instance, saved when a drag ends. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountOrderScreen(
    state: AccountOrderState,
    snackbar: SnackbarHostState,
    callbacks: AccountOrderCallbacks,
) {
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.account_order_title)) },
                navigationIcon = {
                    IconButton(onClick = callbacks.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        ReorderableList(
            items = state.accounts,
            key = { it.id },
            onMove = { from, to ->
                scope.launch {
                    val outcome = callbacks.move(state.accounts[from].id, to)
                    if (outcome is WriteOutcome.Failed) {
                        snackbar.showSnackbar(resources.getString(R.string.account_order_not_saved, outcome.message))
                    }
                }
            },
            moveUpLabel = stringResource(R.string.account_order_move_up),
            moveDownLabel = stringResource(R.string.account_order_move_down),
            modifier = Modifier.padding(padding).fillMaxSize().testTag(AccountOrderTags.LIST),
            header = {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.account_order_intro),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    state.errorMessage?.let { message ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.testTag(AccountOrderTags.ERROR),
                        ) {
                            Text(
                                stringResource(R.string.account_order_error, message),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = callbacks.onRetry,
                            ) { Text(stringResource(R.string.account_order_retry)) }
                        }
                    }
                    if (state.isLoading && !state.hasLoaded) {
                        Box(
                            Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) { CircularProgressIndicator() }
                    }
                    if (state.hasLoaded && state.accounts.size < 2) {
                        Text(
                            stringResource(R.string.account_order_single),
                            modifier = Modifier.testTag(AccountOrderTags.SINGLE),
                        )
                    }
                }
            },
        ) { account, reorder ->
            val name = account.name
            Column(Modifier.fillMaxWidth().testTag(AccountOrderTags.row(account.id))) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(start = 4.dp, end = 16.dp),
                ) {
                    DragGrip(
                        stringResource(R.string.account_order_move, name),
                        reorder,
                        Modifier.testTag(AccountOrderTags.grip(account.id)),
                    )
                    Text(account.emoji ?: "📧", style = MaterialTheme.typography.titleLarge)
                    Column(Modifier.padding(start = 8.dp, top = 8.dp, bottom = 8.dp)) {
                        Text(name, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            account.imapUser,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                HorizontalDivider()
            }
        }
    }
}
