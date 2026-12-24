package com.frameglass.playerui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The phone's clock beside the time readout (owner request of 2026-12-24). */
class PlayerClockRulesTest {
    private val minute = 60_000L

    /** 2026-12-24 21:41:00.000 UTC, a whole minute. */
    private val atTheMinute = 1_798_148_460_000L

    @Test
    fun theWaitEndsAtTheNextMinute() {
        assertEquals(0L, atTheMinute % minute)
        assertEquals(1L, PlayerClock.millisToNextMinute(atTheMinute + 59_999))
        assertEquals(30_000L, PlayerClock.millisToNextMinute(atTheMinute + 30_000))
        assertEquals(59_999L, PlayerClock.millisToNextMinute(atTheMinute + 1))
    }

    @Test
    fun onTheBoundaryTheWaitIsAWholeMinuteAndNeverNothing() {
        assertEquals(minute, PlayerClock.millisToNextMinute(atTheMinute))
        assertEquals(minute, PlayerClock.millisToNextMinute(0))
        // Every moment of two minutes: the wait is never 0, never longer than a minute, and always ends on a minute.
        for (now in atTheMinute until atTheMinute + 2 * minute step 7) {
            val wait = PlayerClock.millisToNextMinute(now)
            assertTrue("$now waits $wait", wait in 1..minute)
            assertEquals(0L, (now + wait) % minute)
        }
    }

    @Test
    fun aClockSetBeforeTheEpochStillWaitsForward() {
        assertEquals(1L, PlayerClock.millisToNextMinute(-1))
        assertEquals(minute, PlayerClock.millisToNextMinute(-minute))
        assertEquals(20_000L, PlayerClock.millisToNextMinute(-20_000))
    }

    @Test
    fun aWaitThatEndsEarlyAsksAgainForWhatIsLeft() {
        val early = atTheMinute + minute - 3
        assertEquals(3L, PlayerClock.millisToNextMinute(early))
    }

    @Test
    fun theClockKeepsTimeOnlyWhileItCanBeSeen() {
        assertTrue(PlayerClock.runs(settingOn = true, controlsShown = true, resumed = true))
        assertFalse(PlayerClock.runs(settingOn = false, controlsShown = true, resumed = true))
        assertFalse(PlayerClock.runs(settingOn = true, controlsShown = false, resumed = true))
        // Behind another app, with the screen off or in the pop-up the activity is not resumed.
        assertFalse(PlayerClock.runs(settingOn = true, controlsShown = true, resumed = false))
    }

    @Test
    fun thePhonesHourSettingPicksTheSkeleton() {
        assertEquals("Hm", PlayerClock.skeleton(is24Hour = true))
        assertEquals("hm", PlayerClock.skeleton(is24Hour = false))
    }
}

/** Where the clock sits: beside the readout when the line has room, and never at the cost of a button. */
class ClockRoomTest {
    private val button = 44f
    private val padding = 8f
    private val gap = 8f

    /** "0:00:51 / 1:49:07" and "9:41 PM" as pills, in dp. */
    private val readout = 150f
    private val clock = 100f

    @Test
    fun aLandscapePhoneWithTheDefaultRowHasRoom() {
        // Five buttons and More need 272 dp of a line about 770 dp long.
        assertTrue(ClockRoom.besideReadout(770f, readout, clock, gap, buttons = 5, buttonSize = button, padding = padding))
    }

    @Test
    fun theClockNeverCostsTheRowAButton() {
        // Ten buttons and More need 492 dp. 770 - 150 leaves 620, which holds them; with the clock 512 still does.
        assertTrue(ClockRoom.besideReadout(770f, readout, clock, gap, buttons = 10, buttonSize = button, padding = padding))
        // On 740 dp the clock would leave 482 and send the tenth button to More, so the clock moves up.
        assertFalse(ClockRoom.besideReadout(740f, readout, clock, gap, buttons = 10, buttonSize = button, padding = padding))
        // Whatever the width and the number of buttons, the row shows as many beside the clock as without it.
        for (buttons in 0..12) {
            var width = 0f
            while (width <= 1200f) {
                if (ClockRoom.besideReadout(width, readout, clock, gap, buttons, button, padding)) {
                    val without = ButtonRow.capacity(width - readout, button, padding).coerceAtMost(buttons)
                    val with = ButtonRow.capacity(width - readout - gap - clock, button, padding).coerceAtMost(buttons)
                    assertEquals("width $width, $buttons buttons", without, with)
                }
                width += 1f
            }
        }
    }

    @Test
    fun aRowAlreadyShortOfRoomGivesUpNoMoreForTheClock() {
        // 560 dp: without the clock eight of twelve buttons fit beside More; with it only five would.
        assertEquals(8, ButtonRow.capacity(560f - readout, button, padding))
        assertFalse(ClockRoom.besideReadout(560f, readout, clock, gap, buttons = 12, buttonSize = button, padding = padding))
        // A row that asks for five loses nothing, so the clock stays beside the readout.
        assertTrue(ClockRoom.besideReadout(560f, readout, clock, gap, buttons = 5, buttonSize = button, padding = padding))
    }

    @Test
    fun onAnUprightPhoneTheReadoutsLineIsItsOwn() {
        // 384 dp wide less the gutters: the two pills and their gap need 258 dp, and no button is on that line.
        assertTrue(ClockRoom.besideReadout(336f, readout, clock, gap))
        assertTrue(ClockRoom.besideReadout(258f, readout, clock, gap))
    }

    @Test
    fun aWindowTooNarrowForBothPillsMovesTheClockUp() {
        assertFalse(ClockRoom.besideReadout(257f, readout, clock, gap))
        assertFalse(ClockRoom.besideReadout(120f, readout, clock, gap))
    }
}
