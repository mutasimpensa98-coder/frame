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

private val Whole: () -> Float = { 1f }

/**
 * True where pages draw the lights of a cover ([coverCanvas]): "Colours follow the cover" is on and the phone is
 * not saving power. Where it is false a page draws what the switch always drew when off, the one soft [coverGlow].
 */
@Composable
fun coverColoursShown(): Boolean = LocalCoverColours.current && rememberEffectsLevel() == EffectsLevel.Full

/** The lights of a cover with these stored colours on the theme in force, for [place], worked out once per cover and theme. */
@Composable
fun rememberCoverLights(dominant: Int?, second: Int?, place: CoverPlace): CoverLights? {
    val colors = FrameTheme.colors
    return remember(dominant, second, colors, place) { CoverColours.lights(dominant, second, colors, place) }
}

// One light of a cover, as a brush that is made again only when its colour changes: a pager between two covers
// changes it every frame of a swipe, and a page at rest never does. [shape] says where it sits and how far it goes.
private class LightBrush(shape: BackdropGlow, size: Size) {
    private val center = Offset(shape.centerX * size.width, shape.centerY * size.height)
    private val radius = shape.radiusX * size.width
    private val stretch = shape.radiusY * size.height / radius
    private var colour = Color.Unspecified
    private var brush: Brush? = null

    fun of(color: Color): Brush? {
        if (color.alpha <= 0f) return null
        if (color != colour || brush == null) {
            // A round light, stretched down the page into the oval it is, clear at its edge in its own colour.
            val shader = RadialGradientShader(center, radius, listOf(color, color.copy(alpha = 0f)))
            shader.setLocalMatrix(Matrix().apply { setScale(1f, stretch, center.x, center.y) })
            brush = ShaderBrush(shader)
            colour = color
        }
        return brush
    }
}

// The page of a cover at one size: the run of a gradient theme without the theme's own lights, and the two lights
// of the cover. It follows CoverColours.pageAt, which is what the contrast tests read.
private class CoverCanvasPaint(place: CoverPlace, backdrop: FrameBackdrop?, size: Size) {
    private val run = backdrop?.let { BackdropPaint(it, size) }
    private val first = LightBrush(place.first(Color.Transparent), size)
    private val second = LightBrush(place.second(Color.Transparent), size)

    fun draw(scope: DrawScope, lights: CoverLights, strength: Float) = with(scope) {
        // The lights take the place of the theme's own two, as far as a cover is there at all.
        run?.drawRun(this, strength * lights.presence.coerceIn(0f, 1f))
        first.of(lights.first)?.let { drawRect(it, alpha = strength) }
        second.of(lights.second)?.let { drawRect(it, alpha = strength) }
    }
}

/**
 * The background of a page whose colours follow a cover: over what [frameCanvas] painted, the two lights of the
 * cover at [place], fixed to the screen, so the page keeps the mood of the title on show while its list scrolls.
 * On a gradient theme they replace the theme's own two lights on this page, and its run of colours stays. Put it
 * on a layout the size of the screen, under the list and inside the glass source, so the bars blur it too.
 *
 * Both [lights] and [strength] are read while drawing: a pager carries the colours from one cover to the next
 * with the finger, and a page fades them in, with no recomposition and nothing restarted.
 */
@Composable
fun Modifier.coverCanvas(place: CoverPlace, strength: () -> Float = Whole, lights: () -> CoverLights?): Modifier {
    val backdrop = FrameTheme.colors.backdrop
    return drawWithCache {
        val paint = if (size.isEmpty()) null else CoverCanvasPaint(place, backdrop, size)
        onDrawBehind {
            val shown = lights()
            val alpha = strength().coerceIn(0f, 1f)
            if (paint != null && shown != null && alpha > 0f) paint.draw(this, shown, alpha)
        }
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
