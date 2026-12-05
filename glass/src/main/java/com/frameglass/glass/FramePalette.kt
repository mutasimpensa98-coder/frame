package com.frameglass.glass

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.util.lerp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A ready theme. The player and the feature tour keep [Black] in every theme. */
enum class FrameThemeId {
    /** The near-black canvas the app always had, and the default. */
    Black,

    /** A true black canvas, for AMOLED screens. */
    PureBlack,

    /** Navy, with a blue accent. */
    Midnight,

    /** Deep violet, with a violet accent. */
    Violet,

    /** Deep green, with a green accent. */
    Forest,

    /** Warm brown, with an amber accent. */
    Coffee,

    /** The soft off-white canvas. */
    Light,

    /** Cream, with a brown accent. */
    Paper,

    /** Violet running into deep indigo, with a lavender accent: the first of the gradient themes. */
    Indigo,

    /** Plum running into burnt orange, with a peach accent. */
    Sunset,

    /** Teal running into navy, with a cyan accent. */
    Ocean,

    /** Green running into dark teal, with a mint accent. */
    Emerald,

    /** Blue and violet with a green and a pink light, and a pale green accent. */
    Aurora,
    ;

    /** True for the themes with a light canvas, which take dark text and dark system bar icons. */
    val isLight: Boolean get() = this == Light || this == Paper

    /** True for the themes whose pages show a [FrameBackdrop] in place of one flat colour. */
    val isGradient: Boolean get() = this == Indigo || this == Sunset || this == Ocean || this == Emerald || this == Aurora
}

/** The colour of the primary pill, the tab selection pill, progress lines and chips. */
enum class FrameAccent {
    /** The neutral: white on dark and near-black on light, where the primary pill turns dark. */
    White,

    /** Blue. */
    Blue,

    /** Red. */
    Red,

    /** Green. */
    Green,

    /** Amber. */
    Amber,

    /** Violet. */
    Violet,

    /** Pink. */
    Pink,

    /** Cyan. */
    Cyan,
}

/**
 * The owner's own theme: three numbers, and everything else is derived from them (see [FramePalettes]).
 *
 * @property hue the background hue in degrees, 0 to 360.
 * @property shade how light the background is, from 0, pure black, to 1, the lightest. Up to [DarkShades] the
 * canvas is dark and takes light text. Above it the canvas is light and takes dark text. The mid tones between
 * the two, where neither white nor black text would read, are stepped over.
 * @property surface how far cards and bars sit from the background: 0 below it, a third level with it, 1 well
 * above it.
 */
@Immutable
data class CustomTheme(
    val hue: Float = DefaultHue,
    val shade: Float = DefaultShade,
    val surface: Float = DefaultSurface,
) {
    /** True when this theme has a light canvas and dark text. */
    val isLight: Boolean get() = shade > DarkShades

    companion object {
        /** The hue a custom theme starts from. */
        const val DefaultHue = 220f

        /** The shade a custom theme starts from: a deep blue-grey. */
        const val DefaultShade = 0.26f

        /** The surface tone a custom theme starts from. */
        const val DefaultSurface = 0.8f

        /** The "any colour" accent before the owner picks one, as ARGB. */
        const val DefaultAccent = 0xFF3CD3E0.toInt()

        /** The last [shade] that is still a dark canvas. */
        const val DarkShades = 0.6f
    }
}

/**
 * What the app should look like: a ready [theme], or [custom] in its place when it is set, and an accent.
 * A null [accent] is the theme's own, such as blue on [FrameThemeId.Midnight]. [accentArgb] is any colour
 * at all and wins over [accent]. The default is the dark look with its white accent.
 */
@Immutable
data class FrameLook(
    val theme: FrameThemeId = FrameThemeId.Black,
    val custom: CustomTheme? = null,
    /** Follow the phone's dark or light setting (see [shownWhen]). */
    val followSystem: Boolean = false,
    val accent: FrameAccent? = null,
    val accentArgb: Int? = null,
) {
    /** True when this look has a light canvas. */
    val isLight: Boolean get() = custom?.isLight ?: theme.isLight

    /**
     * The look to show while the phone is in dark mode or not. Without [followSystem] it is this one. With it,
     * the side that matches this theme shows it, and the other side shows Black or Light with the same accent.
     */
    fun shownWhen(systemDark: Boolean): FrameLook = when {
        !followSystem -> this
        systemDark != isLight -> copy(followSystem = false)
        systemDark -> copy(theme = FrameThemeId.Black, custom = null, followSystem = false)
        else -> copy(theme = FrameThemeId.Light, custom = null, followSystem = false)
    }
}

/**
 * One coat of a page background: the flat [canvas], or [backdrop] where the theme has one, laid on at [alpha].
 * A settled theme has one whole coat. A theme change in flight has the coats it is fading between.
 */
@Immutable
internal class CanvasCoat(val canvas: Color, val backdrop: FrameBackdrop?, val alpha: Float)

/** Every colour of one theme and accent. Read the one in force through [FrameTheme.colors]. */
@Immutable
class FramePalette internal constructor(
    /** True on a light canvas, for the few things that differ in kind and not only in colour. */
    val isLight: Boolean,
    /**
     * The one flat colour of the page: its background on a plain theme, and the tint of every glass surface. On a
     * gradient theme it stands in for [backdrop] wherever one colour is needed, and in power saving. A page paints
     * its background with `Modifier.frameCanvas()`, never with this colour.
     */
    val canvas: Color,
    /** The picture behind the pages of a gradient theme, or null on a theme with a flat [canvas]. */
    val backdrop: FrameBackdrop?,
    /**
     * Chips, fields, dropdowns and image placeholders. On a gradient theme it is a light wash that lets the
     * backdrop through: use [solidElevated] where the surface must hide what is under it.
     */
    val elevated: Color,
    /** Grouped cards, such as Settings. A wash on a gradient theme, as [elevated] is: see [solidCard]. */
    val card: Color,
    /** [elevated] as an opaque colour: the wash over [canvas] on a gradient theme, and [elevated] itself elsewhere. */
    val solidElevated: Color,
    /** [card] as an opaque colour, for a surface that must hide what is under it, such as a row lifted by a finger. */
    val solidCard: Color,
    /** Main text and icons on the canvas and on glass. */
    val content: Color,
    /** Secondary text on the canvas and on glass. */
    val secondaryContent: Color,
    /** The accent as text and lines, tuned to read on every surface of this theme. */
    val accent: Color,
    /** The accent as a fill: the primary pill, the tab pill and selected rows. */
    val accentFill: Color,
    /** Text and icons on [accentFill]. */
    val onAccent: Color,
    /** Secondary text on [accentFill]. */
    val onAccentSecondary: Color,
    /** The accent for marks drawn straight on art and over its dark scrims, in any theme. */
    val mediaAccent: Color,
    /** Text and icons on a [mediaAccent] fill. */
    val onMediaAccent: Color,
    /** Status colour for errors only. */
    val error: Color,
    /** Text and icons on an [error] fill. */
    val onError: Color,
    /** Status colour for warnings only. */
    val warning: Color,
    /** The faintest edge and divider. */
    val hairline: Color,
    /** The edge of outlined controls. */
    val outline: Color,
    /** A weaker [outline]. */
    val outlineVariant: Color,
    internal val rowFill: Color,
    internal val track: Color,
    internal val shimmer: Color,
    internal val scrim: Color,
    internal val tabPill: Color,
    internal val tabPillRim: Color,
    internal val onTabPill: Color,
    internal val pressInk: Color,
    internal val pressStrength: Float,
    /** The level of the glass tint, which is [canvas], for the contrast rule. */
    internal val glassLevel: Float,
    private val contentLimit: Float,
    private val dangerLimit: Float,
    private val secondaryLimit: Float,
    private val rowLimit: Float,
    /** The look this palette draws, to find the same theme with another accent. */
    internal val look: FrameLook,
    /** What a page background is made of while a theme change fades, bottom coat first. Null once it has settled. */
    private val fadingCoats: List<CanvasCoat>? = null,
) {
    /** What `Modifier.frameCanvas()` paints, bottom coat first. The bottom one is always painted whole. */
    internal val coats: List<CanvasCoat> = fadingCoats ?: listOf(CanvasCoat(canvas, backdrop, 1f))

    /** The backdrop level glass must hold for [text] to read: a ceiling on a dark theme, a floor on a light one. */
    internal fun glassLimit(text: GlassText): Float = when (text) {
        GlassText.Content -> contentLimit
        GlassText.Danger -> dangerLimit
        GlassText.Secondary -> secondaryLimit
        GlassText.Rows -> rowLimit
    }

    /** This palette on its way to [to], for the short fade of a theme change. Kind and limits are already [to]'s. */
    internal fun toward(to: FramePalette, fraction: Float): FramePalette = FramePalette(
        isLight = to.isLight,
        canvas = lerp(canvas, to.canvas, fraction),
        backdrop = to.backdrop,
        elevated = surfaceToward(elevated, solidElevated, to.elevated, to.solidElevated, to, fraction),
        card = surfaceToward(card, solidCard, to.card, to.solidCard, to, fraction),
        solidElevated = lerp(solidElevated, to.solidElevated, fraction),
        solidCard = lerp(solidCard, to.solidCard, fraction),
        content = lerp(content, to.content, fraction),
        secondaryContent = lerp(secondaryContent, to.secondaryContent, fraction),
        accent = lerp(accent, to.accent, fraction),
        accentFill = lerp(accentFill, to.accentFill, fraction),
        onAccent = lerp(onAccent, to.onAccent, fraction),
        onAccentSecondary = lerp(onAccentSecondary, to.onAccentSecondary, fraction),
        mediaAccent = lerp(mediaAccent, to.mediaAccent, fraction),
        onMediaAccent = lerp(onMediaAccent, to.onMediaAccent, fraction),
        error = lerp(error, to.error, fraction),
        onError = lerp(onError, to.onError, fraction),
        warning = lerp(warning, to.warning, fraction),
        hairline = lerp(hairline, to.hairline, fraction),
        outline = lerp(outline, to.outline, fraction),
        outlineVariant = lerp(outlineVariant, to.outlineVariant, fraction),
        rowFill = lerp(rowFill, to.rowFill, fraction),
        track = lerp(track, to.track, fraction),
        shimmer = lerp(shimmer, to.shimmer, fraction),
        scrim = lerp(scrim, to.scrim, fraction),
        tabPill = lerp(tabPill, to.tabPill, fraction),
        tabPillRim = lerp(tabPillRim, to.tabPillRim, fraction),
        onTabPill = lerp(onTabPill, to.onTabPill, fraction),
        pressInk = to.pressInk,
        pressStrength = lerp(pressStrength, to.pressStrength, fraction),
        glassLevel = to.glassLevel,
        contentLimit = to.contentLimit,
        dangerLimit = to.dangerLimit,
        secondaryLimit = to.secondaryLimit,
        rowLimit = to.rowLimit,
        look = to.look,
        // The new background comes in over the old one. A fade taken over half way keeps what it was made of, so
        // nothing jumps, and only the newest few coats are kept: a coat that deep under the others is not seen.
        fadingCoats = (coats + CanvasCoat(to.canvas, to.backdrop, fraction)).takeLast(MaxCoats),
    )

    // A surface on its way between an opaque colour and a wash, or between two washes. Blending the two stored
    // colours would pass through a half-opaque grey, a flash on every card. So the colour is the one that, at the
    // alpha of this frame, shows over the canvas of this frame what a plain blend of the two solid surfaces shows.
    private fun surfaceToward(from: Color, fromSolid: Color, to: Color, toSolid: Color, target: FramePalette, fraction: Float): Color {
        if (from.alpha >= 1f && to.alpha >= 1f) return lerp(from, to, fraction)
        // The two ends are the stored colours themselves: working a thin wash back out of what it shows rounds it.
        if (fraction <= 0f) return from
        if (fraction >= 1f) return to
        val alpha = lerp(from.alpha, to.alpha, fraction)
        val ground = lerp(canvas, target.canvas, fraction)
        val shown = lerp(fromSolid, toSolid, fraction)
        fun lift(shown: Float, ground: Float) = ((shown - ground * (1f - alpha)) / alpha).coerceIn(0f, 1f)
        return Color(lift(shown.red, ground.red), lift(shown.green, ground.green), lift(shown.blue, ground.blue), alpha)
    }

    private companion object {
        const val MaxCoats = 3
    }
}

/** Text and icons over art and its dark scrims, which keep their look in every theme. */
internal object MediaColors {
    val Content = Color.White
    val SecondaryContent = Color.White.copy(alpha = 0.70f)
}

/** The surfaces and text of one theme, before an accent is laid on it. */
internal class ThemeSpec(
    val isLight: Boolean,
    val canvas: Color,
    val elevated: Color,
    val card: Color,
    val content: Color,
    /** Rims, dividers, tracks and row fills are this colour at a low alpha. */
    val ink: Color,
    /** The accent this theme shows when the owner picked none. */
    val accent: AccentTones,
    /** The picture behind the pages, on a gradient theme. [elevated] and [card] are then washes over it. */
    val backdrop: FrameBackdrop? = null,
) {
    /**
     * What a page of this theme can have behind its content, as opaque colours: the canvas, and on a gradient
     * theme the parts of the backdrop that are hardest on text and on rims, its brightest and its darkest.
     * Contrast follows luminance, so what holds at both ends holds on everything between them.
     */
    val grounds: List<Color> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        // Worked out when a palette of this theme is first built, so a theme nobody picked costs the app nothing.
        if (backdrop == null) {
            listOf(canvas)
        } else {
            val byLuminance = backdrop.samples(GroundColumns, GroundRows).distinct().sortedBy { it.luminance() }
            (listOf(canvas) + byLuminance.take(GroundEnds) + byLuminance.takeLast(GroundEnds)).distinct()
        }
    }

    /** Every surface text can sit on: each of [grounds] bare, under the raised surface and under a card. */
    val surfaces: List<Color> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        grounds.flatMap { listOf(it, elevated.over(it), card.over(it)) }.distinct()
    }

    private companion object {
        const val GroundColumns = 13
        const val GroundRows = 25
        const val GroundEnds = 4
    }
}

/** This colour as it shows on the opaque [ground]: itself when it is opaque, which no blend may round. */
internal fun Color.over(ground: Color): Color = if (alpha >= 1f) this else compositeOver(ground)

/**
 * One accent: its tone for dark themes, which is also what marks on art take, and its tone for light themes.
 * [neutral] is the white of dark themes, which turns into the text colour on light ones. [brightFillOnLight] keeps
 * the dark tone as the fill on light themes, for a colour whose light-theme tone is too dull to be a pill.
 */
internal class AccentTones(
    val dark: Color,
    val light: Color,
    val neutral: Boolean = false,
    val brightFillOnLight: Boolean = false,
)

/**
 * Builds every palette.
 *
 * A ready theme is a [ThemeSpec] with fixed colours. A [CustomTheme] becomes a spec in [customSpec]. Either way
 * [build] then lays the accent on it and tunes the few values that depend on the surfaces, each with the same
 * small search: secondary text starts at 70% and grows stronger until it reads, an accent moves toward the text
 * colour until it reads, and a rim grows until it shows. On the plain dark and light themes every search stops
 * at its starting value, so those two looks are what they were before the other themes existed.
 * ThemeContrastTest holds all of it to the contrast rule.
 */
internal object FramePalettes {
    private val LightContent = Color(0xFF141414)
    private val LightError = Color(0xFFB3261E)
    private val LightWarning = Color(0xFF8A5300)
    private val DarkError = Color(0xFFFF6B5E)
    private val DarkWarning = Color(0xFFFFC14D)

    private const val SecondaryAlpha = 0.70f
    private const val SecondaryAlphaStep = 0.05f
    private const val ChipFill = 0.12f

    // The least a rim must stand out from the canvas to be seen at all, as a contrast ratio.
    private const val HairlineRatio = 1.1f
    private const val OutlineRatio = 1.7f
    private const val SoftOutlineRatio = 1.25f
    private const val RimStep = 0.01f
    private const val MaxRim = 0.6f

    // Above the glass under it on light, as the dark pill is below it on dark: both add contrast.
    private val LightTabPill = Color.White.copy(alpha = 0.64f)
    private val DarkTabPill = Color.Black.copy(alpha = 0.46f)

    // What a mark on art sits on: the poster scrim over mid-grey art.
    private val ArtScrim = Color.Black.copy(alpha = 0.6f).compositeOver(Color(127, 127, 127))

    private val Neutral = AccentTones(dark = Color.White, light = LightContent, neutral = true)

    // Each tone clears 4.5:1 as text on the three surfaces of the plain dark or light theme, and over a 12%
    // wash of itself on a chip. On the other themes build() moves a tone as far as that theme needs.
    private fun tones(accent: FrameAccent): AccentTones = when (accent) {
        FrameAccent.White -> Neutral
        FrameAccent.Blue -> AccentTones(Color(0xFF7AB8FF), Color(0xFF0A54C2))
        FrameAccent.Red -> AccentTones(Color(0xFFFF8A80), Color(0xFFAD2219))
        FrameAccent.Green -> AccentTones(Color(0xFF5FD38D), Color(0xFF0A6636))
        // Amber dark enough to read as text is brown as a fill, so its pills stay amber and carry dark text.
        FrameAccent.Amber -> AccentTones(Color(0xFFFFC14D), Color(0xFF754B00), brightFillOnLight = true)
        FrameAccent.Violet -> AccentTones(Color(0xFFBFA2FF), Color(0xFF6631C2))
        FrameAccent.Pink -> AccentTones(Color(0xFFFF8AD1), Color(0xFFA8185F))
        FrameAccent.Cyan -> AccentTones(Color(0xFF3CD3E0), Color(0xFF00626D))
    }

    private fun own(tone: Long) = Color(tone).let { AccentTones(it, it) }

    // A dark theme's raised surface sits 56.5% of the way from the canvas to its cards, as #1A1A1A does
    // between #0D0D0D and #242424. Chips and bars take the raised colour, which is the "card" of the storyboard.
    private fun spec(theme: FrameThemeId): ThemeSpec = when (theme) {
        FrameThemeId.Black -> dark(0xFF0D0D0D, 0xFF1A1A1A, 0xFF242424, Color.White, Neutral)
        FrameThemeId.PureBlack -> dark(0xFF000000, 0xFF121214, 0xFF202023, Color.White, Neutral)
        FrameThemeId.Midnight -> dark(0xFF131C28, 0xFF1F2B3B, 0xFF28374A, Color(0xFFEAF0F8), own(0xFF5AA9FF))
        FrameThemeId.Violet -> dark(0xFF16111F, 0xFF241B33, 0xFF2F2342, Color(0xFFF1ECFA), own(0xFFA98BFF))
        FrameThemeId.Forest -> dark(0xFF0E1714, 0xFF18261F, 0xFF203227, Color(0xFFE9F3EE), own(0xFF3DDC97))
        FrameThemeId.Coffee -> dark(0xFF18130F, 0xFF261E17, 0xFF31261D, Color(0xFFF5EEE6), own(0xFFFFB13B))
        FrameThemeId.Light -> ThemeSpec(
            isLight = true,
            canvas = Color(0xFFF5F4F1),
            elevated = Color(0xFFE9E7E1),
            card = Color.White,
            content = LightContent,
            ink = Color.Black,
            accent = Neutral,
        )
        FrameThemeId.Paper -> Color(0xFF2A2118).let { brownInk ->
            ThemeSpec(
                isLight = true,
                canvas = Color(0xFFF3EBDD),
                elevated = Color(0xFFE7DDCB),
                card = Color(0xFFFBF5EA),
                content = brownInk,
                ink = brownInk,
                accent = own(0xFF8A4B1F),
            )
        }
        // The gradient themes of the storyboard of 2026-12-05. Each keeps the hues of its sketch, and is darker
        // than the sketch by one factor for all of its colours: as drawn there, white text did not hold 4.5:1 on
        // the bright corner of any of them. Here the brightest point of each picture sits at CIE lightness 33,
        // where the text still reads on a card laid over it.
        FrameThemeId.Indigo -> gradient(
            canvas = 0xFF1F155B,
            accent = 0xFFB3A4FF,
            backdrop = backdrop(
                top = 0xFF332480,
                middleAt = 0.48f,
                bottom = 0xFF0F0A33,
                lean = WideLean,
                glow(0xFF561DFF, 0.75f, 0.88f, 0.06f, 0.70f, 0.45f),
                glow(0xFF0022DD, 0.55f, 0.00f, 0.62f, 0.75f, 0.50f),
            ),
        )
        FrameThemeId.Sunset -> gradient(
            canvas = 0xFF48173E,
            accent = 0xFFFFB877,
            backdrop = backdrop(
                top = 0xFF241245,
                middleAt = 0.46f,
                bottom = 0xFF5F271A,
                lean = NarrowLean,
                glow(0xFF9B4300, 0.60f, 0.90f, 0.96f, 0.70f, 0.40f),
                glow(0xFF2F00CC, 0.50f, 0.08f, 0.04f, 0.60f, 0.40f),
            ),
        )
        FrameThemeId.Ocean -> gradient(
            canvas = 0xFF091D4B,
            accent = 0xFF63E3E8,
            backdrop = backdrop(
                top = 0xFF083041,
                middleAt = 0.50f,
                bottom = 0xFF060A26,
                lean = WideLean,
                glow(0xFF12797B, 0.55f, 0.90f, 0.04f, 0.70f, 0.42f),
                glow(0xFF0026C5, 0.45f, 0.00f, 0.70f, 0.70f, 0.45f),
            ),
        )
        FrameThemeId.Emerald -> gradient(
            canvas = 0xFF07222A,
            accent = 0xFF74EBBD,
            backdrop = backdrop(
                top = 0xFF09362E,
                middleAt = 0.52f,
                bottom = 0xFF040E14,
                lean = WideLean,
                glow(0xFF127D59, 0.50f, 0.12f, 0.04f, 0.70f, 0.42f),
                glow(0xFF0C4B62, 0.45f, 1.00f, 0.75f, 0.70f, 0.45f),
            ),
        )
        FrameThemeId.Aurora -> gradient(
            canvas = 0xFF2B1655,
            accent = 0xFF9AF1D2,
            backdrop = backdrop(
                top = 0xFF142055,
                middleAt = 0.52f,
                bottom = 0xFF0B0920,
                lean = WideLean,
                glow(0xFF0DA36D, 0.42f, 0.08f, 0.06f, 0.60f, 0.36f),
                glow(0xFFCC0063, 0.38f, 0.96f, 0.52f, 0.70f, 0.42f),
            ),
        )
    }

    // A run at 165 degrees on a phone screen goes this share of its way across the page, and one at 170 the
    // narrower share: the two angles of the storyboard, said so that the picture is the same on any screen.
    private const val WideLean = 0.1175f
    private const val NarrowLean = 0.0805f

    // The storyboard draws a light as a CSS radial gradient that is clear from 70% of its radius on.
    private const val GlowReach = 0.7f

    // Cards and chips of a gradient theme are glass over the picture: a light wash, the card the stronger one.
    private val CardWash = Color.White.copy(alpha = 0.11f)
    private val RaisedWash = Color.White.copy(alpha = 0.08f)

    // A light as the storyboard writes it: its colour and strength, its centre, and its two CSS radii.
    private fun glow(color: Long, alpha: Float, x: Float, y: Float, width: Float, height: Float) = BackdropGlow(
        color = Color(color).copy(alpha = alpha),
        centerX = x,
        centerY = y,
        radiusX = width * GlowReach,
        radiusY = height * GlowReach,
    )

    // The middle colour of the run is the theme's canvas, so the flat colour of power saving, and the tint of the
    // glass, is the one the eye already takes the page to be.
    private fun backdrop(top: Long, middleAt: Float, bottom: Long, lean: Float, vararg glows: BackdropGlow) =
        { canvas: Color -> FrameBackdrop(Color(top), canvas, Color(bottom), middleAt, lean, glows.toList()) }

    private fun gradient(canvas: Long, accent: Long, backdrop: (Color) -> FrameBackdrop) = ThemeSpec(
        isLight = false,
        canvas = Color(canvas),
        elevated = RaisedWash,
        card = CardWash,
        content = Color.White,
        ink = Color.White,
        accent = own(accent),
        backdrop = backdrop(Color(canvas)),
    )

    private fun dark(canvas: Long, elevated: Long, card: Long, content: Color, accent: AccentTones) = ThemeSpec(
        isLight = false,
        canvas = Color(canvas),
        elevated = Color(elevated),
        card = Color(card),
        content = content,
        ink = content,
        accent = accent,
    )

    private val specs = FrameThemeId.entries.map(::spec)

    // ---------------------------------------------------------------------------------------- custom theme

    // The canvas runs from black to CIE lightness 36 over the dark shades, then from 58 to 97 over the light
    // ones. Between 36 and 58 neither white nor black text keeps 4.5:1 on a chip, so no shade lands there.
    private const val DarkCanvasMax = 36f
    private const val LightCanvasMin = 58f
    private const val LightCanvasMax = 97f

    // How far a surface may go before the text on it or a chip on it stops reading. A surface that would
    // pass its limit stops there, or goes to the other side of the canvas when that leaves it too close.
    private const val DarkCardMax = 46f
    private const val DarkElevatedMax = 41f
    private const val LightCardMin = 54f
    private const val LightElevatedMin = 56.5f
    private const val MinSeparation = 2.5f
    private const val LightElevatedDrop = 3f

    // The surface slider moves the cards from 10 below the canvas to 20 above it, and the raised surface
    // goes 55% as far.
    private const val SurfaceLow = -10f
    private const val SurfaceHigh = 20f
    private const val ElevatedShare = 0.55f

    private const val CanvasSaturation = 0.42f
    private const val DarkSurfaceSaturation = 0.36f
    private const val LightTextLightness = 95f
    private const val LightTextSaturation = 0.5f
    private const val DarkTextLightness = 12f
    private const val DarkTextSaturation = 0.6f

    // Tinted text is kept only where it has contrast to spare. Nearer the middle the text is pure white or black.
    private const val TintedTextRatio = 7f

    private const val HueGrid = 1f
    private const val UnitGrid = 200f

    /** The canvas lightness of a custom [shade]. */
    internal fun canvasLightness(shade: Float): Float {
        val s = shade.coerceIn(0f, 1f)
        return if (s <= CustomTheme.DarkShades) {
            DarkCanvasMax * s / CustomTheme.DarkShades
        } else {
            lerp(LightCanvasMin, LightCanvasMax, (s - CustomTheme.DarkShades) / (1f - CustomTheme.DarkShades))
        }
    }

    // A surface [delta] away from a dark canvas at [from]: it turns back at black, and at [ceiling] it stops, or
    // goes below the canvas when stopping would leave it too close to tell apart.
    private fun darkSurface(from: Float, delta: Float, ceiling: Float): Float {
        var target = from + delta
        if (target < 0f) target = from + abs(delta)
        if (target > ceiling) {
            val room = ceiling - from
            target = if (room >= max(MinSeparation, abs(delta) / 2f)) ceiling else max(0f, from - abs(delta))
        }
        return target
    }

    // The same on a light canvas, where white is the wall and [floor] the limit.
    private fun lightSurface(from: Float, delta: Float, floor: Float): Float {
        val target = min(100f, from + delta)
        return if (target < floor) min(100f, from + abs(delta)) else target
    }

    internal fun customSpec(custom: CustomTheme): ThemeSpec {
        val light = custom.isLight
        val base = canvasLightness(custom.shade)
        val offset = lerp(SurfaceLow, SurfaceHigh, custom.surface.coerceIn(0f, 1f))
        val canvas = ThemeMath.tone(custom.hue, CanvasSaturation, base)
        val card: Color
        val elevated: Color
        if (light) {
            card = ThemeMath.tone(custom.hue, CanvasSaturation, lightSurface(base, offset, LightCardMin))
            val drop = -max(LightElevatedDrop, ElevatedShare * abs(offset))
            elevated = ThemeMath.tone(custom.hue, CanvasSaturation, lightSurface(base, drop, LightElevatedMin))
        } else {
            val cardAt = darkSurface(base, offset, DarkCardMax)
            card = ThemeMath.tone(custom.hue, DarkSurfaceSaturation, cardAt)
            // The raised surface goes the way the cards went, which is not always the way the slider points: near
            // black a card can only go up. Chips and fields are drawn in the raised colour, so it never sits
            // level with the canvas.
            val lift = cardAt - base
            val share = ElevatedShare * lift
            val step = if (abs(share) >= MinSeparation) share else if (lift < 0f) -MinSeparation else MinSeparation
            elevated = ThemeMath.tone(custom.hue, DarkSurfaceSaturation, darkSurface(base, step, DarkElevatedMax))
        }
        val surfaces = listOf(canvas, elevated, card)
        val tinted = if (light) {
            ThemeMath.tone(custom.hue, DarkTextSaturation, DarkTextLightness)
        } else {
            ThemeMath.tone(custom.hue, LightTextSaturation, LightTextLightness)
        }
        val content = when {
            surfaces.all { GlassContrast.ratio(tinted, it) >= TintedTextRatio } -> tinted
            light -> Color.Black
            else -> Color.White
        }
        return ThemeSpec(
            isLight = light,
            canvas = canvas,
            elevated = elevated,
            card = card,
            content = content,
            ink = content,
            accent = tones(FrameAccent.Cyan),
        )
    }

    // ------------------------------------------------------------------------------------------- building

    private fun build(spec: ThemeSpec, accent: AccentTones, look: FrameLook): FramePalette {
        val light = spec.isLight
        // One canvas on a plain theme. On a gradient theme every search below holds on the whole picture.
        val grounds = spec.grounds
        val surfaces = spec.surfaces
        val content = spec.content
        val ink = spec.ink
        val rowFill = ink.copy(alpha = if (light) 0.05f else 0.06f)

        fun readsAsText(color: Color) = surfaces.all { GlassContrast.reads(color, it) }
        // Chips sit on the canvas and on raised surfaces, washed with their own colour.
        fun readsOnChips(color: Color) = grounds.flatMap { listOf(it, spec.elevated.over(it)) }.all {
            GlassContrast.reads(color, color.copy(alpha = ChipFill).compositeOver(it))
        }

        val wanted = when {
            accent.neutral -> if (light) content else accent.dark
            light -> accent.light
            else -> accent.dark
        }
        val tone = ThemeMath.fit(wanted, content) { readsAsText(it) && readsOnChips(it) }

        // Secondary text is 70% where that reads, and stronger where it would drop under the contrast rule: on a
        // surface, on a row of a sheet that has turned solid, or on a list row picked in selection mode, which is
        // the canvas under a wash of the accent.
        val sheetRows = grounds.map { rowFill.compositeOver(it) }
        val pickedRows = grounds.map { tone.copy(alpha = ChipFill).compositeOver(it) }
        var soft = SecondaryAlpha
        while (soft < 1f && !(surfaces + sheetRows + pickedRows).all { GlassContrast.reads(content.copy(alpha = soft), it) }) {
            soft += SecondaryAlphaStep
        }
        val secondary = content.copy(alpha = soft.coerceAtMost(1f))
        val mediaTone = ThemeMath.fit(accent.dark, Color.White) { GlassContrast.reads(it, ArtScrim) }
        // A pill is a shape, not text, so it keeps the colour as it was picked wherever that shape shows on every
        // surface. A colour too close to them takes the tone that reads.
        val showsAsFill = surfaces.all { GlassContrast.reads(wanted, it, GlassContrast.MinLargeRatio) }
        val fill = when {
            light && accent.brightFillOnLight -> mediaTone
            showsAsFill -> wanted
            else -> tone
        }
        val onFill = GlassContrast.readableOn(fill)
        val error = ThemeMath.fit(if (light) LightError else DarkError, content, holds = ::readsAsText)
        val warning = ThemeMath.fit(if (light) LightWarning else DarkWarning, content, holds = ::readsAsText)
        val contentLimit = GlassContrast.limit(content, spec.canvas, light)
        // The error colour is softer than the text, so a bar that carries it must hold the stricter of the two.
        val errorLimit = GlassContrast.limit(error, spec.canvas, light)

        return FramePalette(
            isLight = light,
            canvas = spec.canvas,
            backdrop = spec.backdrop,
            elevated = spec.elevated,
            card = spec.card,
            solidElevated = spec.elevated.over(spec.canvas),
            solidCard = spec.card.over(spec.canvas),
            content = content,
            secondaryContent = secondary,
            accent = tone,
            accentFill = fill,
            onAccent = onFill,
            onAccentSecondary = secondaryOn(fill, onFill),
            mediaAccent = mediaTone,
            onMediaAccent = GlassContrast.readableOn(mediaTone),
            error = error,
            onError = GlassContrast.readableOn(error),
            warning = warning,
            hairline = rim(ink, if (light) 0.07f else 0.08f, grounds, HairlineRatio),
            outline = rim(ink, 0.24f, grounds, OutlineRatio),
            outlineVariant = rim(ink, 0.12f, grounds, SoftOutlineRatio),
            rowFill = rowFill,
            track = rim(ink, 0.12f, grounds, SoftOutlineRatio),
            shimmer = if (light) Color.White.copy(alpha = 0.60f) else ink.copy(alpha = 0.07f),
            scrim = Color.Black.copy(alpha = if (light) 0.32f else 0.55f),
            tabPill = when {
                !accent.neutral -> fill
                light -> LightTabPill
                else -> DarkTabPill
            },
            tabPillRim = if (accent.neutral) ink.copy(alpha = 0.06f) else Color.Transparent,
            onTabPill = if (accent.neutral) content else onFill,
            pressInk = ink,
            pressStrength = if (light) 0.10f else 0.22f,
            glassLevel = GlassContrast.tintLevel(spec.canvas),
            contentLimit = contentLimit,
            dangerLimit = if (light) max(contentLimit, errorLimit) else min(contentLimit, errorLimit),
            secondaryLimit = GlassContrast.limit(secondary, spec.canvas, light),
            // On a gradient theme a chip or a card inside a sheet is a wash over the glass, stronger than a row,
            // so the sheet is held dense enough for the strongest of them.
            rowLimit = GlassContrast.limit(secondary, spec.canvas, light, if (spec.backdrop == null) rowFill else spec.card),
            look = look,
        )
    }

    // The ink at [alpha], or as much stronger as it takes to stand [ratio] apart from everything a page has behind it.
    private fun rim(ink: Color, alpha: Float, grounds: List<Color>, ratio: Float): Color {
        var a = alpha
        while (a < MaxRim && !grounds.all { GlassContrast.reads(ink.copy(alpha = a), it, ratio) }) a += RimStep
        return ink.copy(alpha = a)
    }

    // 70% where that reads, and stronger on tones where it would drop under the contrast rule.
    private fun secondaryOn(fill: Color, on: Color): Color {
        var alpha = SecondaryAlpha
        while (alpha < 1f && GlassContrast.ratio(on.copy(alpha = alpha).compositeOver(fill), fill) < GlassContrast.MinRatio) {
            alpha += SecondaryAlphaStep
        }
        return on.copy(alpha = alpha.coerceAtMost(1f))
    }

    // --------------------------------------------------------------------------------------------- lookup

    private const val MaxPassing = 160
    private const val Opaque = 0xFF000000.toInt()

    // The ready themes with the named accents are few and are kept for good, so each is one instance for the life
    // of the app. Custom themes and "any colour" accents are without number: dragging a slider makes one per step.
    private val kept = HashMap<FrameLook, FramePalette>()
    private val passing = HashMap<FrameLook, FramePalette>()

    /** The look of a plain `FrameTheme { }`, and of any read outside one. */
    val Default: FramePalette = of(FrameLook())

    // Two looks that draw the same thing become one key, so identity means equality for every ready theme.
    private fun key(look: FrameLook): FrameLook {
        val custom = look.custom?.let {
            CustomTheme(
                hue = (ThemeMath.wrapHue(it.hue) / HueGrid).roundToInt() * HueGrid,
                shade = shadeOnGrid(it.shade),
                surface = (it.surface.coerceIn(0f, 1f) * UnitGrid).roundToInt() / UnitGrid,
            )
        }
        val theme = if (custom == null) look.theme else FrameThemeId.Black
        val argb = look.accentArgb?.or(Opaque)
        val ownIsNeutral = custom == null && specs[theme.ordinal].accent.neutral
        val accent = when {
            argb != null -> null
            look.accent == null && ownIsNeutral -> FrameAccent.White
            else -> look.accent
        }
        return FrameLook(theme = theme, custom = custom, followSystem = false, accent = accent, accentArgb = argb)
    }

    // Rounding never carries a shade across the step between dark and light canvases, so the palette is always
    // the kind that CustomTheme.isLight says.
    private fun shadeOnGrid(shade: Float): Float {
        val raw = shade.coerceIn(0f, 1f)
        val rounded = (raw * UnitGrid).roundToInt() / UnitGrid
        return if (raw > CustomTheme.DarkShades && rounded <= CustomTheme.DarkShades) {
            CustomTheme.DarkShades + 1f / UnitGrid
        } else {
            rounded
        }
    }

    /**
     * The palette of [look], taken as it stands: resolve [FrameLook.followSystem] with [FrameLook.shownWhen]
     * first. The same look always gives the same palette, and a ready theme the same instance.
     */
    fun of(look: FrameLook): FramePalette {
        val key = key(look)
        val cache = if (key.custom == null && key.accentArgb == null) kept else passing
        synchronized(this) { cache[key]?.let { return it } }
        // Built outside the lock. A preview works its palette out on another thread while a slider is dragged, and
        // that must never hold up the palette the screen itself asks for.
        val spec = key.custom?.let(::customSpec) ?: specs[key.theme.ordinal]
        val accent = when {
            key.accentArgb != null -> Color(key.accentArgb).let { AccentTones(it, it) }
            key.accent != null -> tones(key.accent)
            else -> spec.accent
        }
        val built = build(spec, accent, key)
        synchronized(this) {
            // Two threads may have built the same look. The first one stored stays the one instance of it.
            cache[key]?.let { return it }
            if (cache === passing && cache.size >= MaxPassing) cache.clear()
            cache[key] = built
            return built
        }
    }

    /** A ready theme with one of the accents, or with its own when [accent] is null. */
    fun of(theme: FrameThemeId, accent: FrameAccent? = null): FramePalette =
        of(FrameLook(theme = theme, accent = accent))

    /** The theme of [palette] with another accent: one of the eight, any colour, or its own when both are null. */
    fun withAccent(palette: FramePalette, accent: FrameAccent?, accentArgb: Int? = null): FramePalette =
        of(palette.look.copy(accent = accent, accentArgb = accentArgb))
}
