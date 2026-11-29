package com.frameglass.player.settings

import androidx.annotation.StringRes
import com.frameglass.glass.rememberEffectsLevel
import com.frameglass.glass.SegmentTickHaptic
import com.frameglass.glass.FrameShapes
import com.frameglass.glass.EffectsLevel
import com.frameglass.glass.ChipDragRules
import com.frameglass.data.api.withOrder
import com.frameglass.data.api.barOrder
import androidx.compose.ui.zIndex
import androidx.compose.ui.util.lerp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.material3.Icon
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.background
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameglass.data.api.BarSection
import com.frameglass.data.api.BarSections
import com.frameglass.data.api.visibleSections
import com.frameglass.data.api.withSections
import com.frameglass.glass.FrameColors
import com.frameglass.glass.FrameMotion
import com.frameglass.glass.FrameSizes
import com.frameglass.glass.FrameSpacing
import com.frameglass.glass.FrameType
import com.frameglass.glass.GlassTab
import com.frameglass.glass.LiquidTabBar
import com.frameglass.glass.TileHue
import com.frameglass.player.R
import com.frameglass.player.nav.TabRules
import com.frameglass.player.nav.icon
import com.frameglass.player.nav.label
import com.frameglass.player.ui.rememberUiModel
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

private val BarSection.hue: TileHue
    get() = when (this) {
        BarSection.HOME -> TileHue.Blue
        BarSection.FOLDERS -> TileHue.Amber
        BarSection.LIBRARY -> TileHue.Indigo
        BarSection.SEARCH -> TileHue.Teal
        BarSection.SETTINGS -> TileHue.Grey
    }

@get:StringRes
private val BarSection.hint: Int
    get() = when (this) {
        BarSection.HOME -> R.string.app_bar_home_hint
        BarSection.FOLDERS -> R.string.app_bar_folders_hint
        BarSection.LIBRARY -> R.string.app_bar_library_hint
        BarSection.SEARCH -> R.string.app_bar_search_hint
        BarSection.SETTINGS -> R.string.app_bar_settings_hint
    }

// The preview bar and its caption stand over the end of the list.
private val PreviewSpace = FrameSizes.TabBarShownClearance + FrameSpacing.S32

private val HandleSize = 48.dp
private const val LiftScale = 1.02f
private val LiftShadow = 8.dp

/**
 * The row being dragged in the list of sections. Places run down the list from the top of the card, in pixels.
 * Each row's place is worked out from the heights of the rows above it in the order of the drag, so a trade is
 * decided against the order as it is now, never against a layout a frame old.
 */
@Stable
private class RowDrag {
    /** The section being dragged, or null. */
    var key by mutableStateOf<BarSection?>(null)
        private set

    /** Its place in the order now. */
    var index by mutableIntStateOf(-1)

    /** Its place when it was lifted. */
    var from = -1
        private set

    /** Heights of the rows, and of the line between two rows. */
    val heights = mutableStateMapOf<BarSection, Int>()
    var divider by mutableIntStateOf(0)

    /** Where each row is laid out now, which follows a trade a frame later. */
    val placed = mutableStateMapOf<BarSection, Float>()

    private var origin by mutableFloatStateOf(0f)
    private var travel by mutableFloatStateOf(0f)

    /** The top of the row at [index] in [order]. */
    fun top(order: List<BarSection>, index: Int): Float =
        (0 until index).sumOf { (heights[order[it]] ?: 0) + divider }.toFloat()

    /** Where the lifted row is drawn: where it lay when lifted, plus how far the finger went since. */
    val drawnTop: Float get() = origin + travel

    /** How far that is from where the column laid it out. */
    val shift: Float get() = key?.let { placed[it] }?.let { drawnTop - it } ?: 0f

    fun lift(section: BarSection, order: List<BarSection>) {
        val at = order.indexOf(section)
        origin = top(order, at)
        travel = 0f
        index = at
        from = at
        key = section
    }

    fun move(by: Float) {
        travel += by
    }

    /** The place the lifted row should trade to now in [order], or -1. */
    fun target(order: List<BarSection>): Int {
        val me = key ?: return -1
        val size = (heights[me] ?: return -1).toFloat()
        fun middle(at: Int): Float? = order.getOrNull(at)?.let { top(order, at) + (heights[it] ?: 0) / 2f }
        return when (ChipDragRules.step(drawnTop, size, middle(index - 1), middle(index + 1))) {
            1 -> index + 1
            -1 -> index - 1
            else -> -1
        }
    }

    fun drop() {
        key = null
        index = -1
        travel = 0f
    }
}

/**
 * Slides a row from where it was laid out last to where it is now, so the rows make way for a dragged one instead
 * of jumping. [still] turns it off, for the row under the finger, which is placed by the finger.
 */
@Composable
private fun Modifier.slidesWhenMoved(section: BarSection, drag: RowDrag, still: Boolean, reduced: Boolean): Modifier {
    val slide = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var last by remember { mutableFloatStateOf(Float.NaN) }
    val holdStill by rememberUpdatedState(still || reduced)
    return this
        .onPlaced { coordinates ->
            val top = coordinates.positionInParent().y
            drag.placed[section] = top
            val before = last
            last = top
            if (!before.isNaN() && before != top && !holdStill) {
                val from = slide.value + before - top
                // Undispatched, so the row starts its slide from where it was in the very frame it moved.
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    slide.snapTo(from)
                    slide.animateTo(0f, FrameMotion.defaultSpatial())
                }
            }
        }
        .graphicsLayer { translationY = if (holdStill) 0f else slide.value }
}

/**
 * «أقسام الشريط» (owner requests of 2026-11-22 and 2026-11-29): which of the main pages have a tab, and in what
 * order. A switch applies at once. The last page of videos that is on cannot be turned off, and its row says so.
 * A row is dragged by the handle at its end to another place: the others make way, and the order is saved when the
 * finger lets go. A section that is off keeps its place, so it comes back there. The bar at the bottom is the real
 * one, fed with the choice as it stands and with the order of a drag while it lasts, so its new width, its tabs
 * and their order are seen before leaving the page; a tap or a drag on it moves only its own pill.
 */
@Composable
internal fun BarSectionsScreen() {
    val model = rememberUiModel()
    val settings by model.settings.collectAsStateWithLifecycle()
    val enabled = settings?.visibleSections() ?: BarSections.Default
    val saved = settings?.barOrder() ?: BarSections.DefaultOrder
    var tried by remember { mutableStateOf<BarSection?>(null) }
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val reduced = rememberEffectsLevel() == EffectsLevel.Degraded
    val drag = remember { RowDrag() }
    // The order of a drag, from the lift until the saved order catches up with the drop.
    var dragged by remember { mutableStateOf<List<BarSection>?>(null) }
    val order = dragged ?: saved
    val latestSaved by rememberUpdatedState(saved)
    // The row that was just dropped glides from under the finger to its place.
    var settling by remember { mutableStateOf<BarSection?>(null) }
    val settle = remember { Animatable(0f) }
    val shown = order.filter { it in enabled }
    val pillOn = TabRules.shown(tried, shown)

    // A saved order ends the drop's own order: it is that order saved, or something newer.
    LaunchedEffect(saved) {
        if (drag.key == null) dragged = null
    }

    fun save(next: List<BarSection>) {
        model.updateSettings { it.withOrder(next) }
    }

    fun lift(section: BarSection) {
        if (drag.key != null) return
        val now = latestSaved
        dragged = now
        drag.lift(section, now)
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun follow(by: Float) {
        val now = dragged ?: return
        drag.move(by)
        val to = drag.target(now)
        if (to >= 0) {
            dragged = BarSections.moved(now, drag.index, to)
            drag.index = to
            haptics.performHapticFeedback(SegmentTickHaptic)
        }
    }

    fun drop() {
        val section = drag.key ?: return
        val from = drag.from
        val to = drag.index
        val shift = drag.shift
        val next = dragged
        drag.drop()
        settling = section
        scope.launch {
            settle.snapTo(shift)
            settle.animateTo(0f, if (reduced) FrameMotion.effects() else FrameMotion.defaultSpatial())
            if (settling == section) settling = null
        }
        // Saved only when it moved, and only an order made from what is saved now.
        if (from != to && next != null && next == BarSections.moved(latestSaved, from, to)) save(next) else dragged = null
    }

    val dragLabel = stringResource(R.string.app_bar_drag)
    val upLabel = stringResource(R.string.app_bar_move_up)
    val downLabel = stringResource(R.string.app_bar_move_down)

    Box(Modifier.fillMaxSize()) {
        SettingsPage(stringResource(R.string.app_settings_bar)) {
            item(key = "sections") {
                SettingsSection(stringResource(R.string.app_bar_sections)) {
                    order.forEachIndexed { index, section ->
                        // The lines stay where they are and the rows slide over them.
                        if (index > 0) Box(Modifier.onSizeChanged { drag.divider = it.height }) { SettingsDivider(LinkDividerInset) }
                        key(section) {
                            val lifted = section == drag.key
                            val landing = section == settling
                            val rise by animateFloatAsState(
                                targetValue = if (lifted) 1f else 0f,
                                animationSpec = if (reduced) FrameMotion.effects() else FrameMotion.fastSpatial(),
                                label = "rowLift",
                            )
                            val raised = lifted || landing || rise > 0f
                            val on = section in enabled
                            val held = on && !BarSections.canTurnOff(section, enabled)
                            SettingsSwitchLink(
                                icon = section.icon,
                                hue = section.hue,
                                title = stringResource(section.label),
                                description = stringResource(if (held) R.string.app_bar_last else section.hint),
                                checked = on,
                                enabled = !held,
                                // Worked out from what is stored at that moment, so two quick taps cannot empty the bar.
                                onChange = { want ->
                                    model.updateSettings {
                                        it.withSections(BarSections.toggle(it.visibleSections(), section, want, it.barOrder()))
                                    }
                                },
                                modifier = Modifier
                                    .zIndex(if (raised) 1f else 0f)
                                    .onSizeChanged { drag.heights[section] = it.height }
                                    .slidesWhenMoved(section, drag, still = lifted || landing, reduced = reduced)
                                    .graphicsLayer {
                                        translationY = when {
                                            lifted -> drag.shift
                                            landing -> settle.value
                                            else -> translationY
                                        }
                                        val scale = lerp(1f, LiftScale, rise.coerceIn(0f, 1f))
                                        scaleX = scale
                                        scaleY = scale
                                        shadowElevation = LiftShadow.toPx() * rise.coerceIn(0f, 1f)
                                        shape = FrameShapes.Card
                                        clip = false
                                    }
                                    .background(if (raised) FrameColors.Card else androidx.compose.ui.graphics.Color.Transparent, FrameShapes.Card)
                                    // A drag is no use to a screen reader, so the row offers a move of one place either way.
                                    .semantics {
                                        customActions = listOfNotNull(
                                            CustomAccessibilityAction(upLabel) {
                                                save(BarSections.moved(latestSaved, index, index - 1))
                                                true
                                            }.takeIf { index > 0 },
                                            CustomAccessibilityAction(downLabel) {
                                                save(BarSections.moved(latestSaved, index, index + 1))
                                                true
                                            }.takeIf { index < order.lastIndex },
                                        )
                                    },
                                trailing = {
                                    Box(
                                        modifier = Modifier
                                            .size(HandleSize)
                                            .pointerInput(section) {
                                                detectDragGestures(
                                                    onDragStart = { lift(section) },
                                                    onDragEnd = { drop() },
                                                    onDragCancel = { drop() },
                                                    onDrag = { change, amount ->
                                                        change.consume()
                                                        follow(amount.y)
                                                    },
                                                )
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DragHandle,
                                            contentDescription = dragLabel,
                                            tint = FrameColors.SecondaryText,
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
            }
            item(key = "note") {
                Text(
                    text = stringResource(R.string.app_bar_note),
                    style = FrameType.Label,
                    color = FrameColors.SecondaryText,
                    modifier = Modifier.padding(horizontal = FrameSpacing.S8, vertical = FrameSpacing.S8),
                )
            }
            item(key = "previewSpace") { Spacer(Modifier.height(PreviewSpace)) }
        }
        AnimatedVisibility(
            visible = shown.size > 1,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(FrameMotion.effects()),
            exit = fadeOut(FrameMotion.effects()),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(FrameSpacing.S8),
            ) {
                Text(
                    text = stringResource(R.string.app_bar_preview),
                    style = FrameType.Caption,
                    color = FrameColors.SecondaryText,
                )
                LiquidTabBar(
                    tabs = shown.map { GlassTab(stringResource(it.label), it.icon, key = it.id) },
                    selectedIndex = shown.indexOf(pillOn).coerceAtLeast(0),
                    onSelect = { index -> tried = shown.getOrNull(index) },
                )
            }
        }
    }
}
