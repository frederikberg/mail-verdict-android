package com.frederikberg.mailverdict.kit.orders

/** The rows to show and the new rows held back behind a "New activity" control. */
data class StableRows<T>(
    val rows: List<T>,
    val held: List<T>,
)

/**
 * Keeps a live list from moving rows under a reader scrolled into it. At the top the fresh order is
 * shown at once. Scrolled down, every row already shown keeps its place with its content refreshed, a
 * row gone from [fresh] drops out, and a row new to it is held back rather than inserted above the
 * reader. Taking the held rows over is the fresh list wholesale: a row that moved while held has a
 * fresh position no merge of the two lists could derive.
 */
object StableOrder {
    fun <T, K> apply(
        shown: List<T>,
        fresh: List<T>,
        atTop: Boolean,
        key: (T) -> K,
    ): StableRows<T> {
        if (atTop) return StableRows(fresh, emptyList())
        val freshByKey = fresh.associateBy(key)
        val shownKeys = shown.mapTo(HashSet(), key)
        return StableRows(shown.mapNotNull { freshByKey[key(it)] }, fresh.filterNot { key(it) in shownKeys })
    }
}
