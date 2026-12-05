package com.frameglass.glass

import android.graphics.Matrix
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.RadialGradientShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope

/**
 * A [FrameBackdrop] made ready to draw at one size: its run and its lights as brushes, built once and drawn as
 * often as needed. It follows [FrameBackdrop.colorAt], which is what the contrast tests read.
 */
internal class BackdropPaint(backdrop: FrameBackdrop, size: Size) {
    private val base: Brush
    private val glows: List<Brush>

    init {
        // The run rises by `lean` across the width and by the rest down the height. A linear gradient is told by
        // its two ends, and the end that gives exactly that rise from the top left corner is the gradient of the
        // run divided by its own squared length.
        val acrossRise = backdrop.lean / size.width
        val downRise = (1f - backdrop.lean) / size.height
        val squared = acrossRise * acrossRise + downRise * downRise
        base = Brush.linearGradient(
            0f to backdrop.top,
            backdrop.middleAt to backdrop.middle,
            1f to backdrop.bottom,
            start = Offset.Zero,
            end = Offset(acrossRise / squared, downRise / squared),
        )
        glows = backdrop.glows.map { glow ->
            val center = Offset(glow.centerX * size.width, glow.centerY * size.height)
            val radius = glow.radiusX * size.width
            // A round light, stretched down the page into the oval it is. The clear end keeps the colour of the
            // light: fading to transparent black would grey it on the way out.
            val shader = RadialGradientShader(center, radius, listOf(glow.color, glow.color.copy(alpha = 0f)))
            shader.setLocalMatrix(Matrix().apply { setScale(1f, glow.radiusY * size.height / radius, center.x, center.y) })
            ShaderBrush(shader)
        }
    }

    fun draw(scope: DrawScope, alpha: Float = 1f) = with(scope) {
        drawRect(base, alpha = alpha)
        glows.forEach { drawRect(it, alpha = alpha) }
    }

    /** The run of colours alone, without the lights: the ground of a page that has the lights of a cover instead. */
    fun drawRun(scope: DrawScope, alpha: Float) = with(scope) {
        if (alpha > 0f) drawRect(base, alpha = alpha)
    }
}

/** The coats of a page background at one size. Only a gradient theme, or a fade to or from one, needs it. */
internal class CanvasPaint(private val coats: List<CanvasCoat>, size: Size) {
    private val paints = coats.map { coat -> coat.backdrop?.let { BackdropPaint(it, size) } }

    fun draw(scope: DrawScope) = with(scope) {
        coats.forEachIndexed { index, coat ->
            // The bottom coat is whole whatever its alpha says: there is nothing under it to show through.
            val alpha = if (index == 0) 1f else coat.alpha
            val paint = paints[index]
            if (paint == null) drawRect(coat.canvas, alpha = alpha) else paint.draw(this, alpha)
        }
    }

    companion object {
        /** Null where one flat colour is the whole background, which is every theme without a backdrop. */
        fun of(coats: List<CanvasCoat>, size: Size): CanvasPaint? =
            if (size.isEmpty() || coats.all { it.backdrop == null }) null else CanvasPaint(coats, size)
    }
}

/**
 * The background of a page: the flat canvas of a plain theme, or the backdrop of a gradient theme. Every page
 * paints its own with this, as it painted the canvas colour before the gradient themes.
 *
 * The backdrop is one picture the size of the screen, so it belongs on a layout that fills the screen. In power
 * saving (brief 7.9) a gradient theme shows its flat canvas, and nothing else changes. A theme change fades the
 * backgrounds into each other with the rest of the palette.
 */
@Composable
fun Modifier.frameCanvas(): Modifier {
    val colors = FrameTheme.colors
    val flat = rememberEffectsLevel() == EffectsLevel.Degraded
    return drawWithCache {
        val paint = if (flat) null else CanvasPaint.of(colors.coats, size)
        onDrawBehind {
            if (paint == null) drawRect(colors.canvas) else paint.draw(this)
        }
    }
}

/**
 * The background under the whole app, behind every page. On a gradient theme it is also a glass source of its own,
 * under the sources of the pages: a bar blurs what scrolls under it together with the backdrop behind that, so it
 * never shows as a flat band on a page that has nothing under the bar.
 */
@Composable
fun FrameCanvasRoot(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val blurred = FrameTheme.colors.coats.any { it.backdrop != null } && rememberEffectsLevel() == EffectsLevel.Full
    Box(modifier) {
        Box(Modifier.matchParentSize().then(if (blurred) Modifier.glassSource(BackdropZIndex) else Modifier).frameCanvas())
        content()
    }
}

private const val BackdropZIndex = -1f
