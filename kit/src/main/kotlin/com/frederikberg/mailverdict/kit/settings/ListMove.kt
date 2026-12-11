package com.frederikberg.mailverdict.kit.settings

/** This list with the element at [index] swapped one place up ([direction] -1) or down (1); the same list when it has nowhere to go. */
fun <T> List<T>.movedBy(
    index: Int,
    direction: Int,
): List<T> {
    val target = index + direction
    if (index !in indices || target !in indices) return this
    return toMutableList().also {
        it[index] = this[target]
        it[target] = this[index]
    }
}
