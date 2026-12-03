package com.frameglass.data.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Playlists, shuffle and repeat (owner request of 2026-11-29): the queue and the list as pure rules. */
class QueueRulesTest {
    private fun item(number: Int, available: Boolean = true) =
        QueueItem(PlayRef(fileRowId = number.toLong()), "video $number", available = available)

    private fun items(count: Int, gone: Set<Int> = emptySet()) = (0 until count).map { item(it, it !in gone) }

    private fun PlayQueue.playing(): Int = order[position]

    /** The places a queue plays from where it stands to its end, the current one first. */
    private fun played(start: PlayQueue, wrap: Boolean = false, limit: Int = 50): List<Int> {
        val out = arrayListOf(start.playing())
        var queue = start
        while (out.size < limit) {
            val next = QueueRules.after(queue, wrap) ?: break
            queue = QueueRules.movedTo(queue, next)
            out += queue.playing()
        }
        return out
    }

    @Test
    fun aQueueStartsWhereItWasAskedAndPlaysOnInListOrder() {
        val queue = QueueRules.start(items(5), startIndex = 2)!!
        assertEquals(2, queue.playing())
        assertFalse(queue.shuffled)
        assertEquals(listOf(2, 3, 4), played(queue))
        assertNull(QueueRules.after(QueueRules.movedTo(queue, 4), wrap = false))
    }

    @Test
    fun aStartThatIsGoneMovesToTheNextVideoOnStorage() {
        assertEquals(2, QueueRules.start(items(4, gone = setOf(0, 1)))!!.playing())
        // Nothing after it is left, so the search comes round to the start of the list.
        assertEquals(0, QueueRules.start(items(4, gone = setOf(2, 3)), startIndex = 2)!!.playing())
        assertEquals(3, QueueRules.start(items(4), startIndex = 99)!!.playing())
    }

    @Test
    fun aListWithNothingOnStorageMakesNoQueue() {
        assertNull(QueueRules.start(emptyList()))
        assertNull(QueueRules.start(items(3, gone = setOf(0, 1, 2))))
        assertNull(QueueRules.startShuffled(items(3, gone = setOf(0, 1, 2)), Random(1)))
    }

    @Test
    fun videosThatAreGoneAreSkippedBothWaysAndStayInTheQueue() {
        val queue = QueueRules.start(items(6, gone = setOf(1, 2, 4)))!!
        assertEquals(6, queue.size)
        assertEquals(listOf(0, 3, 5), played(queue))
        val last = QueueRules.movedTo(queue, 5)
        assertEquals(3, QueueRules.before(last, wrap = false))
        assertEquals(0, QueueRules.before(QueueRules.movedTo(queue, 3), wrap = false))
        assertNull(QueueRules.before(queue, wrap = false))
    }

    @Test
    fun repeatAllGoesRoundAndRepeatOffStops() {
        val last = QueueRules.movedTo(QueueRules.start(items(3))!!, 2)
        assertNull(QueueRules.after(last, wrap = false))
        assertEquals(0, QueueRules.after(last, wrap = true))
        assertEquals(listOf(2, 0, 1, 2, 0), played(last, wrap = true, limit = 5))
        // Backwards from the first video, repeat all goes to the last one.
        assertEquals(2, QueueRules.before(QueueRules.start(items(3))!!, wrap = true))
    }

    @Test
    fun repeatAllWithOneVideoLeftPlaysItAgain() {
        val queue = QueueRules.start(items(3, gone = setOf(0, 2)))!!
        assertEquals(1, queue.playing())
        assertNull(QueueRules.after(queue, wrap = false))
        assertEquals(1, QueueRules.after(queue, wrap = true))
        assertEquals(1, QueueRules.before(queue, wrap = true))
    }

    @Test
    fun aShuffleStartPlaysEveryVideoOnceInAFixedOrder() {
        val queue = QueueRules.startShuffled(items(20), Random(7))!!
        assertTrue(queue.shuffled)
        val order = played(queue)
        assertEquals(20, order.size)
        assertEquals((0 until 20).toSet(), order.toSet())
        assertTrue("a shuffle of twenty that leaves the list as it was", order != (0 until 20).toList())
        // The same randomness gives the same order, which is what fixes a test.
        assertEquals(order, played(QueueRules.startShuffled(items(20), Random(7))!!))
    }

    @Test
    fun aShuffleStartSkipsWhatIsGone() {
        val queue = QueueRules.startShuffled(items(10, gone = setOf(0, 3, 4, 9)), Random(3))!!
        val order = played(queue)
        assertEquals(setOf(1, 2, 5, 6, 7, 8), order.toSet())
        assertEquals(6, order.size)
    }

    @Test
    fun turningShuffleOnKeepsTheVideoThatPlaysAndRepeatsNothing() {
        val playing = QueueRules.movedTo(QueueRules.start(items(12))!!, 5)
        val shuffled = QueueRules.shuffled(playing, Random(11))
        assertTrue(shuffled.shuffled)
        assertEquals(5, shuffled.playing())
        assertEquals(0, shuffled.position)
        val order = played(shuffled)
        // Everything comes once, the videos before the fifth among them: none is lost by turning shuffle on late.
        assertEquals(12, order.size)
        assertEquals((0 until 12).toSet(), order.toSet())
        assertNull(QueueRules.before(shuffled, wrap = false))
    }

    @Test
    fun theShuffledOrderStaysAsItWasWhileTheQueuePlays() {
        val shuffled = QueueRules.startShuffled(items(8), Random(5))!!
        val moved = QueueRules.movedTo(shuffled, 4)
        assertEquals(shuffled.order, moved.order)
        // Round again with repeat all: the same order, not a new shuffle.
        val round = played(shuffled, wrap = true, limit = 16)
        assertEquals(round.take(8), round.drop(8))
    }

    @Test
    fun turningShuffleOffGoesOnInListOrderFromTheVideoThatPlays() {
        val shuffled = QueueRules.startShuffled(items(9), Random(2))!!
        val somewhere = QueueRules.movedTo(shuffled, 6)
        val now = somewhere.playing()
        val plain = QueueRules.unshuffled(somewhere)
        assertFalse(plain.shuffled)
        assertEquals(now, plain.playing())
        assertEquals((0 until 9).toList(), plain.order)
        assertEquals((now until 9).toList(), played(plain))
    }

    @Test
    fun aJumpOnlyLandsOnAVideoThatCanPlay() {
        val queue = QueueRules.start(items(4, gone = setOf(2)))!!
        assertEquals(3, QueueRules.movedTo(queue, 3).position)
        assertEquals(queue, QueueRules.movedTo(queue, 2))
        assertEquals(queue, QueueRules.movedTo(queue, 9))
        assertEquals(queue, QueueRules.movedTo(queue, -1))
    }

    @Test
    fun aVideoFoundGoneWhenOpenedIsSkippedFromThenOn() {
        val queue = QueueRules.start(items(3))!!
        val marked = QueueRules.markedGone(queue, 1)
        assertFalse(marked.items[1].available)
        assertEquals(listOf(0, 2), played(marked))
        assertEquals(queue, QueueRules.markedGone(queue, 7))
    }

    @Test
    fun theNextCardNamesWhatFollows() {
        val queue = QueueRules.start(items(3, gone = setOf(1)))!!
        assertEquals("video 2", QueueRules.nextItem(queue, RepeatMode.OFF)?.title)
        val last = QueueRules.movedTo(queue, 2)
        assertNull(QueueRules.nextItem(last, RepeatMode.OFF))
        // Repeat one is the same video again, which the player does itself: the queue's own next is as with repeat off.
        assertNull(QueueRules.nextItem(last, RepeatMode.ONE))
        assertEquals("video 0", QueueRules.nextItem(last, RepeatMode.ALL)?.title)
    }

    @Test
    fun aRefIsFoundAtItsPlaceInTheOrderOfPlay() {
        val shuffled = QueueRules.startShuffled(items(6), Random(9))!!
        val place = QueueRules.placeOf(shuffled, PlayRef(fileRowId = 4))!!
        assertEquals(4, shuffled.order[place])
        assertNull(QueueRules.placeOf(shuffled, PlayRef(fileRowId = 44)))
    }

    @Test
    fun theRepeatButtonStepsThroughItsModes() {
        assertEquals(RepeatMode.ALL, QueueRules.nextRepeat(RepeatMode.OFF, hasQueue = true))
        assertEquals(RepeatMode.ONE, QueueRules.nextRepeat(RepeatMode.ALL, hasQueue = true))
        assertEquals(RepeatMode.OFF, QueueRules.nextRepeat(RepeatMode.ONE, hasQueue = true))
        // One video alone has no "all": the button turns the loop on and off.
        assertEquals(RepeatMode.ONE, QueueRules.nextRepeat(RepeatMode.OFF, hasQueue = false))
        assertEquals(RepeatMode.OFF, QueueRules.nextRepeat(RepeatMode.ONE, hasQueue = false))
        assertEquals(RepeatMode.ONE, QueueRules.nextRepeat(RepeatMode.ALL, hasQueue = false))
    }

    @Test
    fun theUpNextSheetListsAStretchAroundTheVideoThatPlays() {
        assertEquals(1..9, QueueRules.window(size = 10, position = 4))
        assertEquals(0..5, QueueRules.window(size = 6, position = 1))
        assertEquals(97..140, QueueRules.window(size = 500, position = 100))
        assertEquals(496..499, QueueRules.window(size = 500, position = 499))
        assertTrue(QueueRules.window(size = 0, position = 0).isEmpty())
    }
}

class PlaylistRulesTest {
    @Test
    fun aNameIsOneTrimmedLineOfLimitedLength() {
        assertEquals("Friday night", PlaylistRules.name("  Friday \n night  "))
        assertNull(PlaylistRules.name("   "))
        assertNull(PlaylistRules.name(null))
        assertEquals(PlaylistRules.MAX_NAME, PlaylistRules.name("x".repeat(200))!!.length)
        assertEquals("قائمة السهرة", PlaylistRules.name("قائمة السهرة"))
    }

    @Test
    fun anAddTakesOnlyWhatTheListLacksOnceAndInOrder() {
        assertEquals(listOf("c", "d"), PlaylistRules.added(listOf("a", "b"), listOf("b", "c", "a", "d", "c")))
        assertEquals(emptyList<String>(), PlaylistRules.added(listOf("a"), listOf("a", "a")))
        assertEquals(listOf("x", "y"), PlaylistRules.added(emptyList(), listOf("x", "y", "x")))
    }

    @Test
    fun aMoveAndARemoveLeaveTheRestInOrder() {
        val list = listOf(1, 2, 3, 4)
        assertEquals(listOf(2, 3, 1, 4), PlaylistRules.moved(list, 0, 2))
        assertEquals(listOf(4, 1, 2, 3), PlaylistRules.moved(list, 3, 0))
        assertEquals(list, PlaylistRules.moved(list, 1, 1))
        assertEquals(list, PlaylistRules.moved(list, 1, 9))
        assertEquals(listOf(1, 2, 4), PlaylistRules.removed(list, 3))
        assertEquals(list, PlaylistRules.removed(list, 8))
    }

    @Test
    fun arrangingTheVideosInViewLeavesTheOthersWhereTheyWere() {
        // 2 and 4 are not on the page. The three in view trade places among the places they held.
        assertEquals(listOf(5, 2, 1, 4, 3), PlaylistRules.arranged(listOf(1, 2, 3, 4, 5), listOf(5, 1, 3)))
        assertEquals(listOf(3, 2, 1), PlaylistRules.arranged(listOf(1, 2, 3), listOf(3, 2, 1)))
    }

    @Test
    fun arrangingIgnoresWhatTheListDoesNotHoldAndKeepsWhatWasLeftOut() {
        // 9 was removed while the page was open, and 2 was added: neither breaks the order that was saved.
        assertEquals(listOf(3, 2, 1), PlaylistRules.arranged(listOf(1, 2, 3), listOf(3, 9, 1)))
        assertEquals(listOf(1, 2, 3), PlaylistRules.arranged(listOf(1, 2, 3), emptyList()))
        assertEquals(listOf(2, 1), PlaylistRules.arranged(listOf(1, 2), listOf(2, 2, 1)))
    }

    @Test
    fun aCoverTakesTheFirstFewDifferentPictures() {
        assertEquals(listOf("a", "b", "c", "d"), PlaylistRules.covers(listOf("a", null, "a", "b", "c", "d", "e")))
        assertEquals(emptyList<String>(), PlaylistRules.covers(listOf(null, null)))
    }

    @Test
    fun aPlaylistReadsAsAQueueInItsOrder() {
        fun entry(id: Long, available: Boolean) = PlaylistEntry(
            itemId = id, name = "video $id", detail = null, imagePath = null, hideImage = false, durationMs = 60_000,
            progress = null, watched = false, available = available, play = PlayRef(fileRowId = id).takeIf { available },
        )
        val view = PlaylistView(1, "list", listOf(entry(1, true), entry(2, false), entry(3, true)))
        assertEquals(120_000, view.durationMs)
        val items = view.queueItems()
        assertEquals(listOf(true, false, true), items.map { it.available })
        assertEquals(listOf(0, 2), QueueRules.start(items)!!.let { queue ->
            listOf(queue.order[queue.position], queue.order[QueueRules.after(queue, wrap = false)!!])
        })
    }
}
