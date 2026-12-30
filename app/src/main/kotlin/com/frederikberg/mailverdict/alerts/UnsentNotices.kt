package com.frederikberg.mailverdict.alerts

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.kit.alerts.UnsentNotice

object UnsentNoticeTags {
    fun notice(kind: UnsentNotice.Kind) = "unsent-notice:${kind.name}"

    fun putAway(kind: UnsentNotice.Kind) = "unsent-notice-put-away:${kind.name}"

    fun open(entryId: Int) = "unsent-notice-open:$entryId"
}

/** Says above the mail that a message was not sent, or may have been, until it is put away: here, in the bell or elsewhere. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UnsentNotices(
    notices: List<UnsentNotice>,
    onOpenAccounts: () -> Unit,
    onPutAway: (UnsentNotice) -> Unit,
    onOpen: (outboxId: String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    notices.forEach { notice ->
        val failed = notice.kind == UnsentNotice.Kind.Failed
        Surface(
            color = if (failed) colors.errorContainer else colors.surfaceContainerHigh,
            contentColor = if (failed) colors.onErrorContainer else colors.onSurface,
            modifier = Modifier.fillMaxWidth().testTag(UnsentNoticeTags.notice(notice.kind)),
        ) {
            Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(start = 16.dp)) {
                Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
                    Text(notice.text, style = MaterialTheme.typography.bodyMedium)
                    val only = notice.entries.singleOrNull()
                    FlowRow {
                        only?.outboxId?.let { outboxId ->
                            TextButton(
                                onClick = { onOpen(outboxId) },
                                modifier = Modifier.testTag(UnsentNoticeTags.open(only.id)),
                            ) { Text(stringResource(R.string.unsent_open)) }
                        }
                        if (notice.pointsToAccounts) {
                            TextButton(onClick = onOpenAccounts) { Text(stringResource(R.string.unsent_open_accounts)) }
                        }
                    }
                }
                IconButton(
                    onClick = { onPutAway(notice) },
                    modifier = Modifier.testTag(UnsentNoticeTags.putAway(notice.kind)),
                ) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.unsent_put_away)) }
            }
        }
    }
}
