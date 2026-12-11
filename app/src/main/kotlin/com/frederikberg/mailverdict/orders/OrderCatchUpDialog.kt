package com.frederikberg.mailverdict.orders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.AccountResponse
import com.frederikberg.mailverdict.kit.api.listAccounts
import com.frederikberg.mailverdict.kit.net.ApiClient
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.orders.OrderCatchUp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * "Look through recent mail": pick an account that collects orders and a number of days, see how many
 * mails the model would read, then start. A changed choice clears the count, so Start always runs what
 * the preview counted.
 */
@Composable
fun OrderCatchUpDialog(
    api: ApiClient,
    onDismiss: () -> Unit,
) {
    val catchUp = remember(api) { OrderCatchUp(api) }
    val scope = rememberCoroutineScope()
    var accounts by remember { mutableStateOf<List<AccountResponse>?>(null) }
    var accountId by remember { mutableStateOf<String?>(null) }
    var daysText by remember { mutableStateOf(OrderCatchUp.DEFAULT_DAYS.toString()) }
    var preview by remember { mutableStateOf<Int?>(null) }
    var queued by remember { mutableStateOf<Int?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    val days = daysText.toIntOrNull()?.takeIf { it in 1..OrderCatchUp.MAX_DAYS }

    LaunchedEffect(api) {
        try {
            val eligible = OrderCatchUp.eligible(api.listAccounts())
            accounts = eligible
            accountId = eligible.singleOrNull()?.id
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiError) {
            accounts = emptyList()
            error = e.userMessage
        }
    }

    fun run(block: suspend () -> Unit) {
        working = true
        error = null
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiError) {
                error = e.userMessage
            } finally {
                working = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.orders_catch_up_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.orders_catch_up_explain), style = MaterialTheme.typography.bodyMedium)
                val list = accounts
                when {
                    list == null -> CircularProgressIndicator()
                    list.isEmpty() && error == null -> Text(stringResource(R.string.orders_catch_up_no_account))
                    list.size > 1 ->
                        list.forEach { account ->
                            Row(
                                Modifier.fillMaxWidth().selectable(account.id == accountId) {
                                    accountId = account.id
                                    preview = null
                                    queued = null
                                },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = account.id == accountId, onClick = null)
                                Text(listOfNotNull(account.emoji, account.name).joinToString(" "))
                            }
                        }
                    else -> Text(list.single().name, style = MaterialTheme.typography.titleSmall)
                }
                if (!list.isNullOrEmpty()) {
                    OutlinedTextField(
                        value = daysText,
                        onValueChange = {
                            daysText = it.filter(Char::isDigit).take(3)
                            preview = null
                            queued = null
                        },
                        label = { Text(stringResource(R.string.orders_catch_up_days)) },
                        supportingText = {
                            if (days ==
                                null
                            ) {
                                Text(stringResource(R.string.orders_catch_up_days_range, OrderCatchUp.MAX_DAYS))
                            }
                        },
                        isError = days == null,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.testTag("orders-catch-up-days"),
                    )
                }
                preview?.takeIf { queued == null }?.let {
                    Text(pluralStringResource(R.plurals.orders_catch_up_preview, it, it))
                }
                queued?.let { Text(pluralStringResource(R.plurals.orders_catch_up_queued, it, it)) }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            val account = accountId
            when {
                queued != null || account == null || days == null -> Unit
                preview == null ->
                    TextButton(
                        enabled = !working,
                        onClick = { run { preview = catchUp.preview(account, days) } },
                        modifier = Modifier.testTag("orders-catch-up-preview"),
                    ) { Text(stringResource(R.string.orders_catch_up_preview_action)) }
                else ->
                    TextButton(
                        enabled = !working,
                        onClick = { run { queued = catchUp.start(account, days) } },
                        modifier = Modifier.testTag("orders-catch-up-start"),
                    ) { Text(stringResource(R.string.orders_catch_up_start)) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.orders_close_dialog)) } },
    )
}
