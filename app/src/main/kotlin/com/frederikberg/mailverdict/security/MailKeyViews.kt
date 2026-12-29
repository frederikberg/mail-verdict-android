package com.frederikberg.mailverdict.security

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.kit.unlock.MailKey

object MailKeyTags {
    const val TEXT = "mail-key-text"
    const val SAVE_PASSWORD = "mail-key-save-password"
    const val SAVE_PDF = "mail-key-save-pdf"
    const val PRINT = "mail-key-print"
    const val COPY = "mail-key-copy"
    const val FIELD = "mail-key-field"
    const val FILL = "mail-key-fill"
    const val SCAN = "mail-key-scan"
    const val PROBLEM = "mail-key-problem"
    const val REVEAL = "mail-key-reveal"
    const val CHECK = "mail-key-check"
    const val CHECKED = "mail-key-checked"
}

/** What is typed into a Mail Key field: it survives a rotation in memory, and never reaches the saved state on disk. */
class MailKeyTyping : ViewModel() {
    var text by mutableStateOf("")
}

/** The key on show and the ways to keep it, one row each. */
@Composable
fun MailKeyCard(
    mailKey: MailKey,
    keeping: MailKeyKeeping,
) {
    val spoken = mailKey.compact.toList().joinToString(" ")
    Card {
        Text(
            // In large text it wraps between two groups, never inside one.
            mailKey.text.replace("-", "-\u200B"),
            style = MaterialTheme.typography.titleMedium,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 20.dp, horizontal = 8.dp)
                    .testTag(MailKeyTags.TEXT)
                    .semantics { contentDescription = spoken },
        )
        HorizontalDivider()
        val savedPassword = keeping.saved == MailKeyKeeping.Saved.Password
        ActionRow(
            stringResource(if (savedPassword) R.string.mail_key_saved_password else R.string.mail_key_save_password),
            if (savedPassword) RowIcon.Vector(Icons.Default.Check) else RowIcon.Vector(Icons.Default.Lock),
            keeping.onSavePassword,
            Modifier.testTag(MailKeyTags.SAVE_PASSWORD),
        )
        HorizontalDivider()
        val savedPdf = keeping.saved == MailKeyKeeping.Saved.Pdf
        ActionRow(
            stringResource(if (savedPdf) R.string.mail_key_saved_pdf else R.string.mail_key_save_pdf),
            if (savedPdf) RowIcon.Vector(Icons.Default.Check) else RowIcon.Drawable(R.drawable.ic_security_pdf),
            keeping.onSavePdf,
            Modifier.testTag(MailKeyTags.SAVE_PDF),
        )
        HorizontalDivider()
        ActionRow(
            stringResource(R.string.mail_key_print),
            RowIcon.Drawable(R.drawable.ic_security_print),
            keeping.onPrint,
            Modifier.testTag(MailKeyTags.PRINT),
        )
        HorizontalDivider()
        ActionRow(
            stringResource(if (keeping.copied) R.string.mail_key_copied else R.string.mail_key_copy),
            if (keeping.copied) {
                RowIcon.Vector(Icons.Default.Check)
            } else {
                RowIcon.Drawable(R.drawable.ic_calendar_copy)
            },
            keeping.onCopy,
            Modifier.testTag(MailKeyTags.COPY),
        )
    }
    Problem(keeping.problem)
}

/** Where a saved Mail Key is filled in: by the password manager, pasted, typed or scanned from the PDF. */
@Composable
fun MailKeyField(
    account: String,
    typing: MailKeyTyping,
    filling: MailKeyFilling,
    problem: String?,
    enabled: Boolean,
    onSubmit: () -> Unit,
    @StringRes label: Int = R.string.mail_key_label,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // A password manager offers an entry only for a pair of a name and a password.
        if (account.isNotEmpty()) {
            OutlinedTextField(
                value = account,
                onValueChange = {},
                readOnly = true,
                enabled = false,
                singleLine = true,
                label = { Text(stringResource(R.string.mail_key_account)) },
                modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Username },
            )
        }
        val said = problem ?: filling.problem
        // 25 characters from paper are not typed blind; not kept across a visit.
        var shown by remember { mutableStateOf(false) }
        OutlinedTextField(
            value = typing.text,
            onValueChange = { typing.text = it },
            singleLine = true,
            enabled = enabled,
            isError = said != null,
            label = { Text(stringResource(label)) },
            supportingText = said?.let { { Text(it, Modifier.testTag(MailKeyTags.PROBLEM)) } },
            visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                TextButton(onClick = { shown = !shown }, modifier = Modifier.testTag(MailKeyTags.REVEAL)) {
                    Text(stringResource(if (shown) R.string.mail_key_hide else R.string.mail_key_reveal))
                }
            },
            keyboardOptions =
                KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Go,
                ),
            keyboardActions = KeyboardActions(onGo = { onSubmit() }),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .testTag(MailKeyTags.FIELD)
                    .semantics { contentType = ContentType.Password },
        )
        Card {
            ActionRow(
                stringResource(R.string.mail_key_fill),
                RowIcon.Vector(Icons.Default.Lock),
                filling.onFill,
                Modifier.testTag(MailKeyTags.FILL),
                enabled = enabled,
            )
            filling.onScan?.let {
                HorizontalDivider()
                ActionRow(
                    stringResource(R.string.mail_key_scan),
                    RowIcon.Drawable(R.drawable.ic_security_scan),
                    it,
                    Modifier.testTag(MailKeyTags.SCAN),
                    enabled = enabled,
                )
            }
        }
    }
}

/**
 * The Mail Key on show, filled in once from where it was kept: what makes it count, wherever that was. The right key is
 * taken as soon as it is whole.
 */
@Composable
fun MailKeyProof(
    account: String,
    shown: MailKey,
    isProven: Boolean,
    typing: MailKeyTyping,
    filling: MailKeyFilling,
    problem: String?,
    enabled: Boolean,
    onCheck: () -> Unit,
) {
    if (isProven) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.testTag(MailKeyTags.CHECKED),
        ) {
            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.mail_key_checked), style = MaterialTheme.typography.bodyLarge)
        }
        return
    }
    val check by rememberUpdatedState(onCheck)
    LaunchedEffect(typing.text) { if (MailKey.orNull(typing.text) == shown) check() }
    Note(stringResource(R.string.mail_key_check_offer))
    MailKeyField(account, typing, filling, problem, enabled, onCheck)
    if (typing.text.isNotEmpty()) {
        TextButton(onClick = onCheck, enabled = enabled, modifier = Modifier.testTag(MailKeyTags.CHECK)) {
            Text(stringResource(R.string.mail_key_check))
        }
    }
}

/** Rows that belong together, on one tinted surface. */
@Composable
fun Card(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.fillMaxWidth(),
    ) { Column { content() } }
}

sealed interface RowIcon {
    class Vector(
        val image: ImageVector,
    ) : RowIcon

    class Drawable(
        @param:DrawableRes val id: Int,
    ) : RowIcon
}

/** A row that does something: every one of a group starts at the same edge, its icon first. */
@Composable
fun ActionRow(
    title: String,
    icon: RowIcon?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    destructive: Boolean = false,
) {
    val color =
        when {
            !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            destructive -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.primary
        }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        when (icon) {
            is RowIcon.Vector -> Icon(icon.image, contentDescription = null, tint = color)
            is RowIcon.Drawable ->
                Icon(painterResource(icon.id), contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
            null -> Unit
        }
        Text(title, style = MaterialTheme.typography.bodyLarge, color = color)
    }
}

/** The one main button of a screen, over its whole width; it shows that it works while [busy]. */
@Composable
fun MainButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
) {
    Button(onClick = onClick, enabled = enabled && !busy, modifier = modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text(label)
    }
}

/** The quieter way on beside a [MainButton], its text at the same edge as everything else on the page. */
@Composable
fun SideButton(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(vertical = 8.dp),
        modifier = Modifier.heightIn(min = 48.dp),
    ) { Text(label) }
}

/** What the last attempt came to, where the person is looking. */
@Composable
fun Problem(text: String?) {
    if (text == null) return
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.testTag(MailKeyTags.PROBLEM),
    )
}

/** The quiet lines under a group that say what it is for. */
@Composable
fun Note(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
