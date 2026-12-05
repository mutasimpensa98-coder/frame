package com.frameglass.glass

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import kotlin.math.floor

/**
 * The two lights a cover lends to the page behind it ("Colours follow the cover"), each as the colour that is
 * really drawn: already brought within what the theme's text can stand, with its strength in its alpha.
 */
@Immutable
class CoverLights internal constructor(val first: Color, val second: Color) {
    override fun equals(other: Any?): Boolean = other is CoverLights && first == other.first && second == other.second

    override fun hashCode(): Int = 31 * first.hashCode() + second.hashCode()

    override fun toString(): String = "CoverLights($first, $second)"
}

/**
 * The rule of "Colours follow the cover": what a cover's two colours become before they are drawn behind text.
 *
 * A cover can be any colour at all, pure yellow or white included, and the title, the icons of the top bar and
 * the text of the page sit right on it. So a cover colour is never drawn as it is. [drawn] gives the nearest
 * colour of the same hue that carries every text of the theme by itself, as if it were a surface of the theme.
 * Blending keeps luminance between its two ends, so a light of that colour, at any strength, over the theme's own
 * background and over the other light, carries the text too. CoverColoursTest holds that over a grid of covers.
 */
object CoverColours {
    /** The strength of the first light at its centre on a dark theme, as on the storyboard. */
    const val FirstAlpha = 0.80f

    /** The strength of the second light at its centre on a dark theme. */
    const val SecondAlpha = 0.40f

    // On a light canvas the lights are pastel and wide, so they are laid on more thinly.
    private const val LightFirstAlpha = 0.55f
    private const val LightSecondAlpha = 0.30f

    // A light theme lifts the cover toward its canvas, as the cover glow always did, and further where it must.
    private const val LightLift = 0.4f
    private const val LiftStep = 0.05f
    private const val LightnessStep = 1f
    private const val ChipFill = 0.12f

    // A cover of one colour gives its second light the neighbour this far round the hue circle.
    private const val NeighbourTurn = 40f

    private fun FramePalette.carries(ground: Color): Boolean {
        val bare = GlassContrast.reads(content, ground) &&
            GlassContrast.reads(secondaryContent, ground) &&
            GlassContrast.reads(accent, ground) &&
            GlassContrast.reads(accent, accent.copy(alpha = ChipFill).compositeOver(ground))
        // Cards and chips are opaque on a plain theme and hide the cover. On a gradient theme they are washes,
        // and whatever a card can hold, the error and the warning colour too, then sits on the cover as well.
        if (!bare || backdrop == null) return bare
        return listOf(ground, elevated.over(ground), card.over(ground)).all { surface ->
            listOf(content, secondaryContent, accent, error, warning).all { GlassContrast.reads(it, surface) }
        }
    }

    /**
     * The colour [cover] is drawn in on [palette], opaque. On a dark theme it keeps its hue and saturation and
     * comes down in lightness until it carries the text. On a light theme it is lifted toward the canvas, 40% at
     * least, and as far as the dark text needs. A cover that already holds comes back untouched on dark.
     */
    fun drawn(cover: Color, palette: FramePalette): Color {
        val solid = cover.copy(alpha = 1f)
        if (palette.isLight) {
            var lift = LightLift
            while (lift < 1f) {
                val lifted = ThemeMath.snap(lerp(solid, palette.canvas, lift))
                if (palette.carries(lifted)) return lifted
                lift += LiftStep
            }
            return palette.canvas
        }
        if (palette.carries(solid)) return solid
        val (hue, saturation) = hueSaturation(solid)
        var lightness = ThemeMath.lightness(solid)
        while (lightness > 0f) {
            lightness -= LightnessStep
            val darker = ThemeMath.tone(hue, saturation, lightness)
            if (palette.carries(darker)) return darker
        }
        return Color.Black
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
     * The lights of a cover whose stored colours are [dominant] and [second], as ARGB, on [palette]. Null without
     * a dominant colour: such a cover lends nothing. Without a second colour the [neighbour] of the first serves.
     */
    fun lights(dominant: Int?, second: Int?, palette: FramePalette): CoverLights? {
        if (dominant == null) return null
        val first = Color(dominant).copy(alpha = 1f)
        val other = second?.let { Color(it).copy(alpha = 1f) } ?: neighbour(first)
        return CoverLights(
            first = drawn(first, palette).copy(alpha = if (palette.isLight) LightFirstAlpha else FirstAlpha),
            second = drawn(other, palette).copy(alpha = if (palette.isLight) LightSecondAlpha else SecondAlpha),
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
        return CoverLights(
            first = mix(from?.first, to?.first, f),
            second = mix(from?.second, to?.second, f),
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

    /**
     * How far the lights have gone up with a list whose first item is the art they belong to, in pixels: the
     * scroll offset of that item while it is the first one in view.
     */
    fun scrolledAway(firstIndex: Int, firstOffset: Int): Float = if (firstIndex == 0) firstOffset.toFloat() else 0f

    /**
     * How strong the lights are over such a list, 1 to 0: whole at the top, fading as the art of [artPx] scrolls
     * away, and gone once it has left the screen, so nothing of them is left behind the rest of a long page.
     */
    fun scrollStrength(firstIndex: Int, firstOffset: Int, artPx: Float): Float =
        if (firstIndex != 0 || artPx <= 0f) 0f else (1f - firstOffset / artPx).coerceIn(0f, 1f)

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
