package com.frameglass.player.details

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The action row of Details: Play and Save share what the star and More leave, and no label is ever cut. */
class ActionRowRuleTest {
    private val gap = 12f
    private val round = 48f

    private fun widths(room: Float, playNeeds: Float, saveNeeds: Float) =
        ActionRowRule.widths(room, gap, playNeeds, saveNeeds, round)

    @Test
    fun withRoomToSpareTheTwoKeepTheirUsualShares() {
        // A wide screen: Play is a quarter wider than Save, as it was before the star joined the row.
        val wide = widths(room = 462f, playNeeds = 110f, saveNeeds = 118f)
        assertFalse(wide.saveAsIcon)
        assertEquals(250f, wide.play, 0.01f)
        assertEquals(200f, wide.save, 0.01f)
        assertEquals(wide.save * ActionRowRule.PlayShare, wide.play, 0.01f)
    }

    @Test
    fun withLessSaveTakesWhatItsLabelNeedsAndPlayTheRest() {
        // The shares would give Save 106 of the 238, under the 120 its label needs, and both labels do fit.
        val middle = widths(room = 250f, playNeeds = 100f, saveNeeds = 120f)
        assertFalse(middle.saveAsIcon)
        assertEquals(120f, middle.save, 0.01f)
        assertEquals(118f, middle.play, 0.01f)
        // The other way round: a long Play label takes from a Save that has room to give.
        val longPlay = widths(room = 300f, playNeeds = 175f, saveNeeds = 100f)
        assertFalse(longPlay.saveAsIcon)
        assertEquals(100f, longPlay.save, 0.01f)
        assertEquals(188f, longPlay.play, 0.01f)
    }

    @Test
    fun onANarrowPhoneSaveBecomesARoundButtonAndPlayKeepsItsLabel() {
        // The phone of the check: 360 dp wide, 16 dp margins, the star and More at 48 dp with their gaps, which
        // leaves Play and Save 196 dp. "Save" with its icon needs about 110, and "Play" about 105.
        val narrow = widths(room = 196f, playNeeds = 105f, saveNeeds = 110f)
        assertTrue(narrow.saveAsIcon)
        assertEquals(round, narrow.save, 0f)
        assertEquals(136f, narrow.play, 0.01f)
        assertTrue(narrow.play >= 105f)
        // Arabic labels are shorter, and there both still fit as pills.
        assertFalse(widths(room = 196f, playNeeds = 96f, saveNeeds = 88f).saveAsIcon)
    }

    @Test
    fun noLabelIsEverCutWhileThereIsAnyWayToShowIt() {
        for (room in 60..520 step 4) {
            for (playNeeds in 80..200 step 15) {
                for (saveNeeds in 80..160 step 10) {
                    val got = widths(room.toFloat(), playNeeds.toFloat(), saveNeeds.toFloat())
                    val what = "room $room, Play $playNeeds, Save $saveNeeds: $got"
                    // The two and their gap fill the room exactly, so the star and More stay where they are.
                    if (room >= gap + round) assertEquals(what, room.toFloat(), got.play + gap + got.save, 0.01f)
                    assertTrue(what, got.play >= 0f)
                    if (got.saveAsIcon) {
                        // Only when the two labels do not fit side by side, and Play then has all there is.
                        assertTrue(what, playNeeds + saveNeeds > room - gap)
                        assertEquals(what, round, got.save, 0f)
                    } else {
                        // As a pill, Save always has its whole label, and so has Play.
                        assertTrue(what, got.save >= saveNeeds)
                        assertTrue(what, got.play >= playNeeds)
                    }
                }
            }
        }
    }

    @Test
    fun theRowDoesNotFlipBackAndForthAsItWidens() {
        // Once there is room for both labels, more room never takes one away again.
        var pills = false
        for (room in 100..500) {
            val got = widths(room.toFloat(), playNeeds = 105f, saveNeeds = 110f)
            if (pills) assertFalse("room $room", got.saveAsIcon)
            pills = !got.saveAsIcon
        }
        assertTrue(pills)
    }
}
