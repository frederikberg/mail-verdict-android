package com.frederikberg.mailverdict.orders

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.FileProvider
import com.frederikberg.mailverdict.AppGraph
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.OrderDocumentOut
import com.frederikberg.mailverdict.contract.OrderFactOut
import com.frederikberg.mailverdict.contract.OrderMailOut
import com.frederikberg.mailverdict.kit.live.OfflineNotice
import com.frederikberg.mailverdict.kit.net.ApiError
import com.frederikberg.mailverdict.kit.net.RawBody
import com.frederikberg.mailverdict.kit.orders.OrderAction
import com.frederikberg.mailverdict.kit.orders.OrderDay
import com.frederikberg.mailverdict.kit.orders.copyText
import com.frederikberg.mailverdict.kit.orders.linkUrl
import com.frederikberg.mailverdict.kit.session.Connection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * One order wired to its store. What changes here also changes the list's row at once, and an order
 * that is gone (deleted here or elsewhere, or emptied) closes the screen.
 */
@Composable
fun OrderDetailRoute(
    graph: AppGraph,
    connection: Connection,
    orderId: String,
    onBack: () -> Unit,
    onOpenCode: (factId: String) -> Unit,
    onOpenMail: (messageId: String, folderId: String?) -> Unit,
) {
    val context = LocalContext.current
    val store = remember(connection, orderId) { graph.orderDetailStore(connection, orderId) }
    val list = remember(connection) { graph.orderListStore(connection, context) }
    val state by store.state.collectAsState()
    val reachability by connection.reachability.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var pendingRemove by remember { mutableStateOf<OrderMailOut?>(null) }
    var pendingDeleteFile by remember { mutableStateOf<OrderDocumentOut?>(null) }
    val couldNotUpdate = stringResource(R.string.orders_could_not_update)
    val couldNotAdd = stringResource(R.string.orders_could_not_add)
    val couldNotOpen = stringResource(R.string.orders_could_not_open)
    val copied = stringResource(R.string.orders_copied)
    val gone = stringResource(R.string.orders_gone)

    LaunchedEffect(store) { store.load() }
    LaunchedEffect(state.wasDeleted) {
        if (!state.wasDeleted) return@LaunchedEffect
        list.forget(orderId)
        if (!deleting) Toast.makeText(context, gone, Toast.LENGTH_SHORT).show()
        onBack()
    }

    /** Runs a change and shows the list's row as it now stands; a refusal is said, never swallowed. */
    fun change(block: suspend () -> String?) {
        scope.launch {
            try {
                val message = block()
                store.state.value.order
                    ?.takeUnless { store.state.value.wasDeleted }
                    ?.let { list.replace(it.listItem) }
                message?.let { snackbar.showSnackbar(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiError) {
                deleting = false
                snackbar.showSnackbar(couldNotUpdate.format(e.userMessage))
            }
        }
    }

    val pickers =
        rememberOrderFilePickers(
            onPicked = store::addFile,
            onFailure = { message -> scope.launch { snackbar.showSnackbar(couldNotAdd.format(message)) } },
        )

    fun copy(fact: OrderFactOut) {
        val text = fact.copyText ?: return
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(fact.label, text))
        scope.launch { snackbar.showSnackbar(copied) }
    }

    OrderDetailScreen(
        state = state,
        today = remember { OrderDay.today() },
        offline = OfflineNotice.make(reachability, state.savedAtMs),
        snackbar = snackbar,
        codeImage = store::codeImage,
        callbacks =
            OrderDetailCallbacks(
                onBack = onBack,
                onRetry = { scope.launch { store.load() } },
                onAction = { action ->
                    if (action == OrderAction.Delete) confirmDelete = true else change { store.perform(action) }
                },
                onKind = { kind ->
                    change {
                        store.setKind(kind)
                        null
                    }
                },
                onOpenCode = { onOpenCode(it.id) },
                onFact = { fact -> fact.linkUrl?.let { openLink(context, it) } ?: copy(fact) },
                onCopyFact = ::copy,
                onOpenDocument = { document ->
                    scope.launch {
                        try {
                            openDocument(context, graph, store.download(document), document)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: ApiError) {
                            snackbar.showSnackbar(couldNotOpen.format(e.userMessage))
                        }
                    }
                },
                onDeleteDocument = { pendingDeleteFile = it },
                onDismissUpload = store::dismissUpload,
                onAddFile = pickers.pickFiles,
                onAddPhoto = pickers.pickPhotos,
                onOpenMail = { mail -> mail.messageId?.let { onOpenMail(it, mail.folderId) } },
                onRemoveMail = { pendingRemove = it },
            ),
    )

    if (confirmDelete) {
        DeleteOrderDialog(
            onConfirm = {
                confirmDelete = false
                deleting = true
                change { store.perform(OrderAction.Delete) }
            },
            onDismiss = { confirmDelete = false },
        )
    }
    pendingRemove?.let { mail ->
        ConfirmDialog(
            title = stringResource(R.string.orders_remove_mail_title),
            message = stringResource(R.string.orders_remove_mail_message),
            confirm = stringResource(R.string.orders_remove),
            onConfirm = {
                pendingRemove = null
                change {
                    store.detachMail(mail)
                    null
                }
            },
            onDismiss = { pendingRemove = null },
        )
    }
    pendingDeleteFile?.let { document ->
        ConfirmDialog(
            title = stringResource(R.string.orders_delete_file_title),
            message = stringResource(R.string.orders_delete_file_message, document.filename),
            confirm = stringResource(R.string.orders_delete_confirm),
            onConfirm = {
                pendingDeleteFile = null
                change {
                    store.deleteFile(document)
                    null
                }
            },
            onDismiss = { pendingDeleteFile = null },
        )
    }
}

/** A web address of a fact leaves the app for the browser. */
private fun openLink(
    context: Context,
    url: String,
) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        // Nothing on the phone opens web addresses; there is nothing more to do.
    }
}

/** Writes the document into the cache the file provider serves and hands it to whichever app opens that type. */
private suspend fun openDocument(
    context: Context,
    graph: AppGraph,
    body: RawBody,
    document: OrderDocumentOut,
) {
    val file =
        withContext(Dispatchers.IO) {
            File(graph.mailCacheRoot, "attachments/order-${document.id}/${safeFileName(document.filename)}").also {
                it.parentFile?.mkdirs()
                it.writeBytes(body.data)
            }
        }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val intent =
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, document.contentType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent.createChooser(intent, document.filename).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

private fun safeFileName(name: String): String =
    name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").take(120).ifBlank { "document" }
