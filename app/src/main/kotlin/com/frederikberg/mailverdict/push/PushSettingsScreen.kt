package com.frederikberg.mailverdict.push

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.PushChannel
import com.frederikberg.mailverdict.kit.format.folderDisplayName
import com.frederikberg.mailverdict.kit.push.PushBackend
import com.frederikberg.mailverdict.kit.push.PushFolderGroup
import com.frederikberg.mailverdict.kit.push.PushFolderScope
import com.frederikberg.mailverdict.kit.push.PushStatus

object PushTags {
    const val STATUS = "push-status"
    const val ENABLE = "push-enable"
    const val DISABLE = "push-disable"
    const val GET_DISTRIBUTOR = "push-get-distributor"
    const val CHOOSE_DISTRIBUTOR = "push-choose-distributor"
    const val ALLOW_SYSTEM = "push-allow-system"
    const val TEST = "push-test"

    const val SELECT_ALL = "push-folders-select-all"

    fun channel(channel: PushChannel) = "push-channel:${channel.raw}"

    fun folder(id: String) = "push-folder:$id"

    fun account(id: String) = "push-folder-account:$id"
}

class PushSettingsCallbacks(
    val onBack: () -> Unit,
    val onEnable: () -> Unit,
    val onDisable: () -> Unit,
    val onSendTest: () -> Unit,
    val onGetDistributor: () -> Unit,
    val onChooseDistributor: () -> Unit,
    val onAllowSystem: () -> Unit,
    val onMuted: (PushChannel, Boolean) -> Unit,
    /** The folders that should notify; `null` is the default, every folder mail arrives in. */
    val onFolderScope: (List<String>?) -> Unit,
    /** The calendar's reminders and invitations on this phone; null where the calendar does not show. */
    val onOpenCalendarNotifications: (() -> Unit)? = null,
)

/**
 * The screen that explains how notifications reach this phone and turns them on and off. What it offers is decided
 * by [status] alone, so the first thing someone without a helper app sees is the one step they need.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PushSettingsScreen(
    backend: PushBackend,
    status: PushStatus,
    systemAllowed: Boolean,
    notice: String?,
    folderGroups: List<PushFolderGroup>,
    callbacks: PushSettingsCallbacks,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.push_title)) },
                navigationIcon = {
                    IconButton(onClick = callbacks.onBack) {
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
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                stringResource(if (backend == PushBackend.Fcm) R.string.push_intro_google else R.string.push_intro),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                statusText(status),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.testTag(PushTags.STATUS),
            )
            when (status) {
                PushStatus.NoDistributor -> {
                    Text(
                        stringResource(R.string.push_get_distributor_hint),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(
                        onClick = callbacks.onGetDistributor,
                        modifier = Modifier.testTag(PushTags.GET_DISTRIBUTOR),
                    ) {
                        Text(stringResource(R.string.push_get_distributor))
                    }
                    OutlinedButton(onClick = callbacks.onEnable, modifier = Modifier.testTag(PushTags.ENABLE)) {
                        Text(stringResource(R.string.push_enable))
                    }
                }
                PushStatus.Off, is PushStatus.Failed, is PushStatus.LoadFailed ->
                    Button(onClick = callbacks.onEnable, modifier = Modifier.testTag(PushTags.ENABLE)) {
                        Text(stringResource(R.string.push_enable))
                    }
                is PushStatus.Registered -> Registered(backend, status, callbacks)
                PushStatus.Loading, PushStatus.Registering, PushStatus.ServerUnavailable -> Unit
            }
            if (!systemAllowed && status is PushStatus.Registered) {
                Text(stringResource(R.string.push_allow_system_hint), style = MaterialTheme.typography.bodyMedium)
                Button(onClick = callbacks.onAllowSystem, modifier = Modifier.testTag(PushTags.ALLOW_SYSTEM)) {
                    Text(stringResource(R.string.push_allow_system))
                }
            }
            if (status is PushStatus.Registered) {
                FolderChecklist(status.subscription.alertFolderIds, folderGroups, callbacks.onFolderScope)
            }
            callbacks.onOpenCalendarNotifications?.let { open ->
                HorizontalDivider()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(onClick = open)
                        .padding(vertical = 8.dp)
                        .testTag(CalendarNotificationTags.SETTINGS_ROW),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.notify_settings_row), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            stringResource(R.string.notify_settings_row_summary),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                }
            }
            notice?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun Registered(
    backend: PushBackend,
    status: PushStatus.Registered,
    callbacks: PushSettingsCallbacks,
) {
    status.subscription.label?.let {
        Text(stringResource(R.string.push_device_label, it), style = MaterialTheme.typography.bodyMedium)
    }
    HorizontalDivider()
    Text(stringResource(R.string.push_channels_title), style = MaterialTheme.typography.titleSmall)
    ChannelRow(
        stringResource(R.string.push_channel_mail),
        stringResource(R.string.push_channel_mail_summary),
        PushChannel.Mail,
        status,
        callbacks,
    )
    ChannelRow(
        stringResource(R.string.push_channel_system),
        stringResource(R.string.push_channel_system_summary),
        PushChannel.System,
        status,
        callbacks,
    )
    HorizontalDivider()
    OutlinedButton(onClick = callbacks.onSendTest, modifier = Modifier.testTag(PushTags.TEST)) {
        Text(stringResource(R.string.push_send_test))
    }
    if (backend == PushBackend.UnifiedPush) {
        OutlinedButton(
            onClick = callbacks.onChooseDistributor,
            modifier = Modifier.testTag(PushTags.CHOOSE_DISTRIBUTOR),
        ) {
            Text(stringResource(R.string.push_choose_distributor))
        }
    }
    OutlinedButton(onClick = callbacks.onDisable, modifier = Modifier.testTag(PushTags.DISABLE)) {
        Text(stringResource(R.string.push_disable))
    }
}

/** Which folders notify on this phone: one checklist per account, each with a switch for the whole account. */
@Composable
private fun FolderChecklist(
    scope: List<String>?,
    groups: List<PushFolderGroup>,
    onScope: (List<String>?) -> Unit,
) {
    if (groups.isEmpty()) return
    val enabled = PushFolderScope.enabledIds(scope, groups)
    HorizontalDivider()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.push_folders_title),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.weight(1f),
        )
        val all = PushFolderScope.allEnabled(scope, groups)
        OutlinedButton(
            onClick = { onScope(PushFolderScope.togglingAll(scope, groups)) },
            modifier = Modifier.testTag(PushTags.SELECT_ALL),
        ) {
            Text(stringResource(if (all) R.string.push_folders_deselect_all else R.string.push_folders_select_all))
        }
    }
    Text(
        stringResource(R.string.push_folders_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    groups.forEach { group ->
        Text(group.accountName, style = MaterialTheme.typography.titleSmall)
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(R.string.push_folders_account),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = PushFolderScope.isAccountEnabled(group.accountId, scope, groups),
                onCheckedChange = { onScope(PushFolderScope.settingAccount(group.accountId, it, scope, groups)) },
                modifier = Modifier.testTag(PushTags.account(group.accountId)),
            )
        }
        group.folders.forEach { folder ->
            val on = folder.id in enabled
            Row(
                Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = on,
                        role = Role.Checkbox,
                        onValueChange = { onScope(PushFolderScope.toggling(folder.id, it, scope, groups)) },
                    ).testTag(PushTags.folder(folder.id)),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Checkbox(checked = on, onCheckedChange = null)
                Text(
                    folderDisplayName(folder.imapName, folder.displayName, folder.specialUse),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(vertical = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun ChannelRow(
    title: String,
    summary: String,
    channel: PushChannel,
    status: PushStatus.Registered,
    callbacks: PushSettingsCallbacks,
) {
    val on = channel !in status.subscription.mutedChannels
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = on, onCheckedChange = {
            callbacks.onMuted(channel, !it)
        }, modifier = Modifier.testTag(PushTags.channel(channel)))
    }
}

@Composable
private fun statusText(status: PushStatus): String =
    when (status) {
        PushStatus.Loading -> stringResource(R.string.push_status_loading)
        is PushStatus.LoadFailed -> stringResource(R.string.push_status_load_failed, status.message)
        PushStatus.ServerUnavailable -> stringResource(R.string.push_status_server_unavailable)
        PushStatus.NoDistributor -> stringResource(R.string.push_status_no_distributor)
        PushStatus.Off -> stringResource(R.string.push_status_off)
        PushStatus.Registering -> stringResource(R.string.push_status_registering)
        is PushStatus.Registered -> stringResource(R.string.push_status_registered)
        is PushStatus.Failed -> stringResource(R.string.push_status_failed, status.message)
    }
