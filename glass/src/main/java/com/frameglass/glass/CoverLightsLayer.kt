package com.frameglass.glass

import android.graphics.Matrix
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RadialGradientShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer

// Where the two lights of a cover sit on the page, as shares of it, after the storyboard of 2026-12-05: the first
// from the top, right of the middle, gone by two thirds of the height; the second lower, from the left edge.
// Like the backdrop of a gradient theme they are art, and do not mirror with the language.
private const val FirstCenterX = 0.70f
private const val FirstCenterY = 0f
private const val FirstRadiusX = 0.68f
private const val FirstRadiusY = 0.66f
private const val SecondCenterX = 0f
private const val SecondCenterY = 0.58f
private const val SecondRadiusX = 0.58f
private const val SecondRadiusY = 0.33f

/**
 * True where pages draw [coverLights]: "Colours follow the cover" is on and the phone is not saving power. Where
 * it is false a page draws what the switch always drew when off, the one soft [coverGlow].
 */
@Composable
fun coverColoursShown(): Boolean = LocalCoverColours.current && rememberEffectsLevel() == EffectsLevel.Full

/** The lights of a cover with these stored colours on the theme in force, worked out once per cover and theme. */
@Composable
fun rememberCoverLights(dominant: Int?, second: Int?): CoverLights? {
    val colors = FrameTheme.colors
    return remember(dominant, second, colors) { CoverColours.lights(dominant, second, colors) }
}

// One light of a cover, as a brush that is made again only when its colour changes: a pager between two covers
// changes it every frame of a swipe, and a page at rest never does.
private class LightBrush(
    private val center: Offset,
    private val radius: Float,
    private val stretch: Float,
) {
    private var colour = Color.Unspecified
    private var brush: Brush? = null

    fun of(color: Color): Brush? {
        if (color.alpha <= 0f) return null
        if (color != colour || brush == null) {
            val shader = RadialGradientShader(center, radius, listOf(color, color.copy(alpha = 0f)))
            shader.setLocalMatrix(Matrix().apply { setScale(1f, stretch, center.x, center.y) })
            brush = ShaderBrush(shader)
            colour = color
        }
        return brush
    }
}

private class CoverLightsPaint(size: Size) {
    private val first = LightBrush(
        center = Offset(FirstCenterX * size.width, FirstCenterY * size.height),
        radius = FirstRadiusX * size.width,
        stretch = FirstRadiusY * size.height / (FirstRadiusX * size.width),
    )
    private val second = LightBrush(
        center = Offset(SecondCenterX * size.width, SecondCenterY * size.height),
        radius = SecondRadiusX * size.width,
        stretch = SecondRadiusY * size.height / (SecondRadiusX * size.width),
    )

    fun draw(scope: DrawScope, lights: CoverLights, strength: Float) = with(scope) {
        first.of(lights.first)?.let { drawRect(it, alpha = strength) }
        second.of(lights.second)?.let { drawRect(it, alpha = strength) }
    }
}

/**
 * Draws the two lights of a cover over the background of a page, on a layout the size of the screen. Both
 * [lights] and [strength] are read while drawing, so a pager can carry the colours from one cover to the next
 * with the finger, and a list can take them away as it scrolls, with no recomposition and nothing restarted.
 */
fun Modifier.coverLights(strength: () -> Float = { 1f }, lights: () -> CoverLights?): Modifier = drawWithCache {
    val paint = if (size.isEmpty()) null else CoverLightsPaint(size)
    onDrawBehind {
        val shown = lights()
        val alpha = strength().coerceIn(0f, 1f)
        if (paint != null && shown != null && alpha > 0f) paint.draw(this, shown, alpha)
    }
}

/**
 * Lets art dissolve into the page under it. [veil] says how much of the page shows at each height of the art,
 * from 0, the top, to 1, the bottom: 0 is the art whole and 1 is the page alone.
 *
 * On a flat canvas the veil is the canvas colour laid over the art, as it always was. Where the page is not one
 * colour, on a gradient theme or with the lights of a cover behind the art, a veil of one colour would show as a
 * band, so there the art itself turns clear and what is behind it shows through.
 */
@Composable
fun Modifier.dissolveIntoPage(vararg veil: Pair<Float, Float>): Modifier {
    val colors = FrameTheme.colors
    val pictured = colors.coats.any { it.backdrop != null } && rememberEffectsLevel() == EffectsLevel.Full
    val stops = remember(veil.toList()) { veil.toList() }
    if (!pictured && !coverColoursShown()) {
        val canvas = colors.canvas
        return drawWithCache {
            val brush = Brush.verticalGradient(*Array(stops.size) { stops[it].first to canvas.copy(alpha = stops[it].second) })
            onDrawWithContent {
                drawContent()
                drawRect(brush)
            }
        }
    }
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
        val brush = Brush.verticalGradient(*Array(stops.size) { stops[it].first to Color.Black.copy(alpha = stops[it].second) })
        onDrawWithContent {
            drawContent()
            drawRect(brush, blendMode = BlendMode.DstOut)
        }
    }
}
