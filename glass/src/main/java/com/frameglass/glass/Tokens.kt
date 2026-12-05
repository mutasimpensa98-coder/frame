package com.frameglass.glass

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The colours of the window in front, as plain values that also work in top-level code and draw lambdas.
 * Prefer [FrameTheme.colors] in new code: it is scoped to its composition. A value kept in a top-level
 * `val` stays the colour it was on first use, so it misses a theme change.
 *
 * The names come from the dark look: [White] is the main content colour and turns near-black on light.
 */
object FrameColors {
    /**
     * The one flat colour of the page. A page paints its background with `Modifier.frameCanvas()`, which is this
     * colour on a plain theme and the backdrop on a gradient one: never fill a page with this.
     */
    val Canvas: Color get() = ThemeBridge.palette.canvas

    /** Raised surface, such as chips and dropdowns. A wash on a gradient theme: see [SolidElevated]. */
    val Elevated: Color get() = ThemeBridge.palette.elevated

    /** Card surface, such as Settings groups. A wash on a gradient theme: see [SolidCard]. */
    val Card: Color get() = ThemeBridge.palette.card

    /** [Elevated] as an opaque colour, for a surface that must hide what is under it. */
    val SolidElevated: Color get() = ThemeBridge.palette.solidElevated

    /** [Card] as an opaque colour, for a surface that must hide what is under it, such as a row a finger lifted. */
    val SolidCard: Color get() = ThemeBridge.palette.solidCard

    /** Main text and icons on the canvas and on glass. */
    val White: Color get() = ThemeBridge.palette.content

    /** Secondary text on the canvas and on glass. */
    val SecondaryText: Color get() = ThemeBridge.palette.secondaryContent

    /** Text and icons on [AccentFill]. */
    val OnWhite: Color get() = ThemeBridge.palette.onAccent

    /** The accent as text and lines. */
    val Accent: Color get() = ThemeBridge.palette.accent

    /** The accent as a fill, such as the primary pill. */
    val AccentFill: Color get() = ThemeBridge.palette.accentFill

    /** The accent for marks drawn on art. */
    val MediaAccent: Color get() = ThemeBridge.palette.mediaAccent

    /** The faintest edge and divider. */
    val Divider: Color get() = ThemeBridge.palette.hairline

    /** Main text and icons over art and dark scrims, white in both themes. */
    val OnMedia: Color get() = MediaColors.Content

    /** Secondary text over art and dark scrims, in both themes. */
    val OnMediaSecondary: Color get() = MediaColors.SecondaryContent

    /** Status colour for errors only. */
    val Error: Color get() = ThemeBridge.palette.error

    /** Status colour for warnings only. */
    val Warning: Color get() = ThemeBridge.palette.warning
}

private const val MaxGlowAlpha = 0.16f
private const val LightGlowLift = 0.4f

/**
 * A soft radial glow from a cover's dominant colour, capped at 16% so the canvas keeps its own tone. On
 * light the colour lifts toward the canvas, because a dark cover would otherwise read as a smudge.
 *
 * It is what a cover gives the page while "Colours follow the cover" is off, and in power saving. With the
 * switch on, the page draws the two lights of the cover as its background instead ([coverCanvas]), and this draws
 * nothing.
 */
@Composable
fun Modifier.coverGlow(argb: Int?): Modifier {
    if (argb == null || coverColoursShown()) return this
    val colors = FrameTheme.colors
    val glow = remember(argb, colors) {
        val cover = Color(argb)
        (if (colors.isLight) lerp(cover, colors.canvas, LightGlowLift) else cover).copy(alpha = MaxGlowAlpha)
    }
    return drawWithCache {
        val brush = Brush.radialGradient(
            colors = listOf(glow, Color.Transparent),
            center = Offset(size.width / 2f, size.height * 0.4f),
            radius = size.maxDimension * 0.7f,
        )
        onDrawBehind { drawRect(brush) }
    }
}

/** Corner shapes from brief 7.2. */
object FrameShapes {
    /** Posters, and the 16:9 cards that sit beside them in the reference. */
    val Poster = RoundedCornerShape(12.dp)

    /** Grouped cards. */
    val Card = RoundedCornerShape(24.dp)

    /** Sheets and menus. */
    val Sheet = RoundedCornerShape(24.dp)

    /** Dialogs. */
    val Dialog = RoundedCornerShape(28.dp)

    /** Chips and pills. */
    val Chip = RoundedCornerShape(percent = 50)
}

/** The spacing scale from brief 7.2. */
object FrameSpacing {
    /** 4 dp. */
    val S4 = 4.dp

    /** 8 dp. */
    val S8 = 8.dp

    /** 12 dp. */
    val S12 = 12.dp

    /** 16 dp. */
    val S16 = 16.dp

    /** 24 dp. */
    val S24 = 24.dp

    /** 32 dp. */
    val S32 = 32.dp

    /** 48 dp. */
    val S48 = 48.dp
}

/**
 * What [FrameSizes.TabBarClearance] is here. The screen that draws [LiquidTabBar] provides it for its tabs, so every
 * list reads the room it must leave from one place. Without a bar it is the plain margin.
 */
val LocalTabBarClearance = compositionLocalOf { FrameSizes.TabBarHiddenClearance }

/** Fixed proportions and sizes shared by the screens. */
object FrameSizes {
    /** Width over height of a poster. */
    const val PosterRatio = 2f / 3f

    /** Width over height of a landscape card. */
    const val LandscapeRatio = 1.77f

    /** Poster width in a horizontal row. */
    val PosterWidth = 124.dp

    /** Landscape card width in a horizontal row, about 1.64 times the poster. */
    val LandscapeWidth = 204.dp

    /** Height of [LiquidTabBar] without its margins. */
    val TabBarHeight = 64.dp

    /**
     * List bottom padding for a screen that can be a tab; add the navigation bar inset to it. It follows the bar
     * ([LocalTabBarClearance]): room for [LiquidTabBar] where one is on screen, and a plain margin where the bar
     * is hidden or the screen was opened as a page of its own.
     */
    val TabBarClearance: Dp
        @Composable
        @ReadOnlyComposable
        get() = LocalTabBarClearance.current

    /** [TabBarClearance] under a [LiquidTabBar]. */
    val TabBarShownClearance = 88.dp

    /** [TabBarClearance] with no bar on screen. */
    val TabBarHiddenClearance = 32.dp

    /** Height of [TopGlassBar] without the status bar. */
    val TopBarHeight = 64.dp

    /** How far a page scrolls while [TopGlassBar] turns from clear to glass. */
    val TopBarCollapse = 64.dp
}
