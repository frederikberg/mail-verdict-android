package com.frederikberg.mailverdict.kit.orders

import com.frederikberg.mailverdict.contract.OrderDetail
import com.frederikberg.mailverdict.contract.OrderListItem
import com.frederikberg.mailverdict.contract.OrderUpdateRequest

/** What a person can do to an order: the one list the detail's menu, a row's long-press menu and both swipes read. */
enum class OrderAction { Favorite, Close, Seal, Rewrite, Delete }

/** The flags an action's wording and request depend on. */
data class OrderFlags(
    val isFavorite: Boolean,
    val isOpen: Boolean,
    val isSealed: Boolean,
)

val OrderListItem.flags: OrderFlags get() = OrderFlags(isFavorite, isOpen, isSealed)

val OrderDetail.flags: OrderFlags get() = OrderFlags(isFavorite, isOpen, isSealed)

/** One menu entry: its wording for the current flags, a muted second line, and whether a divider goes above it. */
data class OrderActionEntry(
    val action: OrderAction,
    val title: String,
    val hint: String?,
    val isDestructive: Boolean,
    val separatorBefore: Boolean,
)

/** A flag flip: the request it amounts to and what to say once it landed. */
data class OrderToggle(
    val update: OrderUpdateRequest,
    val message: String,
)

object OrderActionSet {
    fun entries(flags: OrderFlags): List<OrderActionEntry> =
        listOf(
            OrderActionEntry(OrderAction.Favorite, title(OrderAction.Favorite, flags), null, false, false),
            OrderActionEntry(OrderAction.Close, title(OrderAction.Close, flags), null, false, false),
            OrderActionEntry(
                OrderAction.Seal,
                title(OrderAction.Seal, flags),
                if (flags.isSealed) "Mail is added again" else "Add no more mail",
                isDestructive = false,
                separatorBefore = false,
            ),
            OrderActionEntry(OrderAction.Rewrite, title(OrderAction.Rewrite, flags), null, false, true),
            OrderActionEntry(OrderAction.Delete, title(OrderAction.Delete, flags), null, true, true),
        )

    /** The wording of one action in its current state; also what a swipe shows. */
    fun title(
        action: OrderAction,
        flags: OrderFlags,
    ): String =
        when (action) {
            OrderAction.Favorite -> if (flags.isFavorite) "Unfavorite" else "Favorite"
            OrderAction.Close -> if (flags.isOpen) "Close" else "Reopen"
            OrderAction.Seal -> if (flags.isSealed) "Unseal" else "Seal"
            OrderAction.Rewrite -> "Rewrite summary"
            OrderAction.Delete -> "Delete order…"
        }

    /** The request of a flag-flipping action; null for rewrite and delete. Closing sends `is_open: false`, recorded as the person's decision. */
    fun toggle(
        action: OrderAction,
        flags: OrderFlags,
    ): OrderToggle? =
        when (action) {
            OrderAction.Favorite ->
                if (flags.isFavorite) {
                    OrderToggle(OrderUpdateRequest(isFavorite = false), "Removed from favorites")
                } else {
                    OrderToggle(OrderUpdateRequest(isFavorite = true), "Added to favorites")
                }
            OrderAction.Close ->
                if (flags.isOpen) {
                    OrderToggle(OrderUpdateRequest(isOpen = false), "Order closed")
                } else {
                    OrderToggle(OrderUpdateRequest(isOpen = true), "Order reopened")
                }
            OrderAction.Seal ->
                if (flags.isSealed) {
                    OrderToggle(OrderUpdateRequest(isSealed = false), "Order unsealed")
                } else {
                    OrderToggle(OrderUpdateRequest(isSealed = true), "Order sealed")
                }
            OrderAction.Rewrite, OrderAction.Delete -> null
        }

    const val REWRITE_MESSAGE = "Rewriting the summary…"
    const val DELETED_MESSAGE = "Order deleted"
}
