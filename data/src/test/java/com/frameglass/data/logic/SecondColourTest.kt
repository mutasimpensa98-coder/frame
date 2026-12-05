package com.frameglass.data.logic

import com.frameglass.data.logic.SecondColour.Swatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The second colour of a cover, chosen from the swatches the dominant colour came from. */
class SecondColourTest {
    private val orange = 0xFFC86A2E.toInt()
    private val teal = 0xFF1F6F7A.toInt()
    private val amber = 0xFFD08A2E.toInt()
    private val red = 0xFFB3202E.toInt()
    private val magenta = 0xFFB3208A.toInt()
    private val blue = 0xFF2F6FD0.toInt()
    private val grey = 0xFF808080.toInt()
    private val nearBlack = 0xFF0B0C12.toInt()
    private val nearWhite = 0xFFF4F4F6.toInt()

    @Test
    fun theSwatchFurthestInHueFromTheDominantColourIsTaken() {
        val swatches = listOf(Swatch(orange, 500), Swatch(amber, 200), Swatch(red, 150), Swatch(teal, 150))
        assertEquals(teal, SecondColour.pick(orange, swatches))
    }

    @Test
    fun aSwatchThatIsADetailOfThePictureIsNotAColourOfTheCover() {
        // The teal is under 4% of the picture, so the magenta, nearer in hue but a real part of it, is the second colour.
        val swatches = listOf(Swatch(orange, 700), Swatch(magenta, 270), Swatch(teal, 30))
        assertEquals(magenta, SecondColour.pick(orange, swatches))
    }

    @Test
    fun greysAndNearBlackAndNearWhiteHaveNoHueToOffer() {
        val swatches = listOf(Swatch(orange, 400), Swatch(grey, 300), Swatch(nearBlack, 200), Swatch(nearWhite, 100))
        assertNull(SecondColour.pick(orange, swatches))
    }

    @Test
    fun aCoverCloseToOneColourHasNoSecondColour() {
        // Amber is some ten degrees of hue from the orange, and the red under thirty: one warm colour to the eye.
        assertNull(SecondColour.pick(orange, listOf(Swatch(orange, 600), Swatch(amber, 400))))
        assertNull(SecondColour.pick(orange, listOf(Swatch(orange, 600), Swatch(amber, 200), Swatch(red, 200))))
        assertNull(SecondColour.pick(orange, listOf(Swatch(orange, 1000))))
        assertNull(SecondColour.pick(orange, emptyList()))
        assertNull(SecondColour.pick(orange, listOf(Swatch(teal, 0))))
    }

    @Test
    fun ofTwoHuesEquallyFarTheOneThatCoversMoreIsTaken() {
        // Pure red is 120 degrees from pure green on one side, pure blue on the other.
        val green = 0xFF00C000.toInt()
        val pureRed = 0xFFC00000.toInt()
        val pureBlue = 0xFF0000C0.toInt()
        assertEquals(pureBlue, SecondColour.pick(green, listOf(Swatch(green, 500), Swatch(pureRed, 200), Swatch(pureBlue, 300))))
        assertEquals(pureRed, SecondColour.pick(green, listOf(Swatch(green, 500), Swatch(pureRed, 300), Swatch(pureBlue, 200))))
    }

    @Test
    fun aGreyCoverTakesTheColourThatCoversTheMostOfIt() {
        // A black poster with a red title and a smaller blue mark: the dominant colour has no hue to be far from.
        val swatches = listOf(Swatch(nearBlack, 700), Swatch(red, 200), Swatch(blue, 100))
        assertEquals(red, SecondColour.pick(nearBlack, swatches))
        assertNull(SecondColour.pick(nearBlack, listOf(Swatch(nearBlack, 700), Swatch(grey, 300))))
    }

    @Test
    fun theSecondColourIsNeverTheDominantOneAndIsOpaque() {
        assertNull(SecondColour.pick(blue, listOf(Swatch(blue, 900), Swatch(blue and 0x00FFFFFF, 100))))
        val picked = SecondColour.pick(blue, listOf(Swatch(blue, 600), Swatch(orange and 0x00FFFFFF, 400)))
        assertEquals(orange, picked)
    }

    @Test
    fun hueDistanceGoesTheShortWayRoundTheCircle() {
        assertEquals(20f, SecondColour.hueApart(350f, 10f), 0.001f)
        assertEquals(180f, SecondColour.hueApart(0f, 180f), 0.001f)
        assertEquals(0f, SecondColour.hueApart(42f, 42f), 0.001f)
    }
}
