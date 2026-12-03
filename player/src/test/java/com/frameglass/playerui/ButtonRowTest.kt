package com.frameglass.playerui

import com.frameglass.data.api.AppSettings
import com.frameglass.data.api.PlayerButton
import com.frameglass.data.api.PlayerButtons
import com.frameglass.data.api.playerButtonRow
import com.frameglass.data.api.withPlayerButtons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The lower row on a narrow window (review of 2026-12-03): More never shrinks, and what does not fit goes into More. */
class ButtonRowTest {
    private val size = 44f
    private val padding = 8f

    /** A portrait window of [screen] dp, less the 24 dp the player keeps clear at each side. */
    private fun rowWidth(screen: Float) = screen - 48f

    private val all = PlayerButton.entries.toList()

    @Test
    fun moreAlwaysHasItsFullSize() {
        // Every width from nothing to a tablet: the buttons shown, plus More, never need more room than there is.
        var width = 0f
        while (width <= 1200f) {
            val shown = ButtonRow.split(all, width, size, padding).shown.size
            val needed = padding + (shown + 1) * size
            assertTrue("width $width shows $shown", shown == 0 || needed <= width)
            width += 1f
        }
    }

    @Test
    fun aPortraitPhoneShowsWhatFitsAndSendsTheRestToMore() {
        // 384 dp wide: six buttons and More. The review saw nine buttons squeeze More to nothing here.
        val split = ButtonRow.split(all, rowWidth(384f), size, padding)
        assertEquals(6, split.shown.size)
        assertEquals(all.take(6), split.shown)
        assertEquals(all.drop(6), split.overflow)
        assertEquals(7, ButtonRow.capacity(rowWidth(412f), size, padding))
    }

    @Test
    fun aWideWindowShowsEveryButton() {
        val split = ButtonRow.split(all, 900f, size, padding)
        assertEquals(all, split.shown)
        assertTrue(split.overflow.isEmpty())
    }

    @Test
    fun theOwnersOrderDecidesWhichButtonsStay() {
        val order = listOf(PlayerButton.ROTATE, PlayerButton.SPEED, PlayerButton.SUBTITLES, PlayerButton.AUDIO)
        val split = ButtonRow.split(order, padding + 3 * size, size, padding)
        assertEquals(listOf(PlayerButton.ROTATE, PlayerButton.SPEED), split.shown)
        assertEquals(listOf(PlayerButton.SUBTITLES, PlayerButton.AUDIO), split.overflow)
    }

    @Test
    fun aWindowWithRoomForMoreAloneShowsOnlyMore() {
        for (width in listOf(0f, 20f, 44f, 52f, 95f)) {
            val split = ButtonRow.split(all, width, size, padding)
            assertTrue(split.shown.isEmpty())
            assertEquals(all, split.overflow)
        }
        assertEquals(1, ButtonRow.capacity(padding + 2 * size, size, padding))
        assertEquals(0, ButtonRow.capacity(500f, 0f, padding))
    }

    private fun moreRows(settings: AppSettings, overflow: List<PlayerButton>) = ButtonRow.moreRows(
        PlayerButtons.order(settings.playerButtons), PlayerButtons.parse(settings.playerButtons), overflow,
    ) { it.alwaysInMore }

    @Test
    fun withRoomForAllMoreListsWhatItAlwaysDid() {
        for (settings in listOf(AppSettings(), AppSettings().withPlayerButtons(listOf(PlayerButton.FIT, PlayerButton.SLEEP)))) {
            assertEquals(PlayerButtons.inMore(settings.playerButtons), moreRows(settings, emptyList()))
        }
    }

    @Test
    fun aButtonWithNoRoomInTheRowIsARowOfMore() {
        val settings = AppSettings().withPlayerButtons(all)
        assertEquals(all, settings.playerButtonRow())
        // Everything is on, so More listed none of them as a button's row before.
        assertTrue(moreRows(settings, emptyList()).isEmpty())
        val overflow = ButtonRow.split(settings.playerButtonRow(), rowWidth(384f), size, padding).overflow
        val rows = moreRows(settings, overflow)
        // Screenshot, sleep, A-B repeat and rotate always were rows of More, so they are not listed twice.
        assertEquals(overflow.filter { !it.alwaysInMore }, rows)
        assertTrue(PlayerButton.REPEAT in rows)
        // Nothing is out of reach: every button is in the row, a row of its own in More, or one of More's fixed rows.
        val shown = settings.playerButtonRow() - overflow.toSet()
        for (button in all) assertTrue(button.name, button in shown || button in rows || button.alwaysInMore)
    }
}
