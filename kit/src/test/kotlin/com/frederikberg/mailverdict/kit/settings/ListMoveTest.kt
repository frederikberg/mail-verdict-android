package com.frederikberg.mailverdict.kit.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class ListMoveTest {
    @Test
    fun anElementMovesToAnyPlaceAndABadPlaceChangesNothing() {
        val list = listOf("a", "b", "c", "d")

        assertEquals(listOf("b", "c", "d", "a"), list.movedTo(0, 3))
        assertEquals(listOf("d", "a", "b", "c"), list.movedTo(3, 0))
        assertEquals(list, list.movedTo(1, 1))
        assertEquals(list, list.movedTo(1, 4))
        assertEquals(list, list.movedTo(-1, 2))
    }

    @Test
    fun oneStepUpOrDownSwapsWithTheNeighbourAndStopsAtTheEnds() {
        val list = listOf("a", "b", "c")

        assertEquals(listOf("b", "a", "c"), list.movedBy(1, -1))
        assertEquals(listOf("a", "c", "b"), list.movedBy(1, 1))
        assertEquals(list, list.movedBy(0, -1))
        assertEquals(list, list.movedBy(2, 1))
    }

    @Test
    fun aDraggedRowTakesAPlaceOnlyOncePastTheMiddleOfItsNeighbour() {
        val heights = listOf(40f, 60f, 40f)

        assertEquals(DragReorder.Position(0, 49f), DragReorder.settle(heights, 0, 49f))
        // Its middle (20 + 51 = 71) is past the neighbour's middle (40 + 30 = 70): they swap and the offset is
        // measured from the place it now holds, which starts after the neighbour's height of 60.
        assertEquals(DragReorder.Position(1, -9f), DragReorder.settle(heights, 0, 51f))
        assertEquals(DragReorder.Position(2, 40f), DragReorder.settle(heights, 0, 140f))
    }

    @Test
    fun aRowDraggedUpSettlesTheSameWayAndAFastDragCrossesSeveralRows() {
        val heights = listOf(50f, 50f, 50f, 50f)

        assertEquals(DragReorder.Position(2, -24f), DragReorder.settle(heights, 3, -74f))
        assertEquals(DragReorder.Position(0, -10f), DragReorder.settle(heights, 3, -160f))
        assertEquals(DragReorder.Position(3, 10f), DragReorder.settle(heights, 0, 160f))
    }
}
