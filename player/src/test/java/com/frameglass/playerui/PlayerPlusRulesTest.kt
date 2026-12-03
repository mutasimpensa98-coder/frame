package com.frameglass.playerui

import com.frameglass.data.api.AfterVideoEnds
import com.frameglass.data.api.PlayRef
import com.frameglass.data.api.PlaybackItem
import com.frameglass.data.api.TrackPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pure rules of the 2026-11-29 player requests: the volume boost, after a video ends and HDR headroom. */
class PlayerPlusRulesTest {
    @Test
    fun theSwipeStopsAtFullVolumeBeforeTheBoost() {
        assertEquals(0.5f, VolumeBoost.levelOf(0.5f), 0f)
        assertEquals(1f, VolumeBoost.levelOf(1f), 0f)
        // The flat stretch: a swipe that overshoots full volume a little stays at 100 %.
        assertEquals(1f, VolumeBoost.levelOf(1f + VolumeBoost.DETENT / 2f), 0f)
        assertEquals(1f, VolumeBoost.levelOf(1f + VolumeBoost.DETENT), 0f)
        assertEquals(1.5f, VolumeBoost.levelOf(1.5f + VolumeBoost.DETENT), 1e-6f)
        assertEquals(2f, VolumeBoost.levelOf(VolumeBoost.MAX_RAW), 0f)
        assertEquals(2f, VolumeBoost.levelOf(9f), 0f)
        assertEquals(0f, VolumeBoost.levelOf(-1f), 0f)
    }

    @Test
    fun aNewSwipeStartsWhereTheLastOneLeftTheLevel() {
        for (level in listOf(0f, 0.3f, 1f, 1.2f, 1.75f, 2f)) {
            assertEquals(level, VolumeBoost.levelOf(VolumeBoost.rawOf(level)), 1e-6f)
        }
    }

    @Test
    fun theBoostCurveRunsFromNothingTo10Db() {
        assertEquals(0, VolumeBoost.gainMb(1f))
        assertEquals(0, VolumeBoost.gainMb(0.4f))
        assertEquals(VolumeBoost.MAX_GAIN_MB, VolumeBoost.gainMb(2f))
        assertEquals(VolumeBoost.MAX_GAIN_MB, VolumeBoost.gainMb(3f))
        // 150 % is a little over half the gain, as the ear hears it.
        assertEquals(585, VolumeBoost.gainMb(1.5f))
        var last = -1
        for (step in 0..100) {
            val gain = VolumeBoost.gainMb(1f + step / 100f)
            assertTrue(gain >= last)
            last = gain
        }
        assertEquals(1f, VolumeBoost.boostOf(0.6f), 0f)
        assertEquals(1.4f, VolumeBoost.boostOf(1.4f), 0f)
        assertEquals(120, VolumeBoost.percent(1.2f))
    }

    @Test
    fun eachVideoStartsAt100UnlessTheBoostIsKept() {
        assertEquals(1f, VolumeBoost.forNewVideo(1.6f, keep = false), 0f)
        assertEquals(1.6f, VolumeBoost.forNewVideo(1.6f, keep = true), 0f)
        assertEquals(2f, VolumeBoost.forNewVideo(5f, keep = true), 0f)
    }

    @Test
    fun theBoostStandsOnlyOnTopOfFullVolume() {
        // Review of 2026-12-03: a volume-down by the hardware keys left +10 dB on with nothing on screen to show it.
        assertEquals(2f, VolumeBoost.atVolume(2f, systemAtMax = true), 0f)
        assertEquals(1f, VolumeBoost.atVolume(2f, systemAtMax = false), 0f)
        assertEquals(1f, VolumeBoost.atVolume(1.3f, systemAtMax = false), 0f)
        assertEquals(1f, VolumeBoost.atVolume(1f, systemAtMax = false), 0f)
        assertEquals(1f, VolumeBoost.atVolume(0.2f, systemAtMax = true), 0f)
        assertEquals(2f, VolumeBoost.atVolume(7f, systemAtMax = true), 0f)
        assertEquals(0, VolumeBoost.gainMb(VolumeBoost.atVolume(2f, systemAtMax = false)))
    }

    @Test
    fun aKeptBoostIsNotCarriedToAVideoStartedBelowFullVolume() {
        val kept = VolumeBoost.forNewVideo(1.8f, keep = true)
        assertEquals(1.8f, VolumeBoost.atVolume(kept, systemAtMax = true), 0f)
        assertEquals(1f, VolumeBoost.atVolume(kept, systemAtMax = false), 0f)
    }

    @Test
    fun theBoostDoesNotFollowTheSoundToAnotherOutput() {
        val speaker = setOf(2)
        val withHeadphones = setOf(2, 31)
        // Plugged in and taken away both reset it, whatever "keep the boost" says.
        assertEquals(1f, VolumeBoost.afterRouteChange(2f, speaker, withHeadphones), 0f)
        assertEquals(1f, VolumeBoost.afterRouteChange(1.4f, withHeadphones, speaker), 0f)
        assertEquals(1.4f, VolumeBoost.afterRouteChange(1.4f, speaker, speaker), 0f)
        // The first read of the outputs is no change.
        assertEquals(1.4f, VolumeBoost.afterRouteChange(1.4f, null, withHeadphones), 0f)
        assertEquals(1f, VolumeBoost.afterRouteChange(1f, speaker, withHeadphones), 0f)
    }

    @Test
    fun aSwipeUpNeverStartsByLoweringTheSound() {
        // Below full volume the swipe starts at the volume itself, with no boost to drop on its first movement.
        for (system in listOf(0f, 0.4f, 14f / 15f)) {
            val start = VolumeBoost.swipeStart(system, VolumeBoost.atVolume(2f, systemAtMax = false))
            assertEquals(system, start, 0f)
            for (step in listOf(0.001f, 0.05f, 0.3f)) {
                assertTrue(VolumeBoost.levelOf(start + step) >= VolumeBoost.levelOf(start))
                assertEquals(1f, VolumeBoost.boostOf(VolumeBoost.levelOf(start)), 0f)
            }
        }
        // At full volume it picks up the boost that stands, so moving up goes on from it.
        assertEquals(VolumeBoost.rawOf(1.5f), VolumeBoost.swipeStart(1f, 1.5f), 0f)
        assertEquals(1.5f, VolumeBoost.levelOf(VolumeBoost.swipeStart(1f, 1.5f)), 1e-6f)
        assertTrue(VolumeBoost.levelOf(VolumeBoost.swipeStart(1f, 1.5f) + 0.1f) > 1.5f)
        assertEquals(0f, VolumeBoost.swipeStart(-0.2f, 1f), 0f)
    }

    private fun item(private: Boolean = false, fileRowId: Long? = 7L, uri: String = "/storage/emulated/0/Movies/Some Film.mkv") =
        PlaybackItem(
            ref = PlayRef(fileRowId = fileRowId), playableKey = "k", fileRowId = fileRowId, titleId = null, uri = uri,
            title = "Some Film", subtitle = null, season = null, episode = null, posterPath = null, resumeMs = 0,
            durationMs = 0, sidecars = emptyList(), segments = emptyList(), prefs = TrackPrefs(), next = null,
            nextLabel = null, isPrivate = private,
        )

    @Test
    fun onlyALibraryFileOutsideThePrivateFolderIsOfferedForDelete() {
        assertTrue(AfterEndRules.canOfferDelete(item()))
        assertFalse(AfterEndRules.canOfferDelete(item(private = true)))
        assertFalse(AfterEndRules.canOfferDelete(item(fileRowId = null)))
        assertFalse(AfterEndRules.canOfferDelete(item(uri = "content://somewhere/video/3")))
        assertFalse(AfterEndRules.canOfferDelete(null))
    }

    private fun atEnd(
        choice: AfterVideoEnds,
        sleeps: Boolean = false,
        hasNext: Boolean = true,
        full: Boolean = true,
        canDelete: Boolean = true,
        answered: Boolean = false,
    ) = AfterEndRules.atEnd(choice, sleeps, hasNext, full, canDelete, answered)

    @Test
    fun nothingKeepsTheEndAsItWas() {
        assertEquals(EndStep.USUAL, atEnd(AfterVideoEnds.NOTHING))
        assertEquals(EndStep.USUAL, atEnd(AfterVideoEnds.NOTHING, hasNext = false))
    }

    @Test
    fun playNextNeedsSomethingNext() {
        assertEquals(EndStep.PLAY_NEXT, atEnd(AfterVideoEnds.PLAY_NEXT))
        assertEquals(EndStep.USUAL, atEnd(AfterVideoEnds.PLAY_NEXT, hasNext = false))
    }

    @Test
    fun theSleepTimerAtTheEndWinsOverEveryChoice() {
        for (choice in AfterVideoEnds.entries) assertEquals(EndStep.USUAL, atEnd(choice, sleeps = true))
    }

    @Test
    fun theDeleteOfferNeedsTheFullWindowAFileAndNoAnswerYet() {
        assertEquals(EndStep.OFFER_DELETE, atEnd(AfterVideoEnds.OFFER_DELETE))
        assertEquals(EndStep.OFFER_DELETE, atEnd(AfterVideoEnds.OFFER_DELETE, hasNext = false))
        assertEquals(EndStep.USUAL, atEnd(AfterVideoEnds.OFFER_DELETE, full = false))
        assertEquals(EndStep.USUAL, atEnd(AfterVideoEnds.OFFER_DELETE, canDelete = false))
        // "Keep" at the credits means the end goes on as usual, with no second question.
        assertEquals(EndStep.USUAL, atEnd(AfterVideoEnds.OFFER_DELETE, answered = true))
    }

    @Test
    fun theCreditsOpenTheOfferOnlyForTheDeleteChoice() {
        fun credits(choice: AfterVideoEnds, sleeps: Boolean = false, looping: Boolean = false, answered: Boolean = false) =
            AfterEndRules.atCredits(choice, sleeps, looping, fullWindow = true, canDelete = true, answered = answered)
        assertTrue(credits(AfterVideoEnds.OFFER_DELETE))
        assertFalse(credits(AfterVideoEnds.NOTHING))
        assertFalse(credits(AfterVideoEnds.PLAY_NEXT))
        assertFalse(credits(AfterVideoEnds.OFFER_DELETE, sleeps = true))
        assertFalse(credits(AfterVideoEnds.OFFER_DELETE, looping = true))
        assertFalse(credits(AfterVideoEnds.OFFER_DELETE, answered = true))
        assertFalse(AfterEndRules.atCredits(AfterVideoEnds.OFFER_DELETE, false, false, fullWindow = false, canDelete = true, answered = false))
        assertFalse(AfterEndRules.atCredits(AfterVideoEnds.OFFER_DELETE, false, false, fullWindow = true, canDelete = false, answered = false))
    }

    @Test
    fun aSeekBackBeforeThePointThatRaisedTheOfferTakesItBack() {
        // Review of 2026-12-03: the card stayed up after a seek out of the credits and hid the next-episode card.
        val creditsStart = 40 * 60_000L
        assertTrue(DeleteOffer.withdrawnBySeek(creditsStart, creditsStart - 1))
        assertTrue(DeleteOffer.withdrawnBySeek(creditsStart, 0))
        // A seek inside the credits, or on past them, leaves the question where it is.
        assertFalse(DeleteOffer.withdrawnBySeek(creditsStart, creditsStart))
        assertFalse(DeleteOffer.withdrawnBySeek(creditsStart, creditsStart + 30_000))
        // No offer on screen: nothing to take back.
        assertFalse(DeleteOffer.withdrawnBySeek(null, 0))
    }

    @Test
    fun anOfferTakenBackBySeekingMayComeAgain() {
        // Taken back is not answered, so the same rules that raised it raise it again at the credits or at the end.
        fun credits(answered: Boolean) = AfterEndRules.atCredits(
            AfterVideoEnds.OFFER_DELETE, sleepsAtEnd = false, looping = false, fullWindow = true, canDelete = true, answered = answered,
        )
        assertTrue(credits(answered = false))
        assertEquals(EndStep.OFFER_DELETE, atEnd(AfterVideoEnds.OFFER_DELETE, answered = false))
        // "Keep" and "Delete…" are answers, and the offer does not come back after either.
        assertFalse(credits(answered = true))
        assertEquals(EndStep.USUAL, atEnd(AfterVideoEnds.OFFER_DELETE, answered = true))
    }

    @Test
    fun theOfferWaitsAFewSecondsAndItsBarRunsDown() {
        // Owner decision of 2026-12-03: about eight seconds, then it goes by itself.
        assertEquals(8_000L, DeleteOffer.SHOWN_MS)
        val until = 50_000L + DeleteOffer.SHOWN_MS
        assertEquals(1f, DeleteOffer.fractionLeft(50_000L, until), 0f)
        assertEquals(0.5f, DeleteOffer.fractionLeft(54_000L, until), 1e-6f)
        assertEquals(0f, DeleteOffer.fractionLeft(until, until), 0f)
        assertEquals(0f, DeleteOffer.fractionLeft(until + 9_000L, until), 0f)
        assertEquals(2_000L, DeleteOffer.millisLeft(until - 2_000L, until))
        // A clock that jumped back never shows more than the whole wait.
        assertEquals(DeleteOffer.SHOWN_MS, DeleteOffer.millisLeft(0L, until))
        assertEquals(1f, DeleteOffer.fractionLeft(0L, until), 0f)
    }

    @Test
    fun anOfferNobodyAnsweredEndsAsKeepDoes() {
        // The wait running out counts as "Keep": answered, so the end is the usual one and nothing is asked twice.
        assertEquals(EndStep.USUAL, atEnd(AfterVideoEnds.OFFER_DELETE, answered = true))
        assertEquals(EndStep.USUAL, atEnd(AfterVideoEnds.OFFER_DELETE, answered = true, hasNext = false))
        // Which is the end the setting "Nothing" has: the next-episode card, or closing when nothing follows.
        assertEquals(atEnd(AfterVideoEnds.NOTHING), atEnd(AfterVideoEnds.OFFER_DELETE, answered = true))
        assertEquals(atEnd(AfterVideoEnds.NOTHING, hasNext = false), atEnd(AfterVideoEnds.OFFER_DELETE, answered = true, hasNext = false))
    }

    @Test
    fun hdrHeadroomIsLowUnderControlsAndFreeAlone() {
        assertEquals(HdrHeadroom.WITH_CONTROLS, HdrHeadroom.choose(isHdr = true, overlayShown = true))
        assertEquals(HdrHeadroom.NO_LIMIT, HdrHeadroom.choose(isHdr = true, overlayShown = false))
        assertNull(HdrHeadroom.choose(isHdr = false, overlayShown = true))
        assertNull(HdrHeadroom.choose(isHdr = false, overlayShown = false))
        assertEquals(2f, HdrHeadroom.WITH_CONTROLS, 0f)
        assertEquals(0f, HdrHeadroom.NO_LIMIT, 0f)
    }

    @Test
    fun theDevicesOwnFlatPresetIsNotListedTwice() {
        val device = listOf("Normal", "Classical", "Dance", "Flat", "Folk", "Heavy Metal", "Hip Hop", "Jazz", "Pop", "Rock")
        assertEquals(device - "Flat", EqualiserRules.listed(device))
        assertEquals(listOf("Normal"), EqualiserRules.listed(listOf("flat ", "Normal")))
        assertEquals(emptyList<String>(), EqualiserRules.listed(emptyList()))
    }
}
