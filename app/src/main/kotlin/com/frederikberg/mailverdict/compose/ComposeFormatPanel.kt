package com.frederikberg.mailverdict.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.kit.compose.ComposeFormatItem
import com.frederikberg.mailverdict.kit.compose.ComposeFormatState

object ComposeFormatTags {
    const val BAR = "compose-format-bar"
    const val TOGGLE = "compose-format-toggle"
    const val LINK = "compose-format-link"
    const val HIDE_KEYBOARD = "compose-format-hide-keyboard"
    const val PANEL = "compose-format-panel"
    const val LINK_FIELD = "compose-link-field"
    const val LINK_OK = "compose-link-ok"

    fun item(item: ComposeFormatItem) = "compose-format:${item.name}"
}

/**
 * The row over the keyboard while the body is being written: Aa swaps the keyboard for the format
 * panel and back (the Mail idiom the iPhone app follows), the link button edits the link at the
 * selection, and the last button puts the keyboard away.
 */
@Composable
fun ComposeFormatBar(
    panelOpen: Boolean,
    onTogglePanel: () -> Unit,
    onLink: () -> Unit,
    onHideKeyboard: () -> Unit,
) {
    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth().testTag(ComposeFormatTags.BAR)) {
        Row(Modifier.padding(horizontal = 4.dp)) {
            val toggleLabel = stringResource(if (panelOpen) R.string.compose_keyboard else R.string.compose_format)
            TextButton(
                onClick = onTogglePanel,
                modifier = Modifier.semantics { contentDescription = toggleLabel }.testTag(ComposeFormatTags.TOGGLE),
            ) {
                Text(if (panelOpen) "⌨" else "Aa", style = MaterialTheme.typography.titleMedium)
            }
            TextButton(onClick = onLink, modifier = Modifier.testTag(ComposeFormatTags.LINK)) {
                Text(stringResource(R.string.compose_link))
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onHideKeyboard, modifier = Modifier.testTag(ComposeFormatTags.HIDE_KEYBOARD)) {
                Icon(
                    Icons.Default.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.compose_hide_keyboard),
                )
            }
        }
    }
}

/** Every format item, row by row, each showing whether it is active at the selection; a tap acts at once. */
@Composable
fun ComposeFormatPanel(
    state: ComposeFormatState,
    onItem: (ComposeFormatItem) -> Unit,
) {
    Surface(tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth().testTag(ComposeFormatTags.PANEL)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ComposeFormatItem.rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { item ->
                        FormatButton(item, item.isActive(state), Modifier.weight(1f)) { onItem(item) }
                    }
                }
            }
        }
    }
}

@Composable
private fun FormatButton(
    item: ComposeFormatItem,
    active: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val label = stringResource(item.label)
    FilledTonalButton(
        onClick = onClick,
        colors =
            ButtonDefaults.filledTonalButtonColors(
                containerColor = if (active) colors.primary else colors.surfaceContainerHighest,
                contentColor = if (active) colors.onPrimary else colors.onSurface,
            ),
        modifier =
            modifier
                .height(44.dp)
                .semantics {
                    contentDescription = label
                    selected = active
                }.testTag(ComposeFormatTags.item(item)),
    ) {
        Text(
            if (item == ComposeFormatItem.ClearFormatting) label else item.glyph,
            style = item.glyphStyle,
            maxLines = 1,
        )
    }
}

/** The link at the selection: an empty one removes it, a bare host gains `https://`. */
@Composable
fun ComposeLinkDialog(
    current: String?,
    onDone: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember { mutableStateOf(current.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.compose_link)) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                placeholder = { Text(stringResource(R.string.compose_link_hint)) },
                supportingText =
                    if (current !=
                        null
                    ) {
                        ({ Text(stringResource(R.string.compose_link_remove_hint)) })
                    } else {
                        null
                    },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                modifier = Modifier.testTag(ComposeFormatTags.LINK_FIELD),
            )
        },
        confirmButton = {
            TextButton(onClick = { onDone(value) }, modifier = Modifier.testTag(ComposeFormatTags.LINK_OK)) {
                Text(stringResource(R.string.compose_ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.compose_cancel)) } },
    )
}

private val ComposeFormatItem.label: Int
    get() =
        when (this) {
            ComposeFormatItem.Bold -> R.string.compose_format_bold
            ComposeFormatItem.Italic -> R.string.compose_format_italic
            ComposeFormatItem.Underline -> R.string.compose_format_underline
            ComposeFormatItem.Strikethrough -> R.string.compose_format_strikethrough
            ComposeFormatItem.BulletList -> R.string.compose_format_bullets
            ComposeFormatItem.NumberedList -> R.string.compose_format_numbers
            ComposeFormatItem.Checklist -> R.string.compose_format_checklist
            ComposeFormatItem.Quote -> R.string.compose_format_quote
            ComposeFormatItem.CodeBlock -> R.string.compose_format_code
            ComposeFormatItem.Outdent -> R.string.compose_format_outdent
            ComposeFormatItem.Indent -> R.string.compose_format_indent
            ComposeFormatItem.ClearFormatting -> R.string.compose_format_clear
        }

/** A glyph that shows what the item does, styled as its result where a style can show it. */
private val ComposeFormatItem.glyph: String
    get() =
        when (this) {
            ComposeFormatItem.Bold -> "B"
            ComposeFormatItem.Italic -> "I"
            ComposeFormatItem.Underline -> "U"
            ComposeFormatItem.Strikethrough -> "S"
            ComposeFormatItem.BulletList -> "• ≡"
            ComposeFormatItem.NumberedList -> "1. ≡"
            ComposeFormatItem.Checklist -> "☑ ≡"
            ComposeFormatItem.Quote -> "❝"
            ComposeFormatItem.CodeBlock -> "{ }"
            ComposeFormatItem.Outdent -> "⇤"
            ComposeFormatItem.Indent -> "⇥"
            ComposeFormatItem.ClearFormatting -> ""
        }

private val ComposeFormatItem.glyphStyle: TextStyle
    @Composable get() {
        val base = MaterialTheme.typography.titleMedium
        return when (this) {
            ComposeFormatItem.Bold -> base.copy(fontWeight = FontWeight.Bold)
            ComposeFormatItem.Italic -> base.copy(fontStyle = FontStyle.Italic, fontFamily = FontFamily.Serif)
            ComposeFormatItem.Underline -> base.copy(textDecoration = TextDecoration.Underline)
            ComposeFormatItem.Strikethrough -> base.copy(textDecoration = TextDecoration.LineThrough)
            ComposeFormatItem.CodeBlock -> base.copy(fontFamily = FontFamily.Monospace)
            ComposeFormatItem.ClearFormatting -> MaterialTheme.typography.labelLarge
            else -> base
        }
    }
