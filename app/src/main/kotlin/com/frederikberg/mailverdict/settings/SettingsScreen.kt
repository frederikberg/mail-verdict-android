package com.frederikberg.mailverdict.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.MeResponse
import com.frederikberg.mailverdict.kit.settings.AdminSettingsCategory
import com.frederikberg.mailverdict.platform.ThemeChoice
import com.frederikberg.mailverdict.ui.NavigationRow

object SettingsTags {
    const val SIGN_OUT = "settings-sign-out"
    const val CONFIRM_SIGN_OUT = "settings-sign-out-confirm"
    const val RULES = "settings-rules"
    const val ASSISTANT = "settings-assistant"
    const val MAIL_SETTINGS = "settings-mail"
    const val SECURITY = "settings-security"
    const val ACCESS_KEYS = "settings-access-keys"
    const val DARKENS_MAIL = "settings-darkens-mail"
    const val CALENDAR_CONTACTS = "settings-calendar-contacts"

    fun admin(category: AdminSettingsCategory) = "settings-admin-${category.id}"

    const val UNIFIED_VIEWS = "settings-unified-views"
    const val ACCOUNT_ORDER = "settings-account-order"
}

/** Theme and whether it darkens mail, who is signed in to which server, sign-out, and the app's version. Each choice applies at once; nothing here has a Save button. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    theme: ThemeChoice,
    darkensMail: Boolean,
    serverUrl: String,
    me: MeResponse?,
    versionName: String,
    /** Mails begun and not sent, which signing out leaves on the phone. */
    unsentMails: Int = 0,
    onTheme: (ThemeChoice) -> Unit,
    onDarkensMail: (Boolean) -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit,
    onOpenRules: () -> Unit,
    onOpenMailSettings: () -> Unit,
    onOpenSecurity: () -> Unit,
    onOpenAccessKeys: () -> Unit,
    onOpenUnifiedViews: () -> Unit,
    onOpenAccountOrder: () -> Unit,
    /** Null where the server offers no assistant: the row is then not shown. */
    onOpenAssistant: (() -> Unit)? = null,
    /** Opens a server-wide category; offered to an administrator only. */
    onOpenAdmin: (AdminSettingsCategory) -> Unit = {},
    /** "Calendar and contacts": its line and where it leads; null where the app does not offer the two areas. */
    calendarContacts: Pair<String, () -> Unit>? = null,
) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    // Nothing is offered until the server has said who is signed in.
    val adminCategories = AdminSettingsCategory.offeredTo(me?.isAdmin == true)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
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
            Section(R.string.settings_appearance) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    val choices =
                        listOf(
                            ThemeChoice.System to R.string.settings_theme_system,
                            ThemeChoice.Light to R.string.settings_theme_light,
                            ThemeChoice.Dark to R.string.settings_theme_dark,
                        )
                    choices.forEachIndexed { index, (choice, label) ->
                        SegmentedButton(
                            selected = theme == choice,
                            onClick = { onTheme(choice) },
                            shape = SegmentedButtonDefaults.itemShape(index, choices.size),
                        ) { Text(stringResource(label)) }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_darkens_mail), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            stringResource(R.string.settings_darkens_mail_text),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = darkensMail,
                        onCheckedChange = onDarkensMail,
                        modifier = Modifier.testTag(SettingsTags.DARKENS_MAIL),
                    )
                }
            }
            Section(R.string.settings_group_your_mail) {
                NavigationRow(
                    stringResource(R.string.settings_row_rules),
                    stringResource(R.string.settings_row_rules_text),
                    onOpenRules,
                    Modifier.testTag(SettingsTags.RULES),
                    horizontalPadding = 0.dp,
                )
                NavigationRow(
                    stringResource(R.string.settings_row_mail),
                    stringResource(R.string.settings_row_mail_text),
                    onOpenMailSettings,
                    Modifier.testTag(SettingsTags.MAIL_SETTINGS),
                    horizontalPadding = 0.dp,
                )
                onOpenAssistant?.let {
                    NavigationRow(
                        stringResource(R.string.settings_row_assistant),
                        stringResource(R.string.settings_row_assistant_text),
                        it,
                        Modifier.testTag(SettingsTags.ASSISTANT),
                        horizontalPadding = 0.dp,
                    )
                }
                calendarContacts?.let { (supporting, onOpen) ->
                    NavigationRow(
                        stringResource(R.string.shell_setup_row),
                        supporting,
                        onOpen,
                        Modifier.testTag(SettingsTags.CALENDAR_CONTACTS),
                        horizontalPadding = 0.dp,
                    )
                }
                NavigationRow(
                    stringResource(R.string.settings_row_unified_views),
                    stringResource(R.string.settings_row_unified_views_text),
                    onOpenUnifiedViews,
                    Modifier.testTag(SettingsTags.UNIFIED_VIEWS),
                    horizontalPadding = 0.dp,
                )
                NavigationRow(
                    stringResource(R.string.settings_row_account_order),
                    stringResource(R.string.settings_row_account_order_text),
                    onOpenAccountOrder,
                    Modifier.testTag(SettingsTags.ACCOUNT_ORDER),
                    horizontalPadding = 0.dp,
                )
                NavigationRow(
                    stringResource(R.string.settings_row_security),
                    stringResource(R.string.settings_row_security_text),
                    onOpenSecurity,
                    Modifier.testTag(SettingsTags.SECURITY),
                    horizontalPadding = 0.dp,
                )
                NavigationRow(
                    stringResource(R.string.settings_row_access_keys),
                    stringResource(R.string.settings_row_access_keys_text),
                    onOpenAccessKeys,
                    Modifier.testTag(SettingsTags.ACCESS_KEYS),
                    horizontalPadding = 0.dp,
                )
            }
            if (adminCategories.isNotEmpty()) {
                Section(R.string.settings_group_admin) {
                    adminCategories.forEach { category ->
                        NavigationRow(
                            category.title,
                            category.summary,
                            { onOpenAdmin(category) },
                            Modifier.testTag(SettingsTags.admin(category)),
                            horizontalPadding = 0.dp,
                        )
                    }
                }
            }
            Section(R.string.settings_connection) {
                Line(R.string.settings_server, serverUrl)
                me?.let {
                    Line(R.string.settings_signed_in_as, it.displayName)
                    it.email?.let { email -> Line(R.string.settings_email, email) }
                    Line(
                        R.string.settings_role,
                        stringResource(if (it.isAdmin) R.string.settings_role_admin else R.string.settings_role_user),
                    )
                }
                OutlinedButton(onClick = { confirming = true }, modifier = Modifier.testTag(SettingsTags.SIGN_OUT)) {
                    Text(stringResource(R.string.settings_sign_out), color = MaterialTheme.colorScheme.error)
                }
            }
            Section(R.string.settings_about) {
                Line(R.string.settings_version, versionName)
            }
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(R.string.settings_sign_out_title)) },
            text = { Text(signOutText(unsentMails)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirming = false
                        onSignOut()
                    },
                    modifier = Modifier.testTag(SettingsTags.CONFIRM_SIGN_OUT),
                ) { Text(stringResource(R.string.settings_sign_out)) }
            },
            dismissButton = {
                TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.signin_cancel)) }
            },
        )
    }
}

/** What goes with a sign-out, and that the way back in does not. */
@Composable
fun signOutText(unsentMails: Int): String =
    listOfNotNull(
        stringResource(R.string.settings_sign_out_text),
        unsentMails.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.settings_sign_out_unsent, it, it) },
        stringResource(R.string.settings_sign_out_lost),
    ).joinToString(" ")

@Composable
private fun Section(
    title: Int,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        content()
    }
}

@Composable
private fun Line(
    label: Int,
    value: String,
) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(stringResource(label), style = MaterialTheme.typography.bodyLarge)
        Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
