package com.frederikberg.mailverdict.accounts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.ImageExceptionResponse
import com.frederikberg.mailverdict.kit.accounts.ImageExceptionsState
import com.frederikberg.mailverdict.kit.format.MailFormat

object ImageExceptionsTags {
    const val LIST = "image-exceptions-list"
    const val EMPTY = "image-exceptions-empty"
    const val ERROR = "image-exceptions-error"

    fun row(id: String) = "image-exception:$id"

    fun remove(id: String) = "image-exception-remove:$id"
}

class ImageExceptionsCallbacks(
    val onBack: () -> Unit,
    val onRetry: () -> Unit,
    val onRemove: (ImageExceptionResponse) -> Unit,
)

/**
 * The senders and domains of one account whose remote images load without asking. They are added from the
 * reader's image banner; here they are looked over and removed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImageExceptionsScreen(
    state: ImageExceptionsState,
    snackbar: SnackbarHostState,
    callbacks: ImageExceptionsCallbacks,
) {
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.image_exceptions_title)) },
                navigationIcon = {
                    IconButton(onClick = callbacks.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text(
                stringResource(R.string.image_exceptions_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
            state.errorMessage?.let {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag(ImageExceptionsTags.ERROR),
                ) {
                    Text(
                        stringResource(R.string.image_exceptions_error, it),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = callbacks.onRetry) { Text(stringResource(R.string.image_exceptions_retry)) }
                }
            }
            when {
                state.isLoading && state.exceptions.isEmpty() ->
                    CircularProgressIndicator(Modifier.padding(24.dp).align(Alignment.CenterHorizontally))
                state.hasLoaded && state.exceptions.isEmpty() ->
                    Text(
                        stringResource(R.string.image_exceptions_empty),
                        modifier = Modifier.padding(16.dp).testTag(ImageExceptionsTags.EMPTY),
                    )
                else ->
                    LazyColumn(Modifier.fillMaxSize().testTag(ImageExceptionsTags.LIST)) {
                        items(state.exceptions, key = { it.id }) { exception ->
                            ExceptionLine(exception, callbacks.onRemove)
                            HorizontalDivider()
                        }
                    }
            }
        }
    }
}

@Composable
private fun ExceptionLine(
    exception: ImageExceptionResponse,
    onRemove: (ImageExceptionResponse) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(
                    start = 16.dp,
                    end = 4.dp,
                ).testTag(ImageExceptionsTags.row(exception.id)),
    ) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(exception.value, style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(
                    if (exception.type ==
                        "sender"
                    ) {
                        R.string.image_exceptions_sender
                    } else {
                        R.string.image_exceptions_domain
                    },
                ) + " · " + stringResource(R.string.image_exceptions_added, MailFormat.listDate(exception.createdAt)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(
            onClick = { onRemove(exception) },
            modifier = Modifier.testTag(ImageExceptionsTags.remove(exception.id)),
        ) {
            Icon(
                Icons.Default.Delete,
                contentDescription = stringResource(R.string.image_exceptions_remove, exception.value),
            )
        }
    }
}
