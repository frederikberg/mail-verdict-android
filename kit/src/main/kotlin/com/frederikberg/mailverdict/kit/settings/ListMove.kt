package com.frederikberg.mailverdict.kit.settings

/** This list with the element at [from] taken out and put at [to]; the same list when either is outside it. */
fun <T> List<T>.movedTo(
    from: Int,
    to: Int,
): List<T> {
    if (from !in indices || to !in indices || from == to) return this
    return toMutableList().also { it.add(to, it.removeAt(from)) }
}

/** This list with the element at [index] moved one place up ([direction] -1) or down (1); the same list when it has nowhere to go. */
fun <T> List<T>.movedBy(
    index: Int,
    direction: Int,
): List<T> = movedTo(index, index + direction)

/** Where a row held by a finger belongs while it is dragged through a column of rows of [heights]. */
object DragReorder {
    /** The row's place in the list and how far it sits from the top of that place. */
    data class Position(
        val index: Int,
        val offset: Float,
    )

    /**
     * The row at [index], drawn [offset] below the top of its place, takes the place of a neighbour once its
     * middle passes the neighbour's middle. The offset is then measured from the new place, so the row stays
     * under the finger while its neighbours step aside.
     */
    fun settle(
        heights: List<Float>,
        index: Int,
        offset: Float,
    ): Position {
        var at = index
        var shift = offset
        while (true) {
            val middle = shift + heights[at] / 2
            when {
                at > 0 && middle < -heights[at - 1] / 2 -> {
                    at--
                    shift += heights[at]
                }
                at < heights.lastIndex && middle > heights[at] + heights[at + 1] / 2 -> {
                    shift -= heights[at + 1]
                    at++
                }
                else -> return Position(at, shift)
            }
        }
    }
}
