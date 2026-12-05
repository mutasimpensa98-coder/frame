package com.frameglass.glass

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import kotlin.math.ceil
import kotlin.math.floor

/**
 * The two lights a cover lends to the page behind it ("Colours follow the cover"), each as the colour that is
 * really drawn: already brought within what the theme's text can stand, with its strength in its alpha.
 *
 * [presence] is how much of a cover is there at all, 1 for a cover and less while a pager is between a cover and
 * a title that has none. On a gradient theme the lights take the place of the theme's own two, by that much.
 */
@Immutable
class CoverLights internal constructor(val first: Color, val second: Color, val presence: Float = 1f) {
    override fun equals(other: Any?): Boolean =
        other is CoverLights && first == other.first && second == other.second && presence == other.presence

    override fun hashCode(): Int = 31 * (31 * first.hashCode() + second.hashCode()) + presence.hashCode()

    override fun toString(): String = "CoverLights($first, $second, $presence)"
}

/**
 * Where the two lights of a cover sit on a page, as shares of it, fixed to the screen. The art of both pages is
 * full-bleed and covers the top half, so the lights are placed where they can be seen: the first is strongest
 * just under where the art dissolves into the page and reaches most of the way down, and the second comes from
 * the lower corner on the other side. Like the backdrop of a gradient theme they are art, and do not mirror with
 * the language.
 *
 * It is the one description of the picture: the drawing in CoverLightsLayer.kt follows it, and CoverColoursTest
 * reads it to hold the text of the page to the contrast rule where the lights are strongest.
 */
enum class CoverPlace(private val firstCenterY: Float, internal val accentText: Boolean) {
    /**
     * Home, whose hero ends a little past half the height. What sits on its page is section titles and the
     * labels under posters, in the main and the secondary text colour. The accent is there only as a line.
     */
    Home(0.53f, accentText = false),

    /** Details of a film or a video, whose art ends a little before half the height. Plain text, as on Home. */
    Details(0.47f, accentText = false),

    /**
     * Details of a series. Its page also carries the season chips, and the selected one is text in the accent on
     * a wash of the accent, as an episode picked in selection mode is text on that wash.
     */
    Seasons(0.47f, accentText = true),
    ;

    /** The first light in [color], which carries its strength at the centre in its alpha. */
    internal fun first(color: Color) = BackdropGlow(
        color = color,
        centerX = FirstCenterX,
        centerY = firstCenterY,
        radiusX = FirstRadiusX,
        radiusY = FirstReach - firstCenterY,
    )

    /** The second light in [color]. */
    internal fun second(color: Color) = BackdropGlow(
        color = color,
        centerX = SecondCenterX,
        centerY = SecondCenterY,
        radiusX = SecondRadiusX,
        radiusY = SecondRadiusY,
    )

    private companion object {
        const val FirstCenterX = 0.70f
        const val FirstRadiusX = 0.95f

        // The first light has gone to nothing this far down the page.
        const val FirstReach = 0.90f
        const val SecondCenterX = 0.05f
        const val SecondCenterY = 0.85f
        const val SecondRadiusX = 0.80f
        const val SecondRadiusY = 0.32f
    }
}

/**
 * The rule of "Colours follow the cover": what a cover's two colours become before they are drawn behind text.
 *
 * A cover can be any colour at all, pure yellow or white included, and the section titles, the labels under the
 * posters and the text of Details sit right on it. So a cover colour is never drawn as it is. [drawn] gives the
 * colour of the same hue that carries every text of the theme by itself, as if it were a surface of the theme,
 * and of those the strongest one: the page must read as tinted by the cover at a glance (phone check of
 * 2026-12-05), so the rule is the only thing that holds a light back.
 *
 * What is on the page is always a blend: a light at some strength over the theme's own background, over the
 * other light, or half way to the lights of the next cover. A blend is never lighter than the lightest of what
 * went into it, so on a dark theme, where the text is light, it carries the text if each colour does. It can be
 * darker than all of them, though, as red over green is. So on a light theme, where the text is dark, every
 * colour also stays at or above one floor, channel by channel, on which the text still reads: no blend of such
 * colours can go under it. CoverColoursTest holds all of that over a grid of covers.
 */
object CoverColours {
    /** The strength of the first light at its centre on a dark theme. */
    const val FirstAlpha = 0.90f

    /** The strength of the second light at its centre on a dark theme. */
    const val SecondAlpha = 0.60f

    // On a light canvas the lights are pastel and wide, so they are laid on a little more thinly.
    private const val LightFirstAlpha = 0.75f
    private const val LightSecondAlpha = 0.45f

    // A cover with less than this between its strongest and its weakest channel is a grey to the eye, however
    // high its saturation counts on paper, as on a nearly black poster. A grey is never made lighter: there is
    // no colour in it to bring out, and a grey haze over the page says nothing of the cover.
    private const val MinColour = 0.12f

    // No text of any theme reads on a colour lighter than this, so the search for the strongest one starts here.
    private const val SearchFrom = 60f
    private const val Margin = 1.5f
    private const val FloorStep = 0.01f
    private const val MaxChannel = 255f

    // A light theme lifts the cover toward its canvas, as the cover glow always did, and further where it must.
    private const val LightLift = 0.4f
    private const val LiftStep = 0.05f
    private const val LightnessStep = 1f
    private const val ChipFill = 0.12f

    // A cover of one colour gives its second light the neighbour this far round the hue circle.
    private const val NeighbourTurn = 40f

    private fun FramePalette.carries(ground: Color, place: CoverPlace): Boolean {
        // Text in both of its strengths everywhere, and the accent as a mark, which a progress line is.
        val page = GlassContrast.reads(content, ground) &&
            GlassContrast.reads(secondaryContent, ground) &&
            GlassContrast.reads(accent, ground, GlassContrast.MinLargeRatio)
        // Where the page holds text in the accent, that too, bare and on a wash of the accent, with the plain
        // text a picked row has on that wash. It is the strictest of them on a theme with a coloured accent, so
        // only a page that has such text pays for it.
        val bare = page && (!place.accentText || carriesAccentText(ground))
        // Cards and chips are opaque on a plain theme and hide the cover. On a gradient theme they are washes,
        // and whatever a card can hold, the error and the warning colour too, then sits on the cover as well.
        if (!bare || backdrop == null) return bare
        return listOf(ground, elevated.over(ground), card.over(ground)).all { surface ->
            listOf(content, secondaryContent, accent, error, warning).all { GlassContrast.reads(it, surface) }
        }
    }

    private fun FramePalette.carriesAccentText(ground: Color): Boolean {
        val washed = accent.copy(alpha = ChipFill).compositeOver(ground)
        return GlassContrast.reads(accent, ground) &&
            GlassContrast.reads(accent, washed) &&
            GlassContrast.reads(content, washed) &&
            GlassContrast.reads(secondaryContent, washed)
    }

    /**
     * The colour [cover] is drawn in on [palette] behind the text of [place], opaque. On a dark theme it keeps its
     * hue and saturation and takes the highest lightness at which it still carries that text: a bright cover
     * comes down to it, and a dark one that has a colour comes up to it, so a navy poster tints the page as
     * visibly as a sky blue one. A grey only ever comes down. On a light theme the cover is lifted toward the
     * canvas, 40% at least, and no further than the dark text needs.
     */
    fun drawn(cover: Color, palette: FramePalette, place: CoverPlace): Color {
        val solid = cover.copy(alpha = 1f)
        if (palette.isLight) {
            val floor = lightFloor(palette, place)
            var lift = LightLift
            while (lift < 1f) {
                val lifted = ThemeMath.snap(lerp(solid, palette.canvas, lift))
                val above = lifted.red >= floor.red && lifted.green >= floor.green && lifted.blue >= floor.blue
                if (above && palette.carries(lifted, place)) return lifted
                lift += LiftStep
            }
            return palette.canvas
        }
        val (hue, saturation) = hueSaturation(solid)
        // A colour holds when the one a little lighter still carries the text. Every light is drawn right at the
        // edge of the rule, and a blend rounds each channel to a whole step, which without the margin could land
        // a hair past it.
        fun holds(lightness: Float) = palette.carries(ThemeMath.tone(hue, saturation, lightness + Margin), place)
        val own = ThemeMath.lightness(solid)
        val coloured = maxOf(solid.red, solid.green, solid.blue) - minOf(solid.red, solid.green, solid.blue) >= MinColour
        if (!coloured && holds(own)) return solid
        var lightness = if (coloured) SearchFrom else own
        while (lightness > 0f) {
            if (holds(lightness)) return ThemeMath.tone(hue, saturation, lightness)
            lightness -= LightnessStep
        }
        return Color.Black
    }

    // The darkest shade of a light canvas on which the text of [place] still reads, each channel rounded up to a
    // whole step. The canvas and every light at or above it, channel by channel, blend to nothing under it.
    private fun lightFloor(palette: FramePalette, place: CoverPlace): Color {
        val canvas = palette.canvas
        var floor = canvas
        var share = 1f
        while (share > 0f) {
            share -= FloorStep
            val shade = Color(
                red = ceil(canvas.red * share * MaxChannel).toInt().coerceIn(0, 255),
                green = ceil(canvas.green * share * MaxChannel).toInt().coerceIn(0, 255),
                blue = ceil(canvas.blue * share * MaxChannel).toInt().coerceIn(0, 255),
            )
            if (!palette.carries(shade, place)) break
            floor = shade
        }
        return floor
    }

    /**
     * The page behind the text at one point, each of [x] and [y] from 0 to 1, with [lights] at full strength at
     * [place]: the flat canvas of a plain theme, or on a gradient theme the run of its backdrop without the
     * theme's own two lights, whose place these take.
     */
    fun pageAt(place: CoverPlace, lights: CoverLights, palette: FramePalette, x: Float, y: Float): Color {
        val ground = palette.backdrop?.baseAt(x, y) ?: palette.canvas
        return listOf(place.first(lights.first), place.second(lights.second)).fold(ground) { under, light ->
            light.color.copy(alpha = light.alphaAt(x, y)).compositeOver(under)
        }
    }

    /**
     * The colour beside [color] on the hue circle, for a cover that gave only one: the page always has two lights.
     * A grey has no hue to turn, and gives itself.
     */
    fun neighbour(color: Color): Color {
        val (hue, saturation) = hueSaturation(color)
        val max = maxOf(color.red, color.green, color.blue)
        val min = minOf(color.red, color.green, color.blue)
        return ThemeMath.snap(Color.hsl(ThemeMath.wrapHue(hue + NeighbourTurn), saturation, (max + min) / 2f))
    }

    /**
     * The lights of a cover whose stored colours are [dominant] and [second], as ARGB, on [palette], for the page
     * [place]. Null without a dominant colour: such a cover lends nothing. Without a second colour the
     * [neighbour] of the first serves.
     */
    fun lights(dominant: Int?, second: Int?, palette: FramePalette, place: CoverPlace): CoverLights? {
        if (dominant == null) return null
        val first = Color(dominant).copy(alpha = 1f)
        val other = second?.let { Color(it).copy(alpha = 1f) } ?: neighbour(first)
        return CoverLights(
            first = drawn(first, palette, place).copy(alpha = if (palette.isLight) LightFirstAlpha else FirstAlpha),
            second = drawn(other, palette, place).copy(alpha = if (palette.isLight) LightSecondAlpha else SecondAlpha),
        )
    }

    /**
     * The lights [fraction] of the way from [from] to [to], for a pager between two covers. A cover with no
     * lights is two clear ones, so its neighbour's fade in and out instead of changing colour.
     */
    fun blend(from: CoverLights?, to: CoverLights?, fraction: Float): CoverLights? {
        if (from == null && to == null) return null
        val f = fraction.coerceIn(0f, 1f)
        if (f <= 0f && from != null) return from
        if (f >= 1f && to != null) return to
        val before = from?.presence ?: 0f
        val after = to?.presence ?: 0f
        return CoverLights(
            first = mix(from?.first, to?.first, f),
            second = mix(from?.second, to?.second, f),
            presence = before + (after - before) * f,
        )
    }

    /**
     * The lights behind a pager of covers that stands at [position], in pages: [lights] of the page it is on,
     * on their way to the next by the part of the page already swiped. A position outside the list is its end.
     */
    fun at(lights: List<CoverLights?>, position: Float): CoverLights? {
        if (lights.isEmpty() || !position.isFinite()) return null
        val clamped = position.coerceIn(0f, lights.lastIndex.toFloat())
        val page = floor(clamped).toInt()
        val next = (page + 1).coerceAtMost(lights.lastIndex)
        return blend(lights[page], lights[next], clamped - page)
    }

    // A blend of what is seen: each colour weighted by its own alpha, so a clear end lends no colour of its own.
    private fun mix(from: Color?, to: Color?, fraction: Float): Color {
        val a = from ?: to!!.copy(alpha = 0f)
        val b = to ?: from!!.copy(alpha = 0f)
        val alpha = a.alpha + (b.alpha - a.alpha) * fraction
        if (alpha <= 0f) return a.copy(alpha = 0f)
        val fromWeight = a.alpha * (1f - fraction) / alpha
        val toWeight = b.alpha * fraction / alpha
        return Color(
            red = (a.red * fromWeight + b.red * toWeight).coerceIn(0f, 1f),
            green = (a.green * fromWeight + b.green * toWeight).coerceIn(0f, 1f),
            blue = (a.blue * fromWeight + b.blue * toWeight).coerceIn(0f, 1f),
            alpha = alpha.coerceIn(0f, 1f),
        )
    }

    // The HSL hue, in degrees, and saturation of a colour.
    private fun hueSaturation(color: Color): Pair<Float, Float> {
        val max = maxOf(color.red, color.green, color.blue)
        val min = minOf(color.red, color.green, color.blue)
        val spread = max - min
        if (spread <= 0f) return 0f to 0f
        val lightness = (max + min) / 2f
        val saturation = spread / (1f - kotlin.math.abs(2f * lightness - 1f))
        val hue = when (max) {
            color.red -> ((color.green - color.blue) / spread).mod(6f)
            color.green -> (color.blue - color.red) / spread + 2f
            else -> (color.red - color.green) / spread + 4f
        } * 60f
        return ThemeMath.wrapHue(hue) to saturation.coerceIn(0f, 1f)
    }
}
