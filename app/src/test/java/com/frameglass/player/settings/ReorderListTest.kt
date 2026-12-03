package com.frameglass.player.settings

import org.junit.Assert.assertEquals
import org.junit.Test

/** The one rule both reorderable pages share: one item moves, and nothing else changes. */
class ReorderListTest {
    private val rows = listOf("a", "b", "c", "d")

    @Test
    fun anItemMovesEitherWay() {
        assertEquals(listOf("b", "c", "a", "d"), movedIn(rows, 0, 2))
        assertEquals(listOf("d", "a", "b", "c"), movedIn(rows, 3, 0))
    }

    @Test
    fun aMoveOutOfRangeOrInPlaceChangesNothing() {
        assertEquals(rows, movedIn(rows, 1, 1))
        assertEquals(rows, movedIn(rows, -1, 2))
        assertEquals(rows, movedIn(rows, 0, 4))
    }
}
