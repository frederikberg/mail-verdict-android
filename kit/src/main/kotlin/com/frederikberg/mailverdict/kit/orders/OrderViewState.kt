package com.frederikberg.mailverdict.kit.orders

import com.frederikberg.mailverdict.contract.ContractJson
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The kind control of the orders list: everything, goods, or tickets (which read as a timeline). */
enum class OrderKindFilter(
    val label: String,
    /** The server's `kind` parameter. */
    internal val apiKind: String,
) {
    All("All", "all"),
    Orders("Orders", "order"),
    Tickets("Tickets", "ticket"),
}

/** What the orders list shows: one kind, optionally only open entries and only favorites. The three combine. */
@Serializable
data class OrderViewState(
    val kind: OrderKindFilter = OrderKindFilter.All,
    val open: Boolean = false,
    val favorites: Boolean = false,
) {
    /** Tickets are read by the day they are for rather than by activity. */
    val isTimeline: Boolean get() = kind == OrderKindFilter.Tickets

    internal val state: String get() = if (open) "open" else "all"
    internal val sort: String get() = if (isTimeline) "event" else "activity"

    /** Names which list this is: a different one starts at its own start (the top, or today on the timeline). */
    val identity: String
        get() = "${kind.name.lowercase()}-${if (open) "open" else "any"}-${if (favorites) "fav" else "any"}"

    fun encode(): String = ContractJson.encodeToString(serializer(), this)

    companion object {
        /** A saved view, or the default view for anything unreadable; an unknown kind reads as All. */
        fun decode(text: String?): OrderViewState {
            if (text == null) return OrderViewState()
            val fields =
                runCatching { ContractJson.parseToJsonElement(text) as? JsonObject }
                    .getOrNull() ?: return OrderViewState()

            fun flag(name: String) =
                (fields[name] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false
            val kindName = (fields["kind"] as? JsonPrimitive)?.content
            return OrderViewState(
                kind = OrderKindFilter.entries.firstOrNull { it.name == kindName } ?: OrderKindFilter.All,
                open = flag("open"),
                favorites = flag("favorites"),
            )
        }
    }
}

/** Where the chosen view is kept between launches. */
interface OrderViewPersistence {
    fun load(): String?

    fun save(encoded: String)
}
