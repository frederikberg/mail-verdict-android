package com.frederikberg.mailverdict.kit.contacts

import org.junit.Assert.assertEquals
import org.junit.Test

class RemovedLinesTest {
    /** What the form draws, as text: a kept line by its value, a removed one in brackets. */
    private fun drawn(
        values: List<String>,
        removed: RemovedLines<String>,
    ) = removed.slots(values).map {
        when (it) {
            is LineSlot.Kept -> it.value
            is LineSlot.Removed -> "[${it.line.value}]"
        }
    }

    /**
     * Two lines removed and the first put back: every line is drawn where it was the whole time, and the list
     * the form saves gets the line back in its old place.
     */
    @Test
    fun removedLinesStayInPlaceAndComeBackWhereTheyWere() {
        val start = listOf("a", "b", "c", "d")
        val (afterB, one) = RemovedLines<String>().remove(start, 1, id = 1)
        val (afterD, two) = one.remove(afterB, 2, id = 2)

        assertEquals(listOf("a", "c"), afterD)
        assertEquals(listOf("a", "[b]", "c", "[d]"), drawn(afterD, two))

        val (backB, three) = two.undo(afterD, 1)
        assertEquals(listOf("a", "b", "c"), backB)
        assertEquals(listOf("a", "b", "c", "[d]"), drawn(backB, three))

        val (backD, none) = three.undo(backB, 2)
        assertEquals(start, backD)
        assertEquals(start, drawn(backD, none))
    }

    /** Removing the line next to a removed one, then undoing in the other order, keeps the order of the four. */
    @Test
    fun neighboursRemovedAndRestoredInAnyOrderKeepTheirOrder() {
        val start = listOf("a", "b", "c")
        val (r1, s1) = RemovedLines<String>().remove(start, 0, id = 1)
        val (r2, s2) = s1.remove(r1, 0, id = 2)
        assertEquals(listOf("[a]", "[b]", "c"), drawn(r2, s2))

        val (u1, t1) = s2.undo(r2, 2)
        assertEquals(listOf("b", "c"), u1)
        val (u2, t2) = t1.undo(u1, 1)
        assertEquals(start, u2)
        assertEquals(start, drawn(u2, t2))
    }

    /** A line added after a removal goes to the end; the removed one keeps its place above it. */
    @Test
    fun aLineAddedAfterARemovalGoesBelowIt() {
        val (rest, removed) = RemovedLines<String>().remove(listOf("a", "b"), 1, id = 1)
        assertEquals(listOf("a", "[b]", "new"), drawn(rest + "new", removed))
        assertEquals(listOf("a", "b", "new"), removed.undo(rest + "new", 1).first)
    }
}
