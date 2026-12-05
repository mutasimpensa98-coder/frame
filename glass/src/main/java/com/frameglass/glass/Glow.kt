package com.frameglass.glass

import android.graphics.BlurMaskFilter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

internal val LocalGlow = staticCompositionLocalOf { false }

/**
 * The rule of the "Glow" switch (storyboard of 2026-12-05): a soft halo of the accent round the primary pill, the
 * selection pill of the tab bar and the selected filter chip. One look for all three: see [accentGlow].
 */
object GlowRules {
    /** A tight rim of the accent right at the edge, blurred enough that it is never a drawn outline. */
    const val RimAlpha = 0.55f

    /** The soft light further out. */
    const val HaloAlpha = 0.50f

    /**
     * How strong the glow is here, 0 for none. It is off in power saving (brief 7.9), and on a light theme, where
     * a halo of a dark accent is a smudge round the button and not a light. The player has no glow at all: its
     * theme is never given the switch.
     */
    fun strength(enabled: Boolean, light: Boolean, degraded: Boolean): Float =
        if (enabled && !light && !degraded) 1f else 0f
}

private val RimSpread = 1.dp
private val RimBlur = 3.dp
private val HaloSpread = 3.dp
private val HaloBlur = 16.dp
private val Whole: () -> Float = { 1f }

// One blurred ring of the glow. The paint and its blur are made once and kept: a draw sets an alpha and nothing more.
private class GlowRing(color: Color, private val peak: Float, blur: Float, private val spread: Float) {
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color.toArgb()
        maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
    }
    private var bounds = RoundRect(0f, 0f, 0f, 0f, CornerRadius.Zero)
    private var path: android.graphics.Path? = null

    fun shape(outline: Outline, size: Size) {
        when (outline) {
            is Outline.Rectangle -> bounds = grown(RoundRect(outline.rect, CornerRadius.Zero))
            is Outline.Rounded -> bounds = grown(outline.roundRect)
            // A free shape has no simple way to grow, so its ring starts at its edge.
            is Outline.Generic -> {
                bounds = RoundRect(size.toRect(), CornerRadius.Zero)
                path = outline.path.asAndroidPath()
            }
        }
    }

    // The pills and chips that glow have one radius all round, so the first corner speaks for the four.
    private fun grown(rect: RoundRect) = RoundRect(
        left = rect.left - spread,
        top = rect.top - spread,
        right = rect.right + spread,
        bottom = rect.bottom + spread,
        cornerRadius = CornerRadius(rect.topLeftCornerRadius.x + spread, rect.topLeftCornerRadius.y + spread),
    )

    fun draw(canvas: android.graphics.Canvas, strength: Float) {
        paint.alpha = (peak * strength * MaxAlpha).roundToInt()
        val free = path
        if (free != null) {
            canvas.drawPath(free, paint)
        } else {
            val radius = bounds.topLeftCornerRadius
            canvas.drawRoundRect(bounds.left, bounds.top, bounds.right, bounds.bottom, radius.x, radius.y, paint)
        }
    }

    private companion object {
        const val MaxAlpha = 255f
    }
}

/**
 * The glow of the "Glow" switch round this element, in the accent of the theme: put it before the background of
 * the pill or chip it belongs to. [shape] is the shape of that element, and [strength], read while drawing, lets a
 * chip bring its glow in and out as it is selected.
 *
 * The glow is drawn outside the shape only, so a translucent fill never fills with it, and it reaches past the
 * bounds of the element: a parent that clips cuts it. It costs nothing while still: the two blurred rings are
 * part of the element's own drawing, which is kept until something in it changes, and no layer is blurred.
 */
@Composable
fun Modifier.accentGlow(shape: Shape, strength: () -> Float = Whole): Modifier {
    val colors = FrameTheme.colors
    val degraded = rememberEffectsLevel() == EffectsLevel.Degraded
    if (GlowRules.strength(LocalGlow.current, colors.isLight, degraded) <= 0f) return this
    val color = colors.accentFill.copy(alpha = 1f)
    return drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val inside = Path().apply { addOutline(outline) }
        val rim = GlowRing(color, GlowRules.RimAlpha, RimBlur.toPx(), RimSpread.toPx()).apply { shape(outline, size) }
        val halo = GlowRing(color, GlowRules.HaloAlpha, HaloBlur.toPx(), HaloSpread.toPx()).apply { shape(outline, size) }
        onDrawBehind {
            val now = strength().coerceIn(0f, 1f)
            if (now > 0f) {
                clipPath(inside, ClipOp.Difference) {
                    drawIntoCanvas { canvas ->
                        halo.draw(canvas.nativeCanvas, now)
                        rim.draw(canvas.nativeCanvas, now)
                    }
                }
            }
        }
    }
}
