package com.frameglass.player.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import com.frameglass.glass.ChipDragRules
import com.frameglass.glass.EffectsLevel
import com.frameglass.glass.FrameColors
import com.frameglass.glass.FrameMotion
import com.frameglass.glass.FrameShapes
import com.frameglass.glass.SegmentTickHaptic
import com.frameglass.glass.rememberEffectsLevel
import com.frameglass.player.R
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/*
 * A list of settings rows the owner puts in order by a handle at each row's end: the bar's sections and Home's
 * rows. Taken out of the Bar sections page as it was, so both pages move the same way.
 */

private val HandleSize = 48.dp
private const val LiftScale = 1.02f
private val LiftShadow = 8.dp

/** [order] after the item at [from] moved to [to]. Anything out of range changes nothing. */
internal fun <K> movedIn(order: List<K>, from: Int, to: Int): List<K> {
    if (from !in order.indices || to !in order.indices || from == to) return order
    return order.toMutableList().apply { add(to, removeAt(from)) }
}

/**
 * The row being dragged. Places run down the list from the top of the card, in pixels. Each row's place is worked
 * out from the heights of the rows above it in the order of the drag, so a trade is decided against the order as
 * it is now, never against a layout a frame old.
 */
@Stable
internal class RowDrag<K : Any> {
    /** The item being dragged, or null. */
    var key by mutableStateOf<K?>(null)
        private set

    /** Its place in the order now. */
    var index by mutableIntStateOf(-1)

    /** Its place when it was lifted. */
    var from = -1
        private set

    /** Heights of the rows, and of the line between two rows. */
    val heights = mutableStateMapOf<K, Int>()
    var divider by mutableIntStateOf(0)

    /** Where each row is laid out now, which follows a trade a frame later. */
    val placed = mutableStateMapOf<K, Float>()

    private var origin by mutableFloatStateOf(0f)
    private var travel by mutableFloatStateOf(0f)

    /** The top of the row at [index] in [order]. */
    fun top(order: List<K>, index: Int): Float =
        (0 until index).sumOf { (heights[order[it]] ?: 0) + divider }.toFloat()

    /** Where the lifted row is drawn: where it lay when lifted, plus how far the finger went since. */
    val drawnTop: Float get() = origin + travel

    /** How far that is from where the column laid it out. */
    val shift: Float get() = key?.let { placed[it] }?.let { drawnTop - it } ?: 0f

    fun lift(item: K, order: List<K>) {
        val at = order.indexOf(item)
        origin = top(order, at)
        travel = 0f
        index = at
        from = at
        key = item
    }

    fun move(by: Float) {
        travel += by
    }

    /** The place the lifted row should trade to now in [order], or -1. */
    fun target(order: List<K>): Int {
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

/** What a reorderable list holds between frames. One per list, from [rememberReorderState]. */
@Stable
internal class ReorderState<K : Any> {
    internal val drag = RowDrag<K>()

    /** The order of a drag, from the lift until the saved order catches up with the drop. */
    internal var dragged by mutableStateOf<List<K>?>(null)

    /** The row that was just dropped, gliding from under the finger to its place. */
    internal var settling by mutableStateOf<K?>(null)
    internal val settle = Animatable(0f)

    /** What the list shows now: the order of a drag while it lasts, otherwise [saved]. */
    fun order(saved: List<K>): List<K> = dragged ?: saved
}

@Composable
internal fun <K : Any> rememberReorderState(): ReorderState<K> = remember { ReorderState() }

/**
 * Slides a row from where it was laid out last to where it is now, so the rows make way for a dragged one instead
 * of jumping. [still] turns it off, for the row under the finger, which is placed by the finger.
 */
@Composable
private fun <K : Any> Modifier.slidesWhenMoved(item: K, drag: RowDrag<K>, still: Boolean, reduced: Boolean): Modifier {
    val slide = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var last by remember { mutableFloatStateOf(Float.NaN) }
    val holdStill by rememberUpdatedState(still || reduced)
    return this
        .onPlaced { coordinates ->
            val top = coordinates.positionInParent().y
            drag.placed[item] = top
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
 * The rows of [saved], each drawn by [row] with the modifier that lifts and moves it and the drag handle for its
 * end. A row is dragged by the handle to another place: the others make way, and [onSave] gets the new order when
 * the finger lets go, only when the row moved and only for an order made from what is saved at that moment. A
 * screen reader gets "Move up" and "Move down" on each row instead. Called inside the column of a settings card.
 */
@Composable
internal fun <K : Any> ReorderList(
    state: ReorderState<K>,
    saved: List<K>,
    onSave: (List<K>) -> Unit,
    row: @Composable (item: K, modifier: Modifier, handle: @Composable () -> Unit) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val reduced = rememberEffectsLevel() == EffectsLevel.Degraded
    val drag = state.drag
    val order = state.order(saved)
    val latestSaved by rememberUpdatedState(saved)
    val save by rememberUpdatedState(onSave)

    // A saved order ends the drop's own order: it is that order saved, or something newer. A row deleted while a
    // finger held its handle never reports the end of its drag, so the drag ends here, or no row could be lifted again.
    LaunchedEffect(saved) {
        val held = drag.key
        if (held != null && held !in saved) drag.drop()
        if (drag.key == null) state.dragged = null
    }

    fun lift(item: K) {
        if (drag.key != null) return
        val now = latestSaved
        state.dragged = now
        drag.lift(item, now)
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    fun follow(by: Float) {
        val now = state.dragged ?: return
        drag.move(by)
        val to = drag.target(now)
        if (to >= 0) {
            state.dragged = movedIn(now, drag.index, to)
            drag.index = to
            haptics.performHapticFeedback(SegmentTickHaptic)
        }
    }

    fun drop() {
        val item = drag.key ?: return
        val from = drag.from
        val to = drag.index
        val shift = drag.shift
        val next = state.dragged
        drag.drop()
        state.settling = item
        scope.launch {
            state.settle.snapTo(shift)
            state.settle.animateTo(0f, if (reduced) FrameMotion.effects() else FrameMotion.defaultSpatial())
            if (state.settling == item) state.settling = null
        }
        // Saved only when it moved, and only an order made from what is saved now.
        if (from != to && next != null && next == movedIn(latestSaved, from, to)) save(next) else state.dragged = null
    }

    val dragLabel = stringResource(R.string.app_bar_drag)
    val upLabel = stringResource(R.string.app_bar_move_up)
    val downLabel = stringResource(R.string.app_bar_move_down)

    order.forEachIndexed { index, item ->
        // The lines stay where they are and the rows slide over them.
        if (index > 0) Box(Modifier.onSizeChanged { drag.divider = it.height }) { SettingsDivider(LinkDividerInset) }
        key(item) {
            val lifted = item == drag.key
            val landing = item == state.settling
            val rise by animateFloatAsState(
                targetValue = if (lifted) 1f else 0f,
                animationSpec = if (reduced) FrameMotion.effects() else FrameMotion.fastSpatial(),
                label = "rowLift",
            )
            val raised = lifted || landing || rise > 0f
            val modifier = Modifier
                .zIndex(if (raised) 1f else 0f)
                .onSizeChanged { drag.heights[item] = it.height }
                .slidesWhenMoved(item, drag, still = lifted || landing, reduced = reduced)
                .graphicsLayer {
                    translationY = when {
                        lifted -> drag.shift
                        landing -> state.settle.value
                        else -> translationY
                    }
                    val scale = lerp(1f, LiftScale, rise.coerceIn(0f, 1f))
                    scaleX = scale
                    scaleY = scale
                    shadowElevation = LiftShadow.toPx() * rise.coerceIn(0f, 1f)
                    shape = FrameShapes.Card
                    clip = false
                }
                .background(if (raised) FrameColors.SolidCard else Color.Transparent, FrameShapes.Card)
                // A drag is no use to a screen reader, so the row offers a move of one place either way.
                .semantics {
                    customActions = listOfNotNull(
                        CustomAccessibilityAction(upLabel) {
                            save(movedIn(latestSaved, index, index - 1))
                            true
                        }.takeIf { index > 0 },
                        CustomAccessibilityAction(downLabel) {
                            save(movedIn(latestSaved, index, index + 1))
                            true
                        }.takeIf { index < order.lastIndex },
                    )
                }
            row(item, modifier) {
                Box(
                    modifier = Modifier
                        .size(HandleSize)
                        .pointerInput(item) {
                            detectDragGestures(
                                onDragStart = { lift(item) },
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
            }
        }
    }
}
