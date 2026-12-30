package com.frederikberg.mailverdict.orders

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.frederikberg.mailverdict.R
import com.frederikberg.mailverdict.kit.orders.OrderAction
import com.frederikberg.mailverdict.kit.orders.OrderActionSet
import com.frederikberg.mailverdict.kit.orders.OrderFlags
import com.frederikberg.mailverdict.kit.orders.OrderIcon

/** The colours the wallet marks state with: open status blue, a ticket's day orange, a favorite gold. */
object OrderColors {
    val Open = Color(0xFF2F6FDB)
    val Day = Color(0xFFE07A00)
    val Favorite = Color(0xFFE5A800)
}

/** An order's icon: its emoji on a tile tinted by the icon's own hue. */
@Composable
fun OrderTile(
    icon: String,
    size: Dp,
) {
    val tile = OrderIcon.of(icon)
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(size / 4))
            .background(Color.hsv(tile.hue, 0.45f, 0.95f, alpha = 0.3f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(tile.emoji, fontSize = (size.value * 0.5f).sp)
    }
}

/** A small rounded label: an order's status or a ticket's day. */
@Composable
fun OrderChip(
    text: String,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Surface(color = tint.copy(alpha = 0.14f), shape = RoundedCornerShape(6.dp), modifier = modifier) {
        Text(
            text,
            color = tint,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

/** The order actions as menu items, for a row's long-press menu and the detail's options menu alike. */
@Composable
fun OrderActionMenuItems(
    flags: OrderFlags,
    onSelect: (OrderAction) -> Unit,
) {
    OrderActionSet.entries(flags).forEach { entry ->
        if (entry.separatorBefore) HorizontalDivider()
        DropdownMenuItem(
            text = {
                Column {
                    Text(
                        entry.title,
                        color = if (entry.isDestructive) MaterialTheme.colorScheme.error else Color.Unspecified,
                    )
                    entry.hint?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            onClick = { onSelect(entry.action) },
            modifier = Modifier.testTag(OrdersTags.action(entry.action)),
        )
    }
}

/** Deleting an order cannot be undone, so every way to it asks first. */
@Composable
fun DeleteOrderDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.orders_delete_title)) },
        text = { Text(stringResource(R.string.orders_delete_message)) },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.testTag(OrdersTags.CONFIRM)) {
                Text(stringResource(R.string.orders_delete_confirm), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.orders_cancel)) } },
    )
}

/** A question with one destructive answer: removing a mail, deleting a file. */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.testTag(OrdersTags.CONFIRM)) {
                Text(confirm, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.orders_cancel)) } },
    )
}

/**
 * A row that swipes from the start to close or reopen and from the end to favorite. One swipe is one
 * action: the box settles on a dismissed value once, the action runs, and the row goes back to rest.
 */
@Composable
fun OrderSwipeRow(
    id: String,
    flags: OrderFlags,
    onAction: (OrderAction) -> Unit,
    content: @Composable () -> Unit,
) {
    val currentFlags by rememberUpdatedState(flags)
    val currentOnAction by rememberUpdatedState(onAction)
    val state = rememberSwipeToDismissBoxState()
    LaunchedEffect(state.currentValue) {
        val value = state.currentValue
        if (value == SwipeToDismissBoxValue.Settled) return@LaunchedEffect
        currentOnAction(if (value == SwipeToDismissBoxValue.StartToEnd) OrderAction.Close else OrderAction.Favorite)
        state.snapTo(SwipeToDismissBoxValue.Settled)
    }
    SwipeToDismissBox(
        state = state,
        modifier = Modifier.testTag(OrdersTags.swipe(id)),
        backgroundContent = {
            val toEnd = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            val toStart = state.dismissDirection == SwipeToDismissBoxValue.EndToStart
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        when {
                            toEnd -> OrderColors.Open.copy(alpha = 0.25f)
                            toStart -> OrderColors.Favorite.copy(alpha = 0.3f)
                            else -> Color.Transparent
                        },
                    ).padding(horizontal = 20.dp),
                contentAlignment = if (toEnd) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                when {
                    toEnd ->
                        Text(
                            OrderActionSet.title(OrderAction.Close, currentFlags),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    toStart ->
                        Text(
                            OrderActionSet.title(OrderAction.Favorite, currentFlags),
                            style = MaterialTheme.typography.labelLarge,
                        )
                }
            }
        },
    ) {
        Surface { content() }
    }
}

object OrdersTags {
    const val OFF = "orders-off"
    const val LIST = "orders-list"
    const val TIMELINE = "orders-timeline"
    const val TODAY_MARKER = "orders-today-marker"
    const val TODAY = "orders-today"
    const val FILTER = "orders-filter"
    const val CHIP_OPEN = "orders-chip-open"
    const val CHIP_FAVORITES = "orders-chip-favorites"
    const val NEW_ACTIVITY = "orders-new-activity"
    const val EMPTY = "orders-empty"
    const val ERROR = "orders-error"
    const val OFFLINE = "orders-offline"
    const val ADD = "orders-add"
    const val MORE = "orders-more"
    const val CATCH_UP = "orders-catch-up"
    const val CONFIRM = "orders-confirm"
    const val DETAIL = "order-detail"
    const val OPTIONS = "order-options"
    const val ADD_FILE = "order-add-file"
    const val ADD_PHOTO = "order-add-photo"
    const val CODE_SCREEN = "order-code-screen"
    const val CODE_CLOSE = "order-code-close"

    fun kind(name: String) = "orders-kind-$name"

    fun row(id: String) = "order:$id"

    fun swipe(id: String) = "order-swipe:$id"

    fun action(action: OrderAction) = "order-action-${action.name.lowercase()}"

    fun code(factId: String) = "order-code:$factId"

    fun fact(factId: String) = "order-fact:$factId"

    fun document(id: String) = "order-document:$id"

    fun deleteDocument(id: String) = "order-document-delete:$id"

    fun mail(key: String) = "order-mail:$key"

    fun removeMail(key: String) = "order-mail-remove:$key"

    fun upload(id: String) = "order-upload:$id"
}
