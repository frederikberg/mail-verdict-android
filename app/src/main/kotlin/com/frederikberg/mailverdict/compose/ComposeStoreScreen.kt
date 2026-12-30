package com.frederikberg.mailverdict.compose

import androidx.activity.compose.BackHandler
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.PendingSendResponse
import com.frederikberg.mailverdict.kit.compose.ComposeDocument
import com.frederikberg.mailverdict.kit.compose.ComposeInlineImage
import com.frederikberg.mailverdict.kit.compose.ComposerPhase
import com.frederikberg.mailverdict.kit.compose.ComposerStore
import com.frederikberg.mailverdict.kit.compose.LeaveOutcome
import com.frederikberg.mailverdict.kit.compose.RecipientField
import com.frederikberg.mailverdict.kit.compose.RecipientSuggestions
import com.frederikberg.mailverdict.kit.compose.SubmitOutcome
import com.frederikberg.mailverdict.kit.contacts.ConnectionPage
import com.frederikberg.mailverdict.kit.contacts.Connections
import kotlinx.coroutines.launch

/** How a composer ended: what to tell the person, and a send to hand to the undo capsule. */
class ComposeClosing(
    val notice: String?,
    val pending: PendingSendResponse? = null,
)

private class QuestionWords(
    val title: Int,
    val text: Int,
    val confirm: Int,
)

private fun questionWords(question: SubmitOutcome.Question) =
    when (question) {
        SubmitOutcome.Question.SecondMessage ->
            QuestionWords(R.string.compose_second_title, R.string.compose_second_text, R.string.compose_second)
        SubmitOutcome.Question.MayHaveArrived ->
            QuestionWords(R.string.compose_again_title, R.string.compose_again_text, R.string.compose_again)
        SubmitOutcome.Question.DealtWithElsewhere ->
            QuestionWords(R.string.compose_anyway_title, R.string.compose_anyway_text, R.string.compose_anyway)
    }

/**
 * The composer screen driven by its store: submitting, leaving (which saves unsaved work as a
 * draft), discarding with a question first, and the suggestions under the field being typed in.
 */
@Composable
fun ComposeStoreScreen(
    store: ComposerStore,
    suggestions: RecipientSuggestions,
    onAttach: () -> Unit,
    onClosed: (ComposeClosing) -> Unit,
    connections: Connections = Connections(areasOn = false),
    onOpenPage: (ConnectionPage) -> Unit = {},
) {
    val state by store.state.collectAsState()
    val hits by suggestions.hits.collectAsState()
    val scope = rememberCoroutineScope()
    var confirmingDiscard by remember { mutableStateOf(false) }
    var leaveError by remember { mutableStateOf<String?>(null) }
    var asking by remember { mutableStateOf<SubmitOutcome.Question?>(null) }
    var focusedField by remember { mutableStateOf<RecipientField?>(null) }
    val queued = stringResource(R.string.compose_queued)

    LaunchedEffect(store) { if (store.state.value.phase == ComposerPhase.Loading) store.load() }

    val editing =
        remember(store) {
            object : ComposeEditing {
                override fun subject() = store.state.value.subject

                override fun document() = store.state.value.document

                override fun inlineImage(contentId: String) = store.inlineImage(contentId)

                override fun addInlineImage(
                    data: ByteArray,
                    filename: String,
                    contentType: String?,
                ) = store.addInlineImage(data, filename, contentType)

                override fun registerInlineImages(images: List<ComposeInlineImage>) = store.registerInlineImages(images)

                override fun recipientText(field: RecipientField) = store.recipientText(field)

                override fun onSubject(value: String) = store.setSubject(value)

                override fun onDocument(document: ComposeDocument) = store.setDocument(document)

                override fun onRecipientText(
                    field: RecipientField,
                    text: String,
                ) {
                    store.setRecipientText(field, text)
                    suggestions.query(store.recipientText(field))
                }

                override fun onCommit(field: RecipientField) {
                    store.commitRecipientText(field)
                    suggestions.clear()
                }

                override fun onPick(
                    field: RecipientField,
                    address: String,
                    name: String,
                ) {
                    store.addRecipient(field, address, name)
                    suggestions.clear()
                }

                override fun onRemove(
                    field: RecipientField,
                    address: String,
                ) = store.removeRecipient(field, address)

                override fun onMove(
                    from: RecipientField,
                    to: RecipientField,
                    address: String,
                ) = store.moveRecipient(from, to, address)

                override fun onEdit(
                    field: RecipientField,
                    address: String,
                ) = store.editRecipient(field, address)

                override fun onShowCcBcc() = store.showCcBcc()

                override fun onSelectFrom(key: String) = store.selectFrom(key)

                override fun onRemoveAttachment(id: String) = store.removeAttachment(id)

                override fun onRemoveQuote() = store.removeQuote()

                override fun onGoOnWithKept() = store.restoreOffered()

                override fun onDismissKept() = store.dismissKept()

                override fun onStartAnew() {
                    scope.launch { store.startAnew() }
                }
            }
        }

    // The body is a platform field of its own: leaving the composer does not close its keyboard, which would then lie
    // over the list, the Undo and "Draft saved".
    val view = LocalView.current

    fun hideKeyboard() {
        view.rootView.findFocus()?.clearFocus()
        ViewCompat.getWindowInsetsController(view)?.hide(WindowInsetsCompat.Type.ime())
    }

    fun submit(
        draft: Boolean,
        confirmed: Boolean = false,
    ) {
        hideKeyboard()
        scope.launch {
            when (val outcome = store.submit(draft, confirmed)) {
                is SubmitOutcome.Confirm -> asking = outcome.question
                SubmitOutcome.Sent -> onClosed(ComposeClosing(queued))
                SubmitOutcome.DraftSaved -> onClosed(ComposeClosing(ComposerStore.DRAFT_SAVED))
                SubmitOutcome.KeptOnPhone -> onClosed(ComposeClosing(ComposerStore.KEPT_ON_PHONE))
                is SubmitOutcome.Pending -> onClosed(ComposeClosing(null, outcome.send))
                else -> Unit
            }
        }
    }

    fun leave() {
        hideKeyboard()
        scope.launch {
            when (val outcome = store.leave()) {
                is LeaveOutcome.Close -> onClosed(ComposeClosing(outcome.notice))
                is LeaveOutcome.Stay -> leaveError = outcome.message
            }
        }
    }

    BackHandler { if (state.phase != ComposerPhase.Sending && state.phase != ComposerPhase.Saving) leave() }

    ComposeScreen(
        state = state,
        editing = editing,
        suggestions = if (focusedField != null) hits else emptyList(),
        focusRecipients = store.intent.focusesRecipients,
        onFocusRecipientField = { focusedField = it },
        onSend = { submit(draft = false) },
        onSaveDraft = { submit(draft = true) },
        onAttach = onAttach,
        onDiscard = {
            if (state.isDirty) {
                confirmingDiscard = true
            } else {
                store.discard()
                onClosed(ComposeClosing(null))
            }
        },
        onClose = ::leave,
        onRetry = { scope.launch { store.load() } },
        connections = connections,
        onOpenPage = onOpenPage,
    )

    asking?.let { question ->
        val words = questionWords(question)
        AlertDialog(
            onDismissRequest = { asking = null },
            title = { Text(stringResource(words.title)) },
            text = { Text(stringResource(words.text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        asking = null
                        submit(draft = false, confirmed = true)
                    },
                    modifier = Modifier.testTag(ComposeTags.SEND_AGAIN),
                ) { Text(stringResource(words.confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { asking = null }) { Text(stringResource(R.string.actions_cancel)) }
            },
        )
    }

    if (confirmingDiscard) {
        AlertDialog(
            onDismissRequest = { confirmingDiscard = false },
            title = { Text(stringResource(R.string.compose_discard_title)) },
            text = { Text(stringResource(R.string.compose_discard_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmingDiscard = false
                    store.discard()
                    onClosed(ComposeClosing(null))
                }) { Text(stringResource(R.string.compose_discard), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmingDiscard = false },
                ) { Text(stringResource(R.string.compose_keep_editing)) }
            },
        )
    }
    leaveError?.let { message ->
        AlertDialog(
            onDismissRequest = { leaveError = null },
            title = { Text(stringResource(R.string.compose_not_saved_title)) },
            text = { Text(message) },
            confirmButton = {
                TextButton(
                    onClick = {
                        leaveError = null
                        if (store.keepOnPhone()) onClosed(ComposeClosing(ComposerStore.KEPT_ON_PHONE))
                    },
                    modifier = Modifier.testTag(ComposeTags.KEEP_ON_PHONE),
                ) { Text(stringResource(R.string.compose_keep_on_phone)) }
            },
            dismissButton = {
                TextButton(onClick = { leaveError = null }) { Text(stringResource(R.string.compose_keep_editing)) }
                TextButton(onClick = {
                    leaveError = null
                    confirmingDiscard = true
                }) { Text(stringResource(R.string.compose_discard), color = MaterialTheme.colorScheme.error) }
            },
        )
    }
}
