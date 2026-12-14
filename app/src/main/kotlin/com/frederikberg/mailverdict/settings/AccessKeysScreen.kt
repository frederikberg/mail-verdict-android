package com.frederikberg.mailverdict.settings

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.AccessKeyResponse
import com.frederikberg.mailverdict.contract.AccessMode
import com.frederikberg.mailverdict.kit.settings.AccessKeyState
import com.frederikberg.mailverdict.kit.settings.AccessKeyWording
import com.frederikberg.mailverdict.kit.settings.AccessKeysState
import com.frederikberg.mailverdict.ui.StatusChip

object AccessKeysTags {
    const val LIST = "access-keys-list"
    const val EMPTY = "access-keys-empty"
    const val ERROR = "access-keys-error"
    const val CONFIRM = "access-keys-confirm"

    fun row(subject: String) = "access-key:$subject"

    fun signOut(subject: String) = "access-key-sign-out:$subject"
}

class AccessKeysCallbacks(
    val onBack: () -> Unit,
    val onRetry: () -> Unit,
    val onSignOut: (AccessKeyResponse) -> Unit,
)

/**
 * The agents, scripts and other clients that sign in as the person, what each may do in plain words, and
 * ending one. A key with full access is marked in red so it cannot be taken for a limited one. Attaching a
 * key and changing what it may do stay on the web.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccessKeysScreen(
    state: AccessKeysState,
    snackbar: SnackbarHostState,
    callbacks: AccessKeysCallbacks,
) {
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    val confirming = state.keys.firstOrNull { it.subject == target }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.access_keys_title)) },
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
                stringResource(R.string.access_keys_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
            state.errorMessage?.let {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag(AccessKeysTags.ERROR),
                ) {
                    Text(
                        stringResource(R.string.access_keys_error, it),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = callbacks.onRetry) { Text(stringResource(R.string.access_keys_retry)) }
                }
            }
            when {
                state.isLoading && state.keys.isEmpty() ->
                    CircularProgressIndicator(Modifier.padding(24.dp).align(Alignment.CenterHorizontally))
                state.hasLoaded && state.keys.isEmpty() ->
                    Text(
                        stringResource(R.string.access_keys_empty),
                        modifier = Modifier.padding(16.dp).testTag(AccessKeysTags.EMPTY),
                    )
                else ->
                    LazyColumn(Modifier.fillMaxSize().testTag(AccessKeysTags.LIST)) {
                        items(state.keys, key = { it.subject }) { key ->
                            AccessKeyLine(key, state.calendarNames) { target = key.subject }
                            HorizontalDivider()
                        }
                    }
            }
        }
    }
    if (confirming != null) {
        AlertDialog(
            onDismissRequest = { target = null },
            title = {
                Text(
                    stringResource(R.string.access_keys_confirm_title, AccessKeyWording.displayName(confirming)),
                )
            },
            text = { Text(AccessKeyWording.SIGN_OUT_CONSEQUENCE) },
            confirmButton = {
                TextButton(
                    onClick = {
                        target = null
                        callbacks.onSignOut(confirming)
                    },
                    modifier = Modifier.testTag(AccessKeysTags.CONFIRM),
                ) { Text(stringResource(R.string.access_keys_sign_out), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { target = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun AccessKeyLine(
    key: AccessKeyResponse,
    calendarNames: Map<String, String>,
    onSignOut: () -> Unit,
) {
    val signedOut = AccessKeyWording.state(key) == AccessKeyState.SignedOut
    val full = key.access == AccessMode.Full
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = 16.dp,
                    vertical = 12.dp,
                ).testTag(AccessKeysTags.row(key.subject)),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    AccessKeyWording.displayName(key),
                    style = MaterialTheme.typography.bodyLarge,
                    textDecoration = if (signedOut) TextDecoration.LineThrough else null,
                    color =
                        if (signedOut) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (full) {
                    StatusChip(stringResource(R.string.access_keys_full), true)
                } else {
                    StatusChip(stringResource(R.string.access_keys_limited), false)
                }
                if (signedOut) StatusChip(stringResource(R.string.access_keys_signed_out_chip), true)
            }
            if (full) {
                Text(
                    AccessKeyWording.FULL_ACCESS_NOTE,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            } else {
                val lines = AccessKeyWording.grantLines(key, calendarNames)
                (lines.ifEmpty { listOf(AccessKeyWording.NOTHING_GRANTED) }).forEach {
                    Text(it, style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    AccessKeyWording.SCOPED_EXCLUDES,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                AccessKeyWording.activityLine(key),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (AccessKeyWording.canSignOut(key)) {
            OutlinedButton(onClick = onSignOut, modifier = Modifier.testTag(AccessKeysTags.signOut(key.subject))) {
                Text(stringResource(R.string.access_keys_sign_out))
            }
        }
    }
}
