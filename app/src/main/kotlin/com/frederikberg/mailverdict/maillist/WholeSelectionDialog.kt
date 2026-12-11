package com.frederikberg.mailverdict.maillist

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.kit.actions.UiAction
import java.text.NumberFormat

/**
 * The question before an action that moves or deletes everything a whole-folder selection holds: the
 * server resolves that set, so nothing on the phone shows what it will touch, and the count is the
 * only thing to agree to. The action does not run until it is confirmed.
 */
@Composable
fun ConfirmWholeSelectionDialog(
    action: UiAction,
    count: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val verb = if (action == UiAction.MoveTo) stringResource(R.string.maillist_whole_move) else action.title
    val shown = NumberFormat.getIntegerInstance().format(count)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.maillist_whole_confirm_title, verb)) },
        text = {
            val text =
                if (action == UiAction.DeleteForever) {
                    R.plurals.maillist_whole_confirm_delete_forever
                } else {
                    R.plurals.maillist_whole_confirm_text
                }
            Text(pluralStringResource(text, count, shown))
        },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.testTag(MailListTags.WHOLE_CONFIRM)) {
                Text(verb, color = if (action.isDestructive) MaterialTheme.colorScheme.error else Color.Unspecified)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag(MailListTags.WHOLE_CANCEL)) {
                Text(stringResource(R.string.maillist_whole_cancel))
            }
        },
    )
}
