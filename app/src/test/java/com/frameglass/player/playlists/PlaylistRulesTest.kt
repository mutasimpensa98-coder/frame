package com.frameglass.player.playlists

import com.frameglass.data.api.PlayRef
import com.frameglass.data.api.PlaylistSource
import com.frameglass.data.api.QueueItem
import com.frameglass.data.api.TitleCard
import com.frameglass.data.api.TitleKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** How the app starts a queue and drags a row of a playlist (owner request of 2026-11-29), with no screen. */
class PlaylistRulesTest {
    private fun items(count: Int, gone: Set<Int> = emptySet()) =
        (0 until count).map { QueueItem(PlayRef(fileRowId = it.toLong()), "video $it", available = it !in gone) }

    private fun card(id: Long, unavailable: Boolean = false) = TitleCard(
        id = id, kind = TitleKind.MOVIE, name = "Title $id", year = null, coverPath = null, rating = null, progress = null,
        unavailable = unavailable, watched = false,
    )

    @Test
    fun playStartsOnTheVideoThatWasTapped() {
        val queue = QueueStarts.of(items(5), shuffle = false, startIndex = 3)!!
        assertEquals(PlayRef(fileRowId = 3), queue.current.ref)
        assertFalse(queue.shuffled)
    }

    @Test
    fun shuffleGivesAFixedOrderForFixedRandomness() {
        val first = QueueStarts.of(items(10), shuffle = true, random = Random(4))!!
        val again = QueueStarts.of(items(10), shuffle = true, random = Random(4))!!
        assertTrue(first.shuffled)
        assertEquals(first.order, again.order)
        assertEquals((0 until 10).toSet(), first.order.toSet())
    }

    @Test
    fun aListWithNothingOnStorageOpensNoPlayer() {
        assertNull(QueueStarts.of(items(3, gone = setOf(0, 1, 2)), shuffle = false))
        assertNull(QueueStarts.of(items(3, gone = setOf(0, 1, 2)), shuffle = true))
        assertNull(QueueStarts.of(emptyList(), shuffle = false))
    }

    @Test
    fun playAllOfLibraryTakesTheTitlesOnStorageInTheOrderShown() {
        val shown = listOf(card(4), card(9, unavailable = true), card(2))
        assertEquals(listOf(PlaylistSource.Title(4), PlaylistSource.Title(2)), QueueStarts.ofTitles(shown))
        assertTrue(QueueStarts.ofTitles(emptyList()).isEmpty())
    }

    @Test
    fun onlyAPressOnTheColumnOfHandlesLiftsARow() {
        assertTrue(RowDragRules.onHandle(fromEnd = 10f, zone = 64f))
        assertTrue(RowDragRules.onHandle(fromEnd = 64f, zone = 64f))
        assertFalse(RowDragRules.onHandle(fromEnd = 65f, zone = 64f))
        assertFalse(RowDragRules.onHandle(fromEnd = -1f, zone = 64f))
    }

    @Test
    fun aDropSavesTheOrderOfTheDragOnlyWhenTheRowMoved() {
        val saved = listOf(1L, 2L, 3L, 4L)
        assertEquals(listOf(2L, 3L, 1L, 4L), RowDragRules.toSave(saved, listOf(2L, 3L, 1L, 4L), from = 0, to = 2))
        // Lifted and put back where it was: nothing to save.
        assertNull(RowDragRules.toSave(saved, saved, from = 1, to = 1))
        assertNull(RowDragRules.toSave(saved, null, from = 0, to = 2))
    }

    @Test
    fun aListThatChangedUnderTheDragIsNotOverwritten() {
        // A video joined the list while the row was in the air: the order of the drag was made from the old list.
        val saved = listOf(1L, 2L, 3L, 4L, 5L)
        assertNull(RowDragRules.toSave(saved, listOf(2L, 3L, 1L, 4L), from = 0, to = 2))
        assertNull(RowDragRules.toSave(listOf(1L, 2L), listOf(2L, 3L, 1L), from = 0, to = 2))
    }
}
