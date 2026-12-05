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
        const val chipFill = 0.12f
    }

    private fun FramePalette.name() = look.toString()

    private fun hex(color: Color) = "#%08X".format(color.toArgb())

    private fun ratio(front: Color, back: Color) =
        GlassContrast.ratio(if (front.alpha < 1f) front.compositeOver(back) else front, back)

    // The furthest any one channel of two colours is apart, 0 to 1: a plain measure of "not the same colour".
    private fun colourApart(one: Color, other: Color): Float =
        maxOf(abs(one.red - other.red), abs(one.green - other.green), abs(one.blue - other.blue))

    private fun hslSaturation(color: Color): Float {
        val high = maxOf(color.red, color.green, color.blue)
        val low = minOf(color.red, color.green, color.blue)
        return if (high == low) 0f else ((high - low) / (1f - abs(high + low - 1f))).coerceIn(0f, 1f)
    }

    // What a page can have behind the lights: the canvas, every part of a backdrop, and its run without the lights.
    private fun FramePalette.grounds(): List<Color> {
        val picture = backdrop ?: return listOf(canvas)
        val run = (0..6).flatMap { x -> (0..12).map { y -> picture.baseAt(x / 6f, y / 12f) } }
        return (listOf(canvas) + picture.samples(pictureColumns, pictureRows) + run).distinct()
    }

    /**
     * What is wrong with [lit] as the page behind the text of [place], or null when it carries all of it. Said
     * again here, apart from the rule under test: the section titles and labels in both strengths of text, the
     * accent as a line, on the page of a series the accent as text and the wash of a selected chip or a picked
     * row with its text, and on a gradient theme the cards and chips over the page, which are washes and let it
     * through with everything they hold.
     */
    private fun fault(palette: FramePalette, place: CoverPlace, lit: Color): String? {
        fun check(what: String, front: Color, back: Color, minimum: Float = GlassContrast.MinRatio): String? =
            ratio(front, back).takeIf { it < minimum }?.let { "$what is $it:1 on ${hex(back)}" }
        val faults = mutableListOf(
            check("content", palette.content, lit),
            check("secondary", palette.secondaryContent, lit),
            check("accent line", palette.accent, lit, GlassContrast.MinLargeRatio),
        )
        if (place == CoverPlace.Seasons) {
            val washed = palette.accent.copy(alpha = chipFill).compositeOver(lit)
            faults += check("accent text", palette.accent, lit)
            faults += check("accent on its chip", palette.accent, washed)
            faults += check("content on a picked row", palette.content, washed)
            faults += check("secondary on a picked row", palette.secondaryContent, washed)
        }
        if (palette.backdrop != null) {
            for (surface in listOf(palette.elevated.compositeOver(lit), palette.card.compositeOver(lit))) {
                for (text in listOf(palette.content, palette.secondaryContent, palette.accent, palette.error, palette.warning)) {
                    faults += check("text on a wash", text, surface)
                }
            }
        }
        return faults.firstOrNull { it != null }
    }

    private fun assertCarriesText(palette: FramePalette, place: CoverPlace, what: String, lit: Color) {
        val fault = fault(palette, place, lit)
        assertTrue("${palette.name()} $place, $what: $fault", fault == null)
    }

    @Test
    fun textReadsOverTheLightsOfAnyCoverOnEveryTheme() {
        for (palette in palettes) {
            val grounds = palette.grounds()
            for (place in CoverPlace.entries) {
                for (cover in covers) {
                    val lights = CoverColours.lights(cover.toArgb(), null, palette, place)!!
                    for (ground in grounds) {
                        // Each light at its centre, where it is strongest, and both as if they sat on one spot.
                        val first = lights.first.compositeOver(ground)
                        val second = lights.second.compositeOver(ground)
                        val both = lights.second.compositeOver(first)
                        assertCarriesText(palette, place, "first light of ${hex(cover)}", first)
                        assertCarriesText(palette, place, "second light of ${hex(cover)}", second)
                        assertCarriesText(palette, place, "both lights of ${hex(cover)}", both)
                    }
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
            for (place in CoverPlace.entries) {
                for ((one, other) in pairs) {
                    val lights = CoverColours.lights(one.toArgb(), other.toArgb(), palette, place)!!
                    for (ground in grounds) {
                        val both = lights.second.compositeOver(lights.first.compositeOver(ground))
                        assertCarriesText(palette, place, "${hex(one)} with ${hex(other)}", both)
                    }
                }
            }
        }
    }

    @Test
    fun textReadsHalfWayThroughASwipeBetweenAnyTwoCovers() {
        // A pager between two covers shows a blend of their lights, and a blend can be darker than both its ends:
        // red over green is. On a light theme, where the text is dark, that is the hard case.
        val pairs = covers.zip(covers.reversed()).filterIndexed { index, _ -> index % 2 == 0 } +
            listOf(Color.Red to Color.Green, Color.Blue to Color.Yellow, Color.Magenta to Color.Green)
        for (palette in palettes) {
            val grounds = palette.grounds().let { all -> listOf(all.first()) + all.drop(1).filterIndexed { index, _ -> index % 9 == 0 } }
            for (place in CoverPlace.entries) {
                for ((one, other) in pairs) {
                    val from = CoverColours.lights(one.toArgb(), null, palette, place)!!
                    val to = CoverColours.lights(other.toArgb(), one.toArgb(), palette, place)!!
                    for (fraction in listOf(0.25f, 0.5f, 0.75f)) {
                        val lights = CoverColours.blend(from, to, fraction)!!
                        for (ground in grounds) {
                            val first = lights.first.compositeOver(ground)
                            val what = "${hex(one)} to ${hex(other)} at $fraction"
                            assertCarriesText(palette, place, what, first)
                            assertCarriesText(palette, place, what, lights.second.compositeOver(first))
                            // And at half strength, where the page is a blend of the light and its ground.
                            assertCarriesText(palette, place, what, lights.first.copy(alpha = lights.first.alpha / 2f).compositeOver(ground))
                        }
                    }
                }
            }
        }
    }

    @Test
    fun textReadsEverywhereOnAPageLitByACover() {
        // The page as it is drawn: the canvas, or the run of a gradient theme without its own lights, with both
        // lights of the cover where they sit. Every point of it, the strongest under the first rows included,
        // carries the section titles, the labels under the posters and the text of Details.
        val loud = listOf(0xFFC86A2E, 0xFFB3202E, 0xFF2F6FD0, 0xFFFFFF00, 0xFFFFFFFF, 0xFF39FF14, 0xFF0B1B3A).map { Color(it) }
        for (palette in palettes) {
            for (place in CoverPlace.entries) {
                for (cover in loud) {
                    for (other in listOf<Int?>(null, 0xFFFFFF00.toInt(), 0xFF00C0FF.toInt())) {
                        val lights = CoverColours.lights(cover.toArgb(), other, palette, place)!!
                        val first = place.first(lights.first)
                        val second = place.second(lights.second)
                        val points = (0..10).flatMap { x -> (0..20).map { y -> x / 10f to y / 20f } } +
                            listOf(first.centerX to first.centerY, second.centerX to second.centerY)
                        for ((x, y) in points) {
                            val page = CoverColours.pageAt(place, lights, palette, x, y)
                            assertCarriesText(palette, place, "page of ${hex(cover)} at $x, $y", page)
                        }
                    }
                }
            }
        }
    }

    @Test
    fun aDrawnColourCarriesTheTextEvenAsAWholeSurface() {
        // The rule itself: the colour holds the text with nothing under it, so no strength and no overlap can break it.
        for (palette in palettes) {
            for (place in CoverPlace.entries) {
                for (cover in covers) {
                    val drawn = CoverColours.drawn(cover, palette, place)
                    assertEquals(1f, drawn.alpha)
                    assertCarriesText(palette, place, "${hex(cover)} drawn as ${hex(drawn)}", drawn)
                }
            }
        }
    }

    @Test
    fun onADarkThemeACoverKeepsItsHueAndIsAsStrongAsTheRuleAllows() {
        val dark = palettes.filter { !it.isLight }
        for (palette in dark) {
            for (place in CoverPlace.entries) {
                for (cover in covers) {
                    val drawn = CoverColours.drawn(cover, palette, place)
                    val (hue, saturation) = accentHueSaturation(cover.toArgb())
                    val (drawnHue, drawnSaturation) = accentHueSaturation(drawn.toArgb())
                    // A hue is only worth holding to where there is colour and light enough left to see one.
                    if (saturation > 0.3f && drawnSaturation > 0.3f && ThemeMath.lightness(drawn) > 12f) {
                        val apart = abs(hue - drawnHue).let { if (it > 180f) 360f - it else it }
                        assertTrue("${palette.name()} ${hex(cover)} turned $apart degrees as ${hex(drawn)}", apart <= 8f)
                    }
                    val spread = maxOf(cover.red, cover.green, cover.blue) - minOf(cover.red, cover.green, cover.blue)
                    if (spread < 0.12f) {
                        // A grey, however dark, is never made lighter: there is no colour in it to bring out.
                        assertTrue(
                            "${palette.name()} grey ${hex(cover)} became lighter as ${hex(drawn)}",
                            ThemeMath.lightness(drawn) <= ThemeMath.lightness(cover) + 0.5f,
                        )
                    } else if (drawn != Color.Black) {
                        // A colour is drawn as strong as the rule lets it be, whether the cover itself was
                        // brighter than that or darker: a few steps lighter, the text no longer holds.
                        val lighter = ThemeMath.tone(hue, hslSaturation(cover), ThemeMath.lightness(drawn) + 5f)
                        assertTrue(
                            "${palette.name()} $place ${hex(cover)} as ${hex(drawn)} could be stronger",
                            fault(palette, place, lighter) != null,
                        )
                    }
                }
            }
        }
        // So a navy poster and a sky blue one tint the page alike, and the loudest covers are still a colour.
        val black = FramePalettes.of(FrameThemeId.Black)
        val poster = Color(0xFF0B1B3A)
        val navy = CoverColours.drawn(poster, black, CoverPlace.Home)
        val sky = CoverColours.drawn(Color(0xFF8FC4FF), black, CoverPlace.Home)
        assertEquals(ThemeMath.lightness(sky), ThemeMath.lightness(navy), 2f)
        assertTrue(ThemeMath.lightness(navy) > ThemeMath.lightness(poster) + 10f)
        for (loud in listOf(Color.Yellow, Color.White, Color(0xFF39FF14))) {
            for (palette in dark) {
                val drawn = CoverColours.drawn(loud, palette, CoverPlace.Seasons)
                assertTrue("${palette.name()} ${hex(loud)} as ${hex(drawn)}", ThemeMath.lightness(drawn) > 10f)
            }
        }
        // A poster that is nearly black stays what it is.
        val soot = Color(0xFF100805)
        assertEquals(soot, CoverColours.drawn(soot, black, CoverPlace.Home))
    }

    @Test
    fun aPageWithNoAccentTextTakesAStrongerLight() {
        // Home and the page of a film hold section titles, labels and text, and the accent only as a line. The
        // page of a series also holds accent text on the wash of a selected chip, the strictest thing there is on
        // a theme with a coloured accent. So the same cover is the same colour on Home and on a film, never weaker
        // there than on a series, and on such a theme plainly stronger.
        for (palette in palettes) {
            for (cover in covers) {
                val home = CoverColours.drawn(cover, palette, CoverPlace.Home)
                assertEquals(home, CoverColours.drawn(cover, palette, CoverPlace.Details))
                if (palette.isLight) continue
                val series = CoverColours.drawn(cover, palette, CoverPlace.Seasons)
                assertTrue(
                    "${palette.name()} ${hex(cover)}: ${hex(home)} on Home, ${hex(series)} on a series",
                    ThemeMath.lightness(home) >= ThemeMath.lightness(series) - 0.6f,
                )
            }
        }
        val midnight = FramePalettes.of(FrameThemeId.Midnight)
        val orange = Color(0xFFC86A2E)
        val home = ThemeMath.lightness(CoverColours.drawn(orange, midnight, CoverPlace.Home))
        val series = ThemeMath.lightness(CoverColours.drawn(orange, midnight, CoverPlace.Seasons))
        assertTrue("Home $home, a series $series", home >= series + 8f)
    }

    @Test
    fun onALightThemeACoverIsLiftedTowardTheCanvas() {
        for (palette in palettes.filter { it.isLight }) {
            for (cover in covers) {
                val drawn = CoverColours.drawn(cover, palette, CoverPlace.Details)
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
    fun theLightsSitWhereThePageShowsUnderFullBleedArt() {
        // Phone check of 2026-12-05: Home's hero ends near 55% of the height and the art of Details near 45%, so
        // the first light is strongest just under that and reaches most of the way down, and the second comes
        // from the lower corner on the other side.
        val colour = Color.White.copy(alpha = 0.8f)
        val home = CoverPlace.Home.first(colour)
        val details = CoverPlace.Details.first(colour)
        val series = CoverPlace.Seasons.first(colour)
        assertEquals(0.70f, home.centerX, 0.001f)
        assertTrue(home.centerY in 0.50f..0.55f)
        assertTrue(details.centerY in 0.45f..0.50f)
        // A series is laid out as a film is: only what its page must carry differs.
        assertEquals(details.centerY, series.centerY, 0f)
        assertEquals(details.radiusY, series.radiusY, 0f)
        for (first in listOf(home, details)) {
            assertEquals(colour.alpha, first.alphaAt(first.centerX, first.centerY), 0.0001f)
            assertTrue(first.centerY + first.radiusY in 0.85f..0.901f)
            // Broad: still there at the far edge of the page beside its centre, and over half its strength well
            // into the rows under the art.
            assertTrue(first.alphaAt(0f, first.centerY) > 0.2f * colour.alpha)
            assertTrue(first.alphaAt(first.centerX, first.centerY + 0.15f) > 0.55f * colour.alpha)
            assertEquals(0f, first.alphaAt(first.centerX, 0.95f), 0f)
        }
        for (place in CoverPlace.entries) {
            val second = place.second(colour)
            assertEquals(0.05f, second.centerX, 0.001f)
            assertEquals(0.85f, second.centerY, 0.001f)
            assertEquals(colour.alpha, second.alphaAt(0.05f, 0.85f), 0.0001f)
            // The other side of the page from the first, and lower.
            assertTrue(second.alphaAt(0f, 0.9f) > place.first(colour).alphaAt(0f, 0.9f))
            assertEquals(0f, second.alphaAt(1f, 0.5f), 0f)
        }
    }

    @Test
    fun thePageUnderTheRowsReadsAsTintedByTheCover() {
        // What the phone check asked for, on the owner's Midnight theme, on Black and on a gradient: with a warm
        // cover and with a blue one, the page under the first rows is plainly not the plain theme. Home and a film
        // carry no accent text, so they take the most. A series is held lower by its selected season chip.
        val covers = listOf(0xFFC86A2E, 0xFFB3202E, 0xFF2F6FD0).map { it.toInt() }
        for (theme in listOf(FrameThemeId.Midnight, FrameThemeId.Black, FrameThemeId.Indigo)) {
            val palette = FramePalettes.of(theme)
            for (place in CoverPlace.entries) {
                for (cover in covers) {
                    val lights = CoverColours.lights(cover, null, palette, place)!!
                    val first = place.first(lights.first)
                    fun plain(x: Float, y: Float) = palette.backdrop?.baseAt(x, y) ?: palette.canvas
                    val rowsY = first.centerY + 0.15f
                    val strongest = colourApart(CoverColours.pageAt(place, lights, palette, first.centerX, first.centerY), plain(first.centerX, first.centerY))
                    val rows = colourApart(CoverColours.pageAt(place, lights, palette, 0.5f, rowsY), plain(0.5f, rowsY))
                    val what = "$theme $place ${hex(Color(cover))}: $strongest at the centre, $rows under the rows"
                    assertTrue(what, strongest >= if (place == CoverPlace.Seasons) 0.12f else 0.16f)
                    assertTrue(what, rows >= if (place == CoverPlace.Seasons) 0.06f else 0.10f)
                }
            }
        }
    }

    @Test
    fun onAGradientThemeTheLightsOfTheCoverTakeThePlaceOfTheThemesOwn() {
        val indigo = FramePalettes.of(FrameThemeId.Indigo)
        val lights = CoverColours.lights(0xFFC86A2E.toInt(), 0xFF1F6F7A.toInt(), indigo, CoverPlace.Home)!!
        val backdrop = indigo.backdrop!!
        // Far from both lights the page is the run alone, not the run with the theme's violet light on it.
        val corner = CoverColours.pageAt(CoverPlace.Home, lights, indigo, 1f, 0f)
        assertEquals(backdrop.baseAt(1f, 0f), corner)
        assertNotEquals(backdrop.colorAt(1f, 0f), corner)
        // A cover is wholly there, and a pager half way to a title without one is half way back to the theme.
        assertEquals(1f, lights.presence, 0f)
        assertEquals(0.5f, CoverColours.blend(lights, null, 0.5f)!!.presence, 0.0001f)
        assertEquals(0.25f, CoverColours.at(listOf(null, lights), 0.25f)!!.presence, 0.0001f)
        assertEquals(1f, CoverColours.blend(lights, lights, 0.4f)!!.presence, 0f)
    }

    @Test
    fun aCoverLendsTwoLightsAndOneColourGivesItsNeighbourForTheSecond() {
        val black = FramePalettes.of(FrameThemeId.Black)
        val light = FramePalettes.of(FrameThemeId.Light)
        val place = CoverPlace.Home
        assertNull(CoverColours.lights(null, null, black, place))
        assertNull(CoverColours.lights(null, 0xFF112233.toInt(), black, place))

        val teal = 0xFF1F6F7A.toInt()
        val orange = 0xFFC86A2E.toInt()
        val both = CoverColours.lights(teal, orange, black, place)!!
        assertEquals(CoverColours.FirstAlpha, both.first.alpha, 0.003f)
        assertEquals(CoverColours.SecondAlpha, both.second.alpha, 0.003f)
        assertEquals(CoverColours.drawn(Color(teal), black, place).toArgb() and 0xFFFFFF, both.first.toArgb() and 0xFFFFFF)
        assertEquals(CoverColours.drawn(Color(orange), black, place).toArgb() and 0xFFFFFF, both.second.toArgb() and 0xFFFFFF)

        // With no second colour stored, the page still has two: the first and the colour beside it.
        val alone = CoverColours.lights(teal, null, black, place)!!
        val neighbour = CoverColours.neighbour(Color(teal))
        assertNotEquals(alone.first.toArgb() and 0xFFFFFF, alone.second.toArgb() and 0xFFFFFF)
        assertEquals(CoverColours.drawn(neighbour, black, place).toArgb() and 0xFFFFFF, alone.second.toArgb() and 0xFFFFFF)
        val (hue, saturation) = accentHueSaturation(teal)
        val (turned, kept) = accentHueSaturation(neighbour.toArgb())
        assertEquals(40f, (turned - hue + 360f) % 360f, 3f)
        assertEquals(saturation, kept, 0.05f)
        // A grey has no hue to turn.
        val grey = Color(0xFF777777)
        assertEquals(grey, CoverColours.neighbour(grey))

        // On a light canvas the lights are laid on more thinly.
        val pale = CoverColours.lights(teal, orange, light, place)!!
        assertTrue(pale.first.alpha < both.first.alpha && pale.second.alpha < both.second.alpha)
        // A stored colour is taken as opaque, whatever its top byte says.
        assertEquals(both, CoverColours.lights(teal and 0xFFFFFF, orange and 0xFFFFFF, black, place))
    }

    @Test
    fun aSwipeCarriesTheColoursFromOneCoverToTheNext() {
        val black = FramePalettes.of(FrameThemeId.Black)
        val place = CoverPlace.Home
        val a = CoverColours.lights(0xFFC86A2E.toInt(), 0xFF1F6F7A.toInt(), black, place)!!
        val b = CoverColours.lights(0xFF2F6FD0.toInt(), 0xFF9AD1FF.toInt(), black, place)!!
        val c = CoverColours.lights(0xFFB3202E.toInt(), 0xFFE0A23B.toInt(), black, place)!!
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

        // It follows the finger: every step of a swipe is further from the cover it left than the step before.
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
        val a = CoverColours.lights(0xFFC86A2E.toInt(), 0xFF1F6F7A.toInt(), black, CoverPlace.Home)!!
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
}
