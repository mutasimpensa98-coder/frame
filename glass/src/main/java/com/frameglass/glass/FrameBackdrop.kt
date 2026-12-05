package com.frameglass.glass

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import kotlin.math.sqrt

/**
 * One soft light of a [FrameBackdrop]. Every position is a share of the page, so the picture is the same on any
 * screen: [centerX] and [centerY] are where the light is strongest, and it has gone to nothing [radiusX] of the
 * width and [radiusY] of the height away. [color] carries the strength at the centre in its alpha.
 */
@Immutable
class BackdropGlow internal constructor(
    val color: Color,
    val centerX: Float,
    val centerY: Float,
    val radiusX: Float,
    val radiusY: Float,
) {
    /** How much of [color] shows at this point of the page, 0 to its own alpha. */
    internal fun alphaAt(x: Float, y: Float): Float {
        val dx = (x - centerX) / radiusX
        val dy = (y - centerY) / radiusY
        return color.alpha * (1f - sqrt(dx * dx + dy * dy)).coerceIn(0f, 1f)
    }
}

/**
 * The background of a gradient theme: a run of three colours down the page, leaning a little to one side, with up
 * to two soft lights over it. It is the same picture behind every page, and it never mirrors with the language:
 * it is art, not layout.
 *
 * The run goes from [top] through [middle], reached [middleAt] of the way, to [bottom]. [lean] is the share of the
 * run that goes across the page instead of down it, so 0 is a plain vertical gradient.
 *
 * [colorAt] is the one description of the picture. The drawing in FrameCanvas.kt follows it, and ThemeContrastTest
 * reads it to hold every text of the theme to the contrast rule on every part of the picture.
 */
@Immutable
class FrameBackdrop internal constructor(
    val top: Color,
    val middle: Color,
    val bottom: Color,
    val middleAt: Float,
    val lean: Float,
    val glows: List<BackdropGlow>,
) {
    /** The colour of the run alone at this point, each of [x] and [y] from 0 to 1. */
    internal fun baseAt(x: Float, y: Float): Color {
        val along = (lean * x + (1f - lean) * y).coerceIn(0f, 1f)
        return if (along <= middleAt) {
            mix(top, middle, along / middleAt)
        } else {
            mix(middle, bottom, (along - middleAt) / (1f - middleAt))
        }
    }

    /** The colour of the whole picture at this point: the run with both lights at full strength. */
    fun colorAt(x: Float, y: Float): Color =
        glows.fold(baseAt(x, y)) { under, glow -> glow.color.copy(alpha = glow.alphaAt(x, y)).compositeOver(under) }

    /**
     * The picture on a grid of [columns] by [rows] points that reaches all four edges, and at the centre of every
     * light, which is where it is brightest and which a grid could step over.
     */
    fun samples(columns: Int, rows: Int): List<Color> {
        val grid = List(columns * rows) { index ->
            colorAt((index % columns) / (columns - 1f), (index / columns) / (rows - 1f))
        }
        return grid + glows.map { colorAt(it.centerX.coerceIn(0f, 1f), it.centerY.coerceIn(0f, 1f)) }
    }

    private companion object {
        // A plain blend of the stored values, channel by channel, which is how the phone draws a gradient. The
        // lerp of Compose goes through another colour space and would describe a picture nobody sees.
        fun mix(from: Color, to: Color, fraction: Float) = Color(
            red = from.red + (to.red - from.red) * fraction,
            green = from.green + (to.green - from.green) * fraction,
            blue = from.blue + (to.blue - from.blue) * fraction,
        )
    }
}
