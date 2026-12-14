package com.frederikberg.mailverdict.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.kit.settings.AdminField
import com.frederikberg.mailverdict.kit.settings.AdminProviders
import com.frederikberg.mailverdict.kit.settings.AdminSettingsCategory
import com.frederikberg.mailverdict.kit.settings.AdminSettingsForm
import com.frederikberg.mailverdict.kit.settings.AdminSettingsState
import com.frederikberg.mailverdict.kit.settings.AdminValue
import com.frederikberg.mailverdict.kit.settings.ProviderKeyStatus
import com.frederikberg.mailverdict.kit.settings.SettingsProvider
import com.frederikberg.mailverdict.ui.FormTextField
import com.frederikberg.mailverdict.ui.SectionTitle

object AdminSettingsTags {
    const val ERROR = "adminsettings-error"
    const val EMPTY = "adminsettings-empty"
    const val MESSAGE = "adminsettings-message"

    fun field(key: String) = "admin-setting:$key"

    fun option(
        key: String,
        value: String,
    ) = "admin-setting-option:$key:$value"

    fun jsonEditor(key: String) = "admin-setting-json:$key"

    fun jsonSave(key: String) = "admin-setting-json-save:$key"

    fun providerKey(provider: SettingsProvider) = "admin-key:${provider.id}"

    fun providerKeySave(provider: SettingsProvider) = "admin-key-save:${provider.id}"

    fun providerKeyClear(provider: SettingsProvider) = "admin-key-clear:${provider.id}"
}

class AdminSettingsCallbacks(
    val onBack: () -> Unit,
    val onRetry: () -> Unit,
    val onUpdate: (key: String, value: AdminValue) -> Unit,
    val onProvider: (key: String, provider: String) -> Unit,
    /** Saves a provider's key, or clears it with an empty secret; [done] is told whether the server took it. */
    val onProviderKey: (SettingsProvider, secret: String, done: (Boolean) -> Unit) -> Unit,
)

/**
 * One server-wide category, drawn from what the server sent: the control follows the value's type and
 * every change is written when it is made, a switch and a provider on the tap, a number or text when the
 * field loses focus, a block of JSON on its own Save.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminSettingsScreen(
    category: AdminSettingsCategory,
    state: AdminSettingsState,
    snackbar: SnackbarHostState,
    callbacks: AdminSettingsCallbacks,
) {
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(category.title) },
                navigationIcon = {
                    IconButton(onClick = callbacks.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            state.errorMessage?.let {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.testTag(AdminSettingsTags.ERROR),
                ) {
                    Text(
                        stringResource(R.string.adminsettings_error, it),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = callbacks.onRetry) { Text(stringResource(R.string.adminsettings_retry)) }
                }
            }
            if (state.isLoading) CircularProgressIndicator()
            if (state.hasLoaded) {
                if (category == AdminSettingsCategory.Ai) ProviderKeys(state, callbacks)
                if (state.fields.isEmpty()) {
                    Text(
                        stringResource(R.string.adminsettings_empty),
                        modifier = Modifier.testTag(AdminSettingsTags.EMPTY),
                    )
                }
                state.fields.forEach { field -> FieldRow(category, field, callbacks) }
                category.privacyNote?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** What stands in for the form when the category cannot be shown: it is not the person's to change, or this version does not know it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminSettingsMessageScreen(
    title: String,
    message: String,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        Text(message, modifier = Modifier.padding(padding).padding(16.dp).testTag(AdminSettingsTags.MESSAGE))
    }
}

@Composable
private fun ProviderKeys(
    state: AdminSettingsState,
    callbacks: AdminSettingsCallbacks,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle(stringResource(R.string.adminsettings_keys_title))
        SettingsProvider.entries.forEach { provider ->
            ProviderKeyRow(provider, state.providers[provider], callbacks)
        }
        Text(
            stringResource(R.string.adminsettings_keys_footer),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ProviderKeyRow(
    provider: SettingsProvider,
    status: ProviderKeyStatus?,
    callbacks: AdminSettingsCallbacks,
) {
    var text by remember(provider) { mutableStateOf("") }
    var saving by remember(provider) { mutableStateOf(false) }
    val configured = status?.configured == true

    fun send(secret: String) {
        saving = true
        callbacks.onProviderKey(provider, secret) { done ->
            saving = false
            if (done) text = ""
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(provider.label, style = MaterialTheme.typography.bodyLarge)
            Text(
                if (configured) {
                    stringResource(R.string.adminsettings_key_configured, status?.hint.orEmpty())
                } else {
                    stringResource(R.string.adminsettings_key_not_configured)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FormTextField(
            value = text,
            onValueChange = { text = it },
            label =
                stringResource(
                    if (configured) R.string.adminsettings_key_replace else R.string.adminsettings_key_paste,
                ),
            tag = AdminSettingsTags.providerKey(provider),
            secret = true,
            enabled = !saving,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { send(text) },
                enabled = text.isNotEmpty() && !saving,
                modifier = Modifier.testTag(AdminSettingsTags.providerKeySave(provider)),
            ) { Text(stringResource(R.string.adminsettings_save)) }
            if (configured) {
                TextButton(
                    onClick = { send("") },
                    enabled = !saving,
                    modifier = Modifier.testTag(AdminSettingsTags.providerKeyClear(provider)),
                ) { Text(stringResource(R.string.adminsettings_key_clear), color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

@Composable
private fun FieldRow(
    category: AdminSettingsCategory,
    field: AdminField,
    callbacks: AdminSettingsCallbacks,
) {
    val tag = AdminSettingsTags.field(field.key)
    val value = field.value
    when {
        field.isProvider && (value is AdminValue.Text || value == AdminValue.Unset) ->
            ProviderPicker(category, field, callbacks)
        value is AdminValue.Flag ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(field.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(
                    checked = value.on,
                    onCheckedChange = { callbacks.onUpdate(field.key, AdminValue.Flag(it)) },
                    modifier = Modifier.testTag(tag),
                )
            }
        value is AdminValue.Whole ->
            CommittedField(tag, field.label, value.number.toString(), KeyboardType.Number, secret = false) {
                it.trim().toLongOrNull()?.also { number -> callbacks.onUpdate(field.key, AdminValue.Whole(number)) } !=
                    null
            }
        value is AdminValue.Fraction ->
            CommittedField(tag, field.label, value.number.toString(), KeyboardType.Decimal, secret = false) {
                it.trim().toDoubleOrNull()?.also { number ->
                    callbacks.onUpdate(field.key, AdminValue.Fraction(number))
                } !=
                    null
            }
        value is AdminValue.Structure -> JsonRow(field, value, callbacks)
        else -> {
            val stored = (value as? AdminValue.Text)?.text.orEmpty()
            CommittedField(tag, field.label, stored, KeyboardType.Text, secret = field.isSecret) {
                // Nothing typed into a setting that holds nothing stays nothing.
                if (value != AdminValue.Unset || it.isNotEmpty()) callbacks.onUpdate(field.key, AdminValue.Text(it))
                true
            }
        }
    }
}

@Composable
private fun ProviderPicker(
    category: AdminSettingsCategory,
    field: AdminField,
    callbacks: AdminSettingsCallbacks,
) {
    var open by remember { mutableStateOf(false) }
    val options = AdminProviders.options(category)
    val current = (field.value as? AdminValue.Text)?.text
    // A stored provider the list does not name stays shown as itself.
    val shown =
        options.firstOrNull { it.value == current }?.label ?: current ?: stringResource(R.string.adminsettings_not_set)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(field.label, style = MaterialTheme.typography.bodyLarge)
        Box {
            OutlinedButton(onClick = { open = true }, modifier = Modifier.testTag(AdminSettingsTags.field(field.key))) {
                Text(shown)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option.label) },
                        onClick = {
                            open = false
                            if (option.value != current) callbacks.onProvider(field.key, option.value)
                        },
                        modifier = Modifier.testTag(AdminSettingsTags.option(field.key, option.value)),
                    )
                }
            }
        }
    }
}

/**
 * A text box that keeps what is typed while it has focus and writes it when focus leaves. [onCommit]
 * answers whether the text was usable; one that was not is replaced by the stored value. The stored
 * value replaces the text only when it changes from outside, never under the cursor.
 */
@Composable
private fun CommittedField(
    tag: String,
    label: String,
    stored: String,
    keyboardType: KeyboardType,
    secret: Boolean,
    onCommit: (String) -> Boolean,
) {
    var text by remember(tag, stored) { mutableStateOf(stored) }
    var focused by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    FormTextField(
        value = text,
        onValueChange = { text = it },
        label = label,
        tag = tag,
        keyboardType = keyboardType,
        secret = secret,
        onDone = { focusManager.clearFocus() },
        modifier =
            Modifier.onFocusChanged {
                if (focused && !it.isFocused && text != stored && !onCommit(text)) text = stored
                focused = it.isFocused
            },
    )
}

/** An object or array is one block of JSON text: shown closed, edited in place and written on Save when it parses. */
@Composable
private fun JsonRow(
    field: AdminField,
    value: AdminValue.Structure,
    callbacks: AdminSettingsCallbacks,
) {
    var editing by rememberSaveable(field.key) { mutableStateOf(false) }
    var text by remember(field.key, value.json) { mutableStateOf(value.json) }
    val valid = AdminSettingsForm.isJson(text)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(field.label, style = MaterialTheme.typography.bodyLarge)
        if (!editing) {
            OutlinedButton(
                onClick = { editing = true },
                modifier = Modifier.testTag(AdminSettingsTags.field(field.key)),
            ) { Text(stringResource(R.string.adminsettings_edit_json)) }
        } else {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                isError = !valid,
                supportingText = if (valid) null else ({ Text(stringResource(R.string.adminsettings_json_invalid)) }),
                modifier = Modifier.fillMaxWidth().testTag(AdminSettingsTags.jsonEditor(field.key)),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        callbacks.onUpdate(field.key, AdminValue.Structure(text))
                        editing = false
                    },
                    enabled = valid,
                    modifier = Modifier.testTag(AdminSettingsTags.jsonSave(field.key)),
                ) { Text(stringResource(R.string.adminsettings_save)) }
                TextButton(
                    onClick = {
                        text = value.json
                        editing = false
                    },
                ) { Text(stringResource(R.string.adminsettings_cancel)) }
            }
        }
    }
}
