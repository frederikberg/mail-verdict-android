package com.frederikberg.mailverdict.kit.contacts

import kotlinx.serialization.Serializable

/**
 * A line the person removed from one of the form's lists, drawn where it was until the form closes, so Undo
 * puts it back in its place with what it held. [at] is its place among every line drawn, removed or not.
 */
@Serializable
data class RemovedLine<T>(
    val id: Long,
    val at: Int,
    val value: T,
)

/** One line as the form draws a list: a line it holds ([index] into the list), or one removed from it. */
sealed interface LineSlot<out T> {
    data class Kept<T>(
        val index: Int,
        val value: T,
    ) : LineSlot<T>

    data class Removed<T>(
        val line: RemovedLine<T>,
    ) : LineSlot<T>
}

/**
 * A list of the form and the lines removed from it, drawn together. A removed line keeps its place among
 * all the lines drawn, so removing another line or putting one back moves nothing else on the screen.
 * Serializable, so the form keeps its removed lines through a rotation and the end of the process.
 */
@Serializable
data class RemovedLines<T>(
    val lines: List<RemovedLine<T>> = emptyList(),
) {
    /** What is drawn, in order: [values] with the removed lines in their places. */
    fun slots(values: List<T>): List<LineSlot<T>> {
        val removed = ArrayDeque(lines.sortedBy { it.at })
        val out = ArrayList<LineSlot<T>>(values.size + lines.size)
        var next = 0
        while (next < values.size || removed.isNotEmpty()) {
            // A removed line whose place lies past the end (the list shrank under it) is drawn last.
            out +=
                if (removed.isNotEmpty() && (removed.first().at <= out.size || next == values.size)) {
                    LineSlot.Removed(removed.removeFirst())
                } else {
                    LineSlot.Kept(next, values[next++])
                }
        }
        return out
    }

    /** [values] without the line at [index], and that line kept where it was drawn. */
    fun remove(
        values: List<T>,
        index: Int,
        id: Long,
    ): Pair<List<T>, RemovedLines<T>> {
        val at = slots(values).indexOfFirst { it is LineSlot.Kept && it.index == index }
        return values.filterIndexed { i, _ -> i != index } to
            RemovedLines(lines + RemovedLine(id, at, values[index]))
    }

    /** [values] with the removed line [id] back in its place, as it was. */
    fun undo(
        values: List<T>,
        id: Long,
    ): Pair<List<T>, RemovedLines<T>> {
        val line = lines.firstOrNull { it.id == id } ?: return values to this
        val before = slots(values).takeWhile { it !is LineSlot.Removed || it.line.id != id }
        val index = before.count { it is LineSlot.Kept }
        val restored = values.toMutableList().apply { add(index.coerceAtMost(size), line.value) }
        return restored to RemovedLines(lines - line)
    }
}
