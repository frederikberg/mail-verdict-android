package com.frederikberg.mailverdict.ui

import androidx.activity.compose.BackHandler
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.frederikberg.mailverdict.R

object UnsavedTags {
    const val SAVE = "unsaved-save"
    const val DISCARD = "unsaved-discard"
    const val KEEP = "unsaved-keep"
}

/**
 * The way out of a screen whose text is written only by its own Save: asks while something is [unsaved], for the arrow
 * (the answer, called on its tap) and the system's Back alike. [onSave] is offered where saving is one step, and leaves
 * once what it is handed says that it was saved.
 */
@Composable
fun rememberLeaveQuestion(
    unsaved: Boolean,
    onLeave: () -> Unit,
    onSave: ((onSaved: () -> Unit) -> Unit)? = null,
): () -> Unit {
    var asking by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = unsaved) { asking = true }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(stringResource(R.string.unsaved_title)) },
            text = { Text(stringResource(R.string.unsaved_text)) },
            confirmButton = {
                if (onSave != null) {
                    TextButton(
                        onClick = {
                            asking = false
                            onSave(onLeave)
                        },
                        modifier = Modifier.testTag(UnsavedTags.SAVE),
                    ) { Text(stringResource(R.string.unsaved_save)) }
                }
            },
            dismissButton = {
                TextButton(onClick = { asking = false }, modifier = Modifier.testTag(UnsavedTags.KEEP)) {
                    Text(stringResource(R.string.unsaved_keep))
                }
                TextButton(
                    onClick = {
                        asking = false
                        onLeave()
                    },
                    modifier = Modifier.testTag(UnsavedTags.DISCARD),
                ) { Text(stringResource(R.string.unsaved_discard), color = MaterialTheme.colorScheme.error) }
            },
        )
    }
    return { if (unsaved) asking = true else onLeave() }
}

/**
 * A text box that keeps what is typed while it has focus and writes it when focus leaves, at the latest when the screen
 * goes. [onCommit] may therefore run while the screen is being taken away: a write it starts must outlive it. It answers
 * whether the text was usable; one that was not is replaced by the stored value, which otherwise replaces the text only
 * when it changes from outside.
 */
@Composable
fun CommittedTextField(
    stored: String,
    label: String,
    tag: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    secret: Boolean = false,
    onCommit: (String) -> Boolean,
) {
    var text by remember(tag, stored) { mutableStateOf(stored) }
    var focused by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val commit by rememberUpdatedState { if (focused && text != stored && !onCommit(text)) text = stored }
    DisposableEffect(tag) { onDispose { commit() } }
    FormTextField(
        value = text,
        onValueChange = { text = it },
        label = label,
        tag = tag,
        keyboardType = keyboardType,
        secret = secret,
        onDone = { focusManager.clearFocus() },
        modifier =
            modifier.onFocusChanged {
                if (!it.isFocused) commit()
                focused = it.isFocused
            },
    )
}
