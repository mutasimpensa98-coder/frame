package com.frameglass.playerui

import com.frameglass.data.api.AfterVideoEnds
import com.frameglass.data.api.PlayQueue
import com.frameglass.data.api.PlayRef
import com.frameglass.data.api.QueueItem
import com.frameglass.data.api.QueueRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Playlists, shuffle and repeat (owner request of 2026-11-29) on the player's side: the hand-over and the end. */
class QueuePlaybackTest {
    private fun queue(count: Int = 3, start: Int = 0): PlayQueue =
        QueueRules.start((0 until count).map { QueueItem(PlayRef(fileRowId = it.toLong()), "video $it") }, start)!!

    private fun request(queue: PlayQueue, ticket: String) =
        PlayerRoute.request(PlayerRoute.extras(queue.current.ref, popUp = false, queueTicket = ticket))

    @Test
    fun aQueueReachesThePlayerWithTheVideoItStandsOn() {
        val sent = queue(start = 1)
        val request = request(sent, QueueHandoff.put(sent))
        assertEquals(PlayRef(fileRowId = 1), request.ref)
        assertFalse(request.popUp)
        assertSame(sent, request.takeQueue())
    }

    @Test
    fun readingARequestDoesNotUseTheTicketUp() {
        // The player reads its intent more than once before it opens anything.
        val sent = queue()
        val ticket = QueueHandoff.put(sent)
        repeat(3) { assertEquals(ticket, request(sent, ticket).queueTicket) }
        assertSame(sent, request(sent, ticket).takeQueue())
    }

    @Test
    fun aTicketIsGoodOnce() {
        val sent = queue()
        val ticket = QueueHandoff.put(sent)
        assertSame(sent, QueueHandoff.take(ticket))
        // The same intent delivered again, as after the app was brought back, plays its one video.
        assertNull(QueueHandoff.take(ticket))
        assertNull(request(sent, ticket).takeQueue())
    }

    @Test
    fun onlyTheNewestQueueWaits() {
        val first = queue(count = 2)
        val second = queue(count = 5)
        val old = QueueHandoff.put(first)
        val new = QueueHandoff.put(second)
        assertNull(QueueHandoff.take(old))
        assertSame(second, QueueHandoff.take(new))
    }

    @Test
    fun aTicketNobodyMadeStartsNoQueue() {
        QueueHandoff.put(queue())
        assertNull(QueueHandoff.take("made-up"))
        assertNull(QueueHandoff.take(null))
        // The player is exported: another app's intent with a queue extra is a normal play of its video.
        val foreign = PlayerRoute.request(PlayerRoute.extras(PlayRef(fileRowId = 0), popUp = false, queueTicket = "made-up"))
        assertNull(foreign.takeQueue())
    }

    @Test
    fun aQueueIsNotStartedOnAnotherVideo() {
        val sent = queue(start = 2)
        val ticket = QueueHandoff.put(sent)
        val other = PlayerRoute.request(PlayerRoute.extras(PlayRef(fileRowId = 0), popUp = false, queueTicket = ticket))
        assertNull(other.takeQueue())
    }

    @Test
    fun aPlainPlayCarriesNoTicket() {
        val extras = PlayerRoute.extras(PlayRef(fileRowId = 7), popUp = false)
        assertEquals(1, extras.size)
        assertNull(PlayerRoute.request(extras).queueTicket)
        assertNull(PlayerRoute.request(extras).takeQueue())
        // Nothing to play is never a queue.
        assertNull(PlayerRoute.request(PlayerRoute.extras(PlayRef(), popUp = false, queueTicket = "x")).queueTicket)
    }

    private fun atEnd(
        choice: AfterVideoEnds,
        sleeps: Boolean = false,
        hasNext: Boolean = true,
        repeatOne: Boolean = false,
        inQueue: Boolean = false,
    ) = AfterEndRules.atEnd(
        choice, sleeps, hasNext, fullWindow = true, canDelete = true, answered = false, repeatOne = repeatOne, inQueue = inQueue,
    )

    @Test
    fun repeatOnePlaysTheVideoAgainWhateverWasChosenForTheEnd() {
        for (choice in AfterVideoEnds.entries) {
            assertEquals(EndStep.REPEAT, atEnd(choice, repeatOne = true))
            assertEquals(EndStep.REPEAT, atEnd(choice, repeatOne = true, hasNext = false))
            assertEquals(EndStep.REPEAT, atEnd(choice, repeatOne = true, inQueue = true))
        }
    }

    @Test
    fun theSleepTimerAtTheEndWinsOverRepeatOne() {
        for (choice in AfterVideoEnds.entries) assertEquals(EndStep.USUAL, atEnd(choice, sleeps = true, repeatOne = true))
    }

    @Test
    fun aQueueNeverBringsTheDeleteOffer() {
        assertEquals(EndStep.OFFER_DELETE, atEnd(AfterVideoEnds.OFFER_DELETE))
        // The end goes on as usual: the card of the queue's next video, or closing after its last.
        assertEquals(EndStep.USUAL, atEnd(AfterVideoEnds.OFFER_DELETE, inQueue = true))
        assertEquals(EndStep.USUAL, atEnd(AfterVideoEnds.OFFER_DELETE, inQueue = true, hasNext = false))
        fun credits(inQueue: Boolean, looping: Boolean = false) = AfterEndRules.atCredits(
            AfterVideoEnds.OFFER_DELETE, sleepsAtEnd = false, looping = looping, fullWindow = true, canDelete = true,
            answered = false, inQueue = inQueue,
        )
        assertTrue(credits(inQueue = false))
        assertFalse(credits(inQueue = true))
        // Repeat one counts as a loop: the owner is not done with the video.
        assertFalse(credits(inQueue = false, looping = true))
    }

    @Test
    fun playNextFollowsTheQueue() {
        // hasNext is the queue's next video while a queue plays: at its last video nothing starts by itself.
        assertEquals(EndStep.PLAY_NEXT, atEnd(AfterVideoEnds.PLAY_NEXT, inQueue = true, hasNext = true))
        assertEquals(EndStep.USUAL, atEnd(AfterVideoEnds.PLAY_NEXT, inQueue = true, hasNext = false))
        assertEquals(EndStep.USUAL, atEnd(AfterVideoEnds.NOTHING, inQueue = true))
    }

    @Test
    fun theNextCardOfAQueueNeedsNoCreditsData() {
        // With repeat one, as with the A-B loop, neither the credits card nor the light button shows.
        val looping = EpisodeEnd.offer(
            positionMs = 9 * 60_000L, durationMs = 10 * 60_000L, segments = emptyList(), hasNext = true, sleepsAtEnd = false,
            looping = true, creditsDismissed = false,
        )
        assertEquals(NextOffer.NONE, looping)
        val playing = EpisodeEnd.offer(
            positionMs = 9 * 60_000L + 1, durationMs = 10 * 60_000L, segments = emptyList(), hasNext = true,
            sleepsAtEnd = false, looping = false, creditsDismissed = false,
        )
        assertEquals(NextOffer.LIGHT_BUTTON, playing)
    }

    @Test
    fun previousRestartsAVideoThatIsWellUnderWay() {
        assertFalse(QueueSteps.restarts(positionMs = 0, hasPrevious = true))
        assertFalse(QueueSteps.restarts(positionMs = QueueSteps.RESTART_AFTER_MS, hasPrevious = true))
        assertTrue(QueueSteps.restarts(positionMs = QueueSteps.RESTART_AFTER_MS + 1, hasPrevious = true))
        // The first video of the queue has nothing before it, so previous is its own start.
        assertTrue(QueueSteps.restarts(positionMs = 0, hasPrevious = false))
    }
}
