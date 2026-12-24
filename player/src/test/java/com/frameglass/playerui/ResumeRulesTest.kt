package com.frameglass.playerui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Resume any video, and the way back to its start (owner request of 2026-12-24). */
class ResumeRulesTest {
    private val left = 300_000L

    @Test
    fun aVideoNotYetWatchedResumesHoweverItWasReached() {
        assertEquals(left, ResumeStart.startMs(left, rewatch = false, picked = true))
        // Auto-play into an episode that was left midway continues it, as it always did.
        assertEquals(left, ResumeStart.startMs(left, rewatch = false, picked = false))
    }

    @Test
    fun aWatchedVideoResumesWhenTheOwnerPicksIt() {
        assertEquals(left, ResumeStart.startMs(left, rewatch = true, picked = true))
    }

    @Test
    fun aWatchedVideoThatOnlyComesNextStartsFromTheBeginning() {
        // The next episode by the countdown or the Next button, and a queue that moves on or plays round again.
        assertEquals(0L, ResumeStart.startMs(left, rewatch = true, picked = false))
    }

    @Test
    fun nothingToResumeStartsFromTheBeginning() {
        assertEquals(0L, ResumeStart.startMs(0, rewatch = false, picked = true))
        assertEquals(0L, ResumeStart.startMs(0, rewatch = true, picked = true))
        assertEquals(0L, ResumeStart.startMs(-5, rewatch = false, picked = true))
    }

    @Test
    fun aRewatchLeftInsideTheCreditsStartsOver() {
        assertEquals(0L, ResumeStart.startMs(left, rewatch = true, picked = true, creditsStartMs = left))
        assertEquals(0L, ResumeStart.startMs(left, rewatch = true, picked = true, creditsStartMs = 200_000))
        assertEquals(left, ResumeStart.startMs(left, rewatch = true, picked = true, creditsStartMs = left + 1))
        // A first watch left there still shows as in progress on Home, so it opens where its card says.
        assertEquals(left, ResumeStart.startMs(left, rewatch = false, picked = true, creditsStartMs = 200_000))
    }

    @Test
    fun theWayBackIsOfferedOnlyWhenPlaybackDidNotStartAtTheBeginning() {
        assertTrue(RestartOffer.offered(left))
        assertTrue(RestartOffer.offered(5_000))
        assertFalse(RestartOffer.offered(0))
        // Whatever sent a rewatch back to its start, there is nothing to offer then.
        assertFalse(RestartOffer.offered(ResumeStart.startMs(left, rewatch = true, picked = false)))
        assertTrue(RestartOffer.offered(ResumeStart.startMs(left, rewatch = true, picked = true)))
    }

    @Test
    fun thePillShowsWhileTheOfferStandsAndTheCornerIsFree() {
        assertTrue(RestartOffer.visible(offered = true, nextCard = false, deleteOffer = false, locked = false))
        assertFalse(RestartOffer.visible(offered = false, nextCard = false, deleteOffer = false, locked = false))
    }

    @Test
    fun aCardInTheCornerOrALockedScreenHidesThePill() {
        assertFalse(RestartOffer.visible(offered = true, nextCard = true, deleteOffer = false, locked = false))
        assertFalse(RestartOffer.visible(offered = true, nextCard = false, deleteOffer = true, locked = false))
        assertFalse(RestartOffer.visible(offered = true, nextCard = false, deleteOffer = false, locked = true))
    }

    @Test
    fun thePillStaysAboutSixSeconds() {
        assertEquals(6_000L, RestartOffer.SHOWN_MS)
    }
}
