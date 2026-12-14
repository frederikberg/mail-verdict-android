package com.frederikberg.mailverdict.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.kit.settings.EmojiPalette

object EmojiPickerTags {
    const val CLEAR = "emoji-picker-clear"

    fun choice(emoji: String) = "emoji-picker-choice:$emoji"
}

/** The shared emoji grid: one tap picks, and Remove clears the emoji [current] when there is one. */
@Composable
fun EmojiPickerDialog(
    title: String,
    current: String?,
    onDismiss: () -> Unit,
    onPick: (String?) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                EmojiPalette.emojis.chunked(PER_ROW).forEach { rowChoices ->
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        rowChoices.forEach { emoji ->
                            TextButton(
                                onClick = { onPick(emoji) },
                                contentPadding = PaddingValues(0.dp),
                                modifier = Modifier.testTag(EmojiPickerTags.choice(emoji)),
                            ) { Text(emoji, style = MaterialTheme.typography.titleLarge) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        dismissButton = {
            if (current != null) {
                TextButton(onClick = { onPick(null) }, modifier = Modifier.testTag(EmojiPickerTags.CLEAR)) {
                    Text(stringResource(R.string.emoji_picker_remove))
                }
            }
        },
    )
}

private const val PER_ROW = 5
