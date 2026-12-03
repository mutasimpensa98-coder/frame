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
    fun hdrHeadroomIsLowUnderControlsAndFreeAlone() {
        assertEquals(HdrHeadroom.WITH_CONTROLS, HdrHeadroom.choose(isHdr = true, overlayShown = true))
        assertEquals(HdrHeadroom.NO_LIMIT, HdrHeadroom.choose(isHdr = true, overlayShown = false))
        assertNull(HdrHeadroom.choose(isHdr = false, overlayShown = true))
        assertNull(HdrHeadroom.choose(isHdr = false, overlayShown = false))
        assertEquals(2f, HdrHeadroom.WITH_CONTROLS, 0f)
        assertEquals(0f, HdrHeadroom.NO_LIMIT, 0f)
    }
}
