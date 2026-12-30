package com.frederikberg.mailverdict.spamreview

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.contract.SpamReviewItem
import com.frederikberg.mailverdict.kit.format.MailFormat
import com.frederikberg.mailverdict.kit.spamreview.SpamReviewState
import com.frederikberg.mailverdict.maillist.PageAhead
import com.frederikberg.mailverdict.ui.FeatureOff

object SpamReviewTags {
    const val LIST = "spamreview-list"
    const val EMPTY = "spamreview-empty"
    const val OFF = "spamreview-off"
    const val ERROR = "spamreview-error"
    const val MENU = "spamreview-menu"
    const val ALL_GOOD = "spamreview-all-good"
    const val ALL_SPAM = "spamreview-all-spam"
    const val CONFIRM = "spamreview-confirm"
    const val LOADING_MORE = "spamreview-loading-more"

    fun row(messageId: String) = "spamreview-row:$messageId"

    fun notSpam(messageId: String) = "spamreview-not-spam:$messageId"

    fun spam(messageId: String) = "spamreview-spam:$messageId"
}

class SpamReviewCallbacks(
    val onBack: () -> Unit,
    val onRetry: () -> Unit,
    val onOpen: (SpamReviewItem) -> Unit,
    val onDecide: (SpamReviewItem, isSpam: Boolean) -> Unit,
    val onDecideAll: (isSpam: Boolean) -> Unit,
    val onLoadMore: () -> Unit,
    val onOpenRules: () -> Unit = {},
)

/**
 * Every message the filter calls spam that nobody has ruled on yet, across every account and folder:
 * each row says why it was flagged and is ruled Not spam or Spam with its buttons or a swipe, and the
 * menu rules every listed row at once after asking. A row leaves once the server accepted its ruling.
 * [accountNames] names the account on each row when there is more than one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpamReviewScreen(
    state: SpamReviewState,
    accountNames: Map<String, String>,
    deciding: Set<String>,
    snackbar: SnackbarHostState,
    callbacks: SpamReviewCallbacks,
    /** Spam detection is off for every account, so nothing will ever stand here. */
    switchedOff: Boolean = false,
) {
    var menuOpen by remember { mutableStateOf(false) }
    var pendingBulk by rememberSaveable { mutableStateOf<Boolean?>(null) }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.spamreview_title))
                        if (state.hasLoaded) {
                            Text(
                                stringResource(R.string.spamreview_count, state.countLabel),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = callbacks.onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { menuOpen = true }, modifier = Modifier.testTag(SpamReviewTags.MENU)) {
                            Icon(
                                Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.spamreview_options),
                            )
                        }
                        val canBulk = state.items.isNotEmpty() && !state.isBulkRunning
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.spamreview_all_good)) },
                                enabled = canBulk,
                                onClick = {
                                    menuOpen = false
                                    pendingBulk = false
                                },
                                modifier = Modifier.testTag(SpamReviewTags.ALL_GOOD),
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.spamreview_all_spam)) },
                                enabled = canBulk,
                                onClick = {
                                    menuOpen = false
                                    pendingBulk = true
                                },
                                modifier = Modifier.testTag(SpamReviewTags.ALL_SPAM),
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            state.errorMessage?.let {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .testTag(SpamReviewTags.ERROR),
                ) {
                    Text(
                        stringResource(R.string.spamreview_error, it),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = callbacks.onRetry) { Text(stringResource(R.string.spamreview_retry)) }
                }
            }
            when {
                state.isLoading && state.items.isEmpty() ->
                    CircularProgressIndicator(Modifier.padding(24.dp).align(Alignment.CenterHorizontally))
                state.hasLoaded && state.items.isEmpty() && switchedOff ->
                    FeatureOff(
                        stringResource(R.string.spamreview_off),
                        stringResource(R.string.feature_off_open_rules),
                        callbacks.onOpenRules,
                        Modifier.testTag(SpamReviewTags.OFF),
                    )
                state.hasLoaded && state.items.isEmpty() ->
                    Text(
                        stringResource(R.string.spamreview_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier =
                            Modifier
                                .padding(
                                    24.dp,
                                ).align(Alignment.CenterHorizontally)
                                .testTag(SpamReviewTags.EMPTY),
                    )
                else -> ReviewList(state, accountNames, deciding, callbacks)
            }
        }
    }
    pendingBulk?.let { isSpam ->
        val count = state.items.size
        AlertDialog(
            onDismissRequest = { pendingBulk = null },
            title = {
                Text(
                    pluralStringResource(
                        if (isSpam) {
                            R.plurals.spamreview_confirm_spam_title
                        } else {
                            R.plurals.spamreview_confirm_not_spam_title
                        },
                        count,
                        count,
                    ),
                )
            },
            text = {
                Text(
                    stringResource(
                        if (isSpam) {
                            R.string.spamreview_confirm_spam_text
                        } else {
                            R.string.spamreview_confirm_not_spam_text
                        },
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingBulk = null
                        callbacks.onDecideAll(isSpam)
                    },
                    modifier = Modifier.testTag(SpamReviewTags.CONFIRM),
                ) {
                    Text(stringResource(if (isSpam) R.string.spamreview_all_spam else R.string.spamreview_all_good))
                }
            },
            dismissButton = { TextButton(onClick = { pendingBulk = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun ReviewList(
    state: SpamReviewState,
    accountNames: Map<String, String>,
    deciding: Set<String>,
    callbacks: SpamReviewCallbacks,
) {
    val listState = rememberLazyListState()
    PageAhead(listState, state.items.size, state.hasMore, false, callbacks.onLoadMore, {})
    LazyColumn(Modifier.fillMaxSize().testTag(SpamReviewTags.LIST), state = listState) {
        items(state.items, key = { it.messageId }) { item ->
            val busy = state.isBulkRunning || item.messageId in deciding
            SwipeToRule(item, enabled = !busy, onDecide = callbacks.onDecide) {
                ReviewRow(
                    item = item,
                    accountName = accountNames.takeIf { it.size > 1 }?.get(item.accountId),
                    busy = busy,
                    callbacks = callbacks,
                )
            }
            HorizontalDivider()
        }
        // Below the rows, never above them: nothing appears over the reader's place.
        if (state.isLoadingMore) {
            item(key = "loading-more") {
                Box(Modifier.fillMaxWidth().padding(16.dp).testTag(SpamReviewTags.LOADING_MORE)) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                }
            }
        }
    }
}

/** Swiping right rules a row Not spam, left Spam: one swipe is one ruling, and the row leaves once the server took it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeToRule(
    item: SpamReviewItem,
    enabled: Boolean,
    onDecide: (SpamReviewItem, Boolean) -> Unit,
    content: @Composable () -> Unit,
) {
    val currentItem by rememberUpdatedState(item)
    val decide by rememberUpdatedState(onDecide)
    val state = rememberSwipeToDismissBoxState()
    LaunchedEffect(state.currentValue) {
        val value = state.currentValue
        if (value == SwipeToDismissBoxValue.Settled) return@LaunchedEffect
        decide(currentItem, value == SwipeToDismissBoxValue.EndToStart)
        state.snapTo(SwipeToDismissBoxValue.Settled)
    }
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = enabled,
        enableDismissFromEndToStart = enabled,
        backgroundContent = {
            val colors = MaterialTheme.colorScheme
            val toSpam = state.dismissDirection == SwipeToDismissBoxValue.EndToStart
            Box(
                Modifier
                    .fillMaxSize()
                    .background(if (toSpam) colors.errorContainer else colors.primaryContainer)
                    .padding(horizontal = 20.dp),
                contentAlignment = if (toSpam) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                Text(
                    stringResource(if (toSpam) R.string.spamreview_spam else R.string.spamreview_not_spam),
                    color = if (toSpam) colors.onErrorContainer else colors.onPrimaryContainer,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        },
    ) {
        Surface { content() }
    }
}

@Composable
private fun ReviewRow(
    item: SpamReviewItem,
    accountName: String?,
    busy: Boolean,
    callbacks: SpamReviewCallbacks,
) {
    val colors = MaterialTheme.colorScheme
    val locale = LocalConfiguration.current.locales[0]
    Column(
        Modifier
            .fillMaxWidth()
            .clickable { callbacks.onOpen(item) }
            .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 6.dp)
            .testTag(SpamReviewTags.row(item.messageId)),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    MailFormat.senderName(item.fromAddr),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (item.isJunk) {
                    Chip(stringResource(R.string.spamreview_junk), colors.tertiaryContainer, colors.onTertiaryContainer)
                }
                accountName?.let { Chip(it, colors.secondaryContainer, colors.onSecondaryContainer) }
            }
            Text(
                MailFormat.listDate(item.receivedAt),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
            )
        }
        // The address, and the envelope sender when it differs: a display name alone is what a forged sender fakes.
        Text(
            MailFormat.email(item.fromAddr),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        MailFormat.distinctEnvelopeSender(item.envelopeSender, item.fromAddr)?.let {
            Text(
                stringResource(R.string.spamreview_envelope_sender, it),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            item.subject?.takeIf { it.isNotBlank() } ?: stringResource(R.string.spamreview_no_subject),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        item.reasoning?.takeIf { it.isNotBlank() }?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                fontStyle = FontStyle.Italic,
                color = colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                item.modelUsed.orEmpty(),
                style = MaterialTheme.typography.labelSmall,
                color = colors.outline,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(
                onClick = { callbacks.onDecide(item, false) },
                enabled = !busy,
                modifier = Modifier.testTag(SpamReviewTags.notSpam(item.messageId)),
            ) { Text(stringResource(R.string.spamreview_not_spam)) }
            OutlinedButton(
                onClick = { callbacks.onDecide(item, true) },
                enabled = !busy,
                modifier = Modifier.testTag(SpamReviewTags.spam(item.messageId)),
            ) {
                Text(
                    stringResource(R.string.spamreview_spam),
                    color = if (busy) colors.onSurfaceVariant else colors.error,
                )
            }
        }
    }
}

@Composable
private fun Chip(
    text: String,
    background: androidx.compose.ui.graphics.Color,
    foreground: androidx.compose.ui.graphics.Color,
) {
    Surface(shape = MaterialTheme.shapes.small, color = background) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = foreground,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
        )
    }
}
