package com.frameglass.data.logic

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The second colour of a cover, for "Colours follow the cover" (owner request of 2026-12-05). The first is the
 * dominant colour the app always kept. The second is chosen from the same swatches: the one whose hue is furthest
 * from the dominant colour, among those that are a real part of the picture and a real colour.
 *
 * Pure, so it is tested without a phone: a swatch here is only a colour and how many pixels it stands for.
 */
internal object SecondColour {
    /** One colour of a picture, as RGB, and the number of pixels it stands for. */
    class Swatch(val rgb: Int, val population: Int)

    /** A swatch under this share of the picture is a detail, not a colour of the cover. */
    const val MIN_SHARE = 0.04f

    /** Below this saturation a colour is a grey, and its hue means nothing. */
    const val MIN_SATURATION = 0.2f

    /** Nearly black and nearly white have a hue in name only. */
    const val MIN_LIGHTNESS = 0.12f
    const val MAX_LIGHTNESS = 0.9f

    /** A hue this near the dominant one is the same colour to the eye: the cover is one colour. */
    const val MIN_HUE_APART = 30f

    private const val HALF_CIRCLE = 180f
    private const val FULL_CIRCLE = 360f

    private class Hsl(val hue: Float, val saturation: Float, val lightness: Float)

    private fun hsl(rgb: Int): Hsl {
        val r = ((rgb shr 16) and 255) / 255f
        val g = ((rgb shr 8) and 255) / 255f
        val b = (rgb and 255) / 255f
        val high = max(r, max(g, b))
        val low = min(r, min(g, b))
        val spread = high - low
        val lightness = (high + low) / 2f
        if (spread <= 0f) return Hsl(0f, 0f, lightness)
        val saturation = spread / (1f - abs(2f * lightness - 1f))
        val sixth = when (high) {
            r -> ((g - b) / spread).mod(6f)
            g -> (b - r) / spread + 2f
            else -> (r - g) / spread + 4f
        }
        return Hsl(sixth * 60f, saturation.coerceIn(0f, 1f), lightness)
    }

    private fun isColour(hsl: Hsl) =
        hsl.saturation >= MIN_SATURATION && hsl.lightness in MIN_LIGHTNESS..MAX_LIGHTNESS

    /** How far apart two hues are round the circle, 0 to 180 degrees. */
    internal fun hueApart(first: Float, second: Float): Float {
        val gap = abs(first - second) % FULL_CIRCLE
        return if (gap > HALF_CIRCLE) FULL_CIRCLE - gap else gap
    }

    /**
     * The second colour of a picture whose main colour is [dominant], as opaque ARGB, or null when the picture is
     * close to one colour. Where the dominant colour is itself a grey, as on a black poster with a red title, any
     * real colour is far from it, and the one that covers the most of the picture is taken.
     */
    fun pick(dominant: Int, swatches: List<Swatch>): Int? {
        val total = swatches.sumOf { it.population.toLong() }
        if (total <= 0) return null
        val main = hsl(dominant)
        val real = swatches
            .filter { it.population >= total * MIN_SHARE && (it.rgb and RGB) != (dominant and RGB) }
            .map { it to hsl(it.rgb) }
            .filter { (_, colour) -> isColour(colour) }
        val picked = if (isColour(main)) {
            real.filter { (_, colour) -> hueApart(colour.hue, main.hue) >= MIN_HUE_APART }
                // The furthest hue, and of two equally far the one that covers more of the picture.
                .maxWithOrNull(compareBy({ (_, colour) -> hueApart(colour.hue, main.hue) }, { (swatch, _) -> swatch.population }))
        } else {
            real.maxByOrNull { (swatch, _) -> swatch.population }
        }
        return picked?.first?.rgb?.or(OPAQUE)
    }

    private const val RGB = 0x00FFFFFF
    private const val OPAQUE = 0xFF000000.toInt()
}
