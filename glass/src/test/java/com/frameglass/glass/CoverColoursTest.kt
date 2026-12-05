package com.frameglass.glass

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** "Colours follow the cover": whatever a cover's colours are, the text over them keeps the contrast rule. */
class CoverColoursTest {
    private companion object {
        // Every ready theme with its own accent, three accents that are hard on a tinted background, and custom
        // themes from both sides of the step between dark and light canvases.
        val palettes: List<FramePalette> = FrameThemeId.entries.flatMap { theme ->
            listOf(null, FrameAccent.Red, FrameAccent.Amber, FrameAccent.Blue).map { FramePalettes.of(theme, it) }
        } + listOf(
            CustomTheme(220f, 0.26f, 0.8f),
            CustomTheme(0f, 0.6f, 1f),
            CustomTheme(120f, 0.45f, 0f),
            CustomTheme(300f, 0.7f, 0.5f),
            CustomTheme(40f, 1f, 1f),
        ).map { FramePalettes.of(FrameLook(custom = it)) }

        // Covers on a grid of hue, saturation and lightness, and the ones nobody would pick a background from.
        val covers: List<Color> = (0 until 360 step 30).flatMap { hue ->
            listOf(0.5f, 1f).flatMap { saturation ->
                listOf(0.1f, 0.3f, 0.5f, 0.7f, 0.9f).map { lightness -> Color.hsl(hue.toFloat(), saturation, lightness) }
            }
        } + listOf(0f, 0.2f, 0.5f, 0.8f, 1f).map { Color(it, it, it) } +
            listOf(0xFFFFFF00, 0xFF00FF00, 0xFF39FF14, 0xFFFF00FF, 0xFF00FFFF, 0xFFFF6EC7).map { Color(it) }

        const val pictureColumns = 7
        const val pictureRows = 13
    }

    private fun FramePalette.name() = look.toString()

    private fun hex(color: Color) = "#%08X".format(color.toArgb())

    private fun assertReads(what: String, front: Color, back: Color) {
        val solid = if (front.alpha < 1f) front.compositeOver(back) else front
        val ratio = GlassContrast.ratio(solid, back)
        assertTrue("$what is $ratio:1 on ${hex(back)}", ratio >= GlassContrast.MinRatio)
    }

    // What a page can have behind the lights: the canvas, and every part of a backdrop.
    private fun FramePalette.grounds(): List<Color> =
        listOf(canvas) + backdrop?.samples(pictureColumns, pictureRows).orEmpty().distinct()

    // Everything that sits on a ground lit by a cover: the title and the icons, secondary lines and accent text
    // straight on it, and on a gradient theme the cards and chips over it, which are washes and let it through.
    private fun assertCarriesText(palette: FramePalette, what: String, lit: Color) {
        assertReads("${palette.name()} content, $what", palette.content, lit)
        assertReads("${palette.name()} secondary, $what", palette.secondaryContent, lit)
        assertReads("${palette.name()} accent, $what", palette.accent, lit)
        if (palette.backdrop == null) return
        for (surface in listOf(palette.elevated.compositeOver(lit), palette.card.compositeOver(lit))) {
            for (text in listOf(palette.content, palette.secondaryContent, palette.accent, palette.error, palette.warning)) {
                assertReads("${palette.name()} text on a wash, $what", text, surface)
            }
        }
    }

    @Test
    fun textReadsOverTheLightsOfAnyCoverOnEveryTheme() {
        for (palette in palettes) {
            val grounds = palette.grounds()
            for (cover in covers) {
                val lights = CoverColours.lights(cover.toArgb(), null, palette)!!
                for (ground in grounds) {
                    // Each light at its centre, where it is strongest, and both where they overlap.
                    val first = lights.first.compositeOver(ground)
                    val second = lights.second.compositeOver(ground)
                    val both = lights.second.compositeOver(first)
                    assertCarriesText(palette, "first light of ${hex(cover)}", first)
                    assertCarriesText(palette, "second light of ${hex(cover)}", second)
                    assertCarriesText(palette, "both lights of ${hex(cover)}", both)
                }
            }
        }
    }

    @Test
    fun textReadsOverTwoUnrelatedColoursOfOneCover() {
        // The second colour is a swatch of its own, as far from the first as the cover has: here the opposite hue,
        // and the lightest and the loudest covers against each other.
        val pairs = covers.zip(covers.reversed()) + listOf(Color.White to Color.Yellow, Color.Yellow to Color.White)
        for (palette in palettes) {
            val grounds = palette.grounds().let { all -> listOf(all.first()) + all.drop(1).filterIndexed { index, _ -> index % 5 == 0 } }
            for ((one, other) in pairs) {
                val lights = CoverColours.lights(one.toArgb(), other.toArgb(), palette)!!
                for (ground in grounds) {
                    val both = lights.second.compositeOver(lights.first.compositeOver(ground))
                    assertCarriesText(palette, "${hex(one)} with ${hex(other)}", both)
                }
            }
        }
    }

    @Test
    fun aDrawnColourCarriesTheTextEvenAsAWholeSurface() {
        // The rule itself: the colour holds the text with nothing under it, so no strength and no overlap can break it.
        for (palette in palettes) {
            for (cover in covers) {
                val drawn = CoverColours.drawn(cover, palette)
                assertEquals(1f, drawn.alpha)
                assertCarriesText(palette, "${hex(cover)} drawn as ${hex(drawn)}", drawn)
            }
        }
    }

    @Test
    fun onADarkThemeACoverKeepsItsHueAndOnlyComesDownInLightness() {
        val dark = palettes.filter { !it.isLight }
        for (palette in dark) {
            for (cover in covers) {
                val drawn = CoverColours.drawn(cover, palette)
                assertTrue(
                    "${palette.name()} ${hex(cover)} became lighter as ${hex(drawn)}",
                    ThemeMath.lightness(drawn) <= ThemeMath.lightness(cover) + 0.5f,
                )
                val (hue, saturation) = accentHueSaturation(cover.toArgb())
                val (drawnHue, drawnSaturation) = accentHueSaturation(drawn.toArgb())
                // A hue is only worth holding to where there is colour and light enough left to see one.
                if (saturation > 0.3f && drawnSaturation > 0.3f && ThemeMath.lightness(drawn) > 12f) {
                    val apart = abs(hue - drawnHue).let { if (it > 180f) 360f - it else it }
                    assertTrue("${palette.name()} ${hex(cover)} turned $apart degrees as ${hex(drawn)}", apart <= 8f)
                }
            }
        }
        // A cover that is already dark enough is drawn as it is.
        val navy = Color(0xFF0B1B3A)
        assertEquals(navy, CoverColours.drawn(navy, FramePalettes.of(FrameThemeId.Black)))
        // And the loudest ones are still a colour afterwards, not black.
        for (loud in listOf(Color.Yellow, Color.White, Color(0xFF39FF14))) {
            for (palette in dark) {
                assertTrue("${palette.name()} ${hex(loud)}", ThemeMath.lightness(CoverColours.drawn(loud, palette)) > 15f)
            }
        }
    }

    @Test
    fun onALightThemeACoverIsLiftedTowardTheCanvas() {
        for (palette in palettes.filter { it.isLight }) {
            for (cover in covers) {
                val drawn = CoverColours.drawn(cover, palette)
                // At least the 40% the cover glow always lifted by: no channel is further from the canvas than that.
                for ((from, to, got) in listOf(
                    Triple(cover.red, palette.canvas.red, drawn.red),
                    Triple(cover.green, palette.canvas.green, drawn.green),
                    Triple(cover.blue, palette.canvas.blue, drawn.blue),
                )) {
                    assertTrue("${palette.name()} ${hex(cover)} as ${hex(drawn)}", abs(got - to) <= abs(from - to) * 0.62f + 0.03f)
                }
            }
        }
    }

    @Test
    fun aCoverLendsTwoLightsAndOneColourGivesItsNeighbourForTheSecond() {
        val black = FramePalettes.of(FrameThemeId.Black)
        val light = FramePalettes.of(FrameThemeId.Light)
        assertNull(CoverColours.lights(null, null, black))
        assertNull(CoverColours.lights(null, 0xFF112233.toInt(), black))

        val teal = 0xFF1F6F7A.toInt()
        val orange = 0xFFC86A2E.toInt()
        val both = CoverColours.lights(teal, orange, black)!!
        assertEquals(CoverColours.FirstAlpha, both.first.alpha, 0.003f)
        assertEquals(CoverColours.SecondAlpha, both.second.alpha, 0.003f)
        assertEquals(CoverColours.drawn(Color(teal), black).toArgb() and 0xFFFFFF, both.first.toArgb() and 0xFFFFFF)
        assertEquals(CoverColours.drawn(Color(orange), black).toArgb() and 0xFFFFFF, both.second.toArgb() and 0xFFFFFF)

        // With no second colour stored, the page still has two: the first and the colour beside it.
        val alone = CoverColours.lights(teal, null, black)!!
        val neighbour = CoverColours.neighbour(Color(teal))
        assertNotEquals(alone.first.toArgb() and 0xFFFFFF, alone.second.toArgb() and 0xFFFFFF)
        assertEquals(CoverColours.drawn(neighbour, black).toArgb() and 0xFFFFFF, alone.second.toArgb() and 0xFFFFFF)
        val (hue, saturation) = accentHueSaturation(teal)
        val (turned, kept) = accentHueSaturation(neighbour.toArgb())
        assertEquals(40f, (turned - hue + 360f) % 360f, 3f)
        assertEquals(saturation, kept, 0.05f)
        // A grey has no hue to turn.
        val grey = Color(0xFF777777)
        assertEquals(grey, CoverColours.neighbour(grey))

        // On a light canvas the lights are laid on more thinly.
        val pale = CoverColours.lights(teal, orange, light)!!
        assertTrue(pale.first.alpha < both.first.alpha && pale.second.alpha < both.second.alpha)
        // A stored colour is taken as opaque, whatever its top byte says.
        assertEquals(both, CoverColours.lights(teal and 0xFFFFFF, orange and 0xFFFFFF, black))
    }

    @Test
    fun aSwipeCarriesTheColoursFromOneCoverToTheNext() {
        val black = FramePalettes.of(FrameThemeId.Black)
        val a = CoverColours.lights(0xFFC86A2E.toInt(), 0xFF1F6F7A.toInt(), black)!!
        val b = CoverColours.lights(0xFF2F6FD0.toInt(), 0xFF9AD1FF.toInt(), black)!!
        val c = CoverColours.lights(0xFFB3202E.toInt(), 0xFFE0A23B.toInt(), black)!!
        val pages = listOf(a, b, c)

        // At rest the page shows the lights of its own cover, the very object, so nothing is drawn again.
        assertSame(a, CoverColours.at(pages, 0f))
        assertSame(b, CoverColours.at(pages, 1f))
        assertSame(c, CoverColours.at(pages, 2f))
        assertSame(a, CoverColours.at(pages, -0.4f))
        assertSame(c, CoverColours.at(pages, 7f))
        assertNull(CoverColours.at(emptyList(), 0f))
        assertNull(CoverColours.at(pages, Float.NaN))

        // Half way, each light is half way, channel by channel.
        val half = CoverColours.at(pages, 0.5f)!!
        assertEquals((a.first.red + b.first.red) / 2f, half.first.red, 0.01f)
        assertEquals((a.first.blue + b.first.blue) / 2f, half.first.blue, 0.01f)
        assertEquals((a.second.green + b.second.green) / 2f, half.second.green, 0.01f)
        assertEquals(a.first.alpha, half.first.alpha, 0.01f)

        // It follows the finger: every step of a swipe is nearer the next cover than the step before, both ways.
        var last = 0f
        for (step in 1..20) {
            val now = CoverColours.at(pages, 1f + step / 20f)!!
            val gone = abs(now.first.red - b.first.red) + abs(now.first.green - b.first.green) + abs(now.first.blue - b.first.blue)
            assertTrue("step $step", gone >= last - 0.004f)
            last = gone
        }
        assertEquals(CoverColours.at(pages, 1.25f), CoverColours.blend(b, c, 0.25f))
        assertEquals(CoverColours.blend(a, b, 0.3f), CoverColours.blend(b, a, 0.7f))
    }

    @Test
    fun aCoverWithNoColoursFadesItsNeighboursLightsInAndOut() {
        val black = FramePalettes.of(FrameThemeId.Black)
        val a = CoverColours.lights(0xFFC86A2E.toInt(), 0xFF1F6F7A.toInt(), black)!!
        assertNull(CoverColours.blend(null, null, 0.5f))
        val leaving = CoverColours.blend(a, null, 0.25f)!!
        // The colour stays the cover's own while its strength goes: a clear end lends no colour.
        assertEquals(a.first.red, leaving.first.red, 0.01f)
        assertEquals(a.first.green, leaving.first.green, 0.01f)
        assertEquals(a.first.alpha * 0.75f, leaving.first.alpha, 0.01f)
        assertEquals(a.second.alpha * 0.75f, leaving.second.alpha, 0.01f)
        val arriving = CoverColours.blend(null, a, 0.25f)!!
        assertEquals(a.first.blue, arriving.first.blue, 0.01f)
        assertEquals(a.first.alpha * 0.25f, arriving.first.alpha, 0.01f)
        assertEquals(0f, CoverColours.blend(a, null, 1f)!!.first.alpha, 0f)
        assertSame(a, CoverColours.blend(a, null, 0f))
        assertSame(a, CoverColours.at(listOf(a, null), 0f))
        assertNull(CoverColours.at(listOf(null, null), 0.5f))
    }

    @Test
    fun theLightsBelongToTheTopOfThePageAndLeaveWithIt() {
        val art = 1000f
        assertEquals(1f, CoverColours.scrollStrength(0, 0, art), 0f)
        assertEquals(0.75f, CoverColours.scrollStrength(0, 250, art), 0.0001f)
        assertEquals(0f, CoverColours.scrollStrength(0, 1000, art), 0f)
        assertEquals(0f, CoverColours.scrollStrength(0, 1400, art), 0f)
        // Once the art is no longer the first item in view, nothing of them is left.
        assertEquals(0f, CoverColours.scrollStrength(1, 0, art), 0f)
        assertEquals(0f, CoverColours.scrollStrength(3, 20, art), 0f)
        assertEquals(0f, CoverColours.scrollStrength(0, 0, 0f), 0f)
        // They go up with the list, pixel for pixel, while the art is in view.
        assertEquals(250f, CoverColours.scrolledAway(0, 250), 0f)
        assertEquals(0f, CoverColours.scrolledAway(2, 250), 0f)
    }
}
