package com.frameglass.player.playlists

import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.frameglass.glass.ChipDragRules

/*
 * Drag to reorder for a long list. ReorderList in settings measures every row of a short card that is all on
 * screen, which a playlist of hundreds of videos is not: its rows live in a LazyColumn, and only the ones in view
 * exist. So this is the drag of the Library chips (ReorderableFilterChips in :glass) turned on its side: the row
 * in the air is placed by the finger, trades places with a neighbour as it passes its middle, and the list scrolls
 * when the row is pushed past an edge.
 */

/** The row in the air over a LazyColumn. Positions run down the list from the start of its content. */
@Stable
internal class RowLift(private val list: LazyListState) {
    /** The key of the row being dragged, or null. Rows are keyed by their playlist item id. */
    var key by mutableStateOf<Long?>(null)
        private set

    /** Its place among the items of the list now, which the layout follows a frame later. */
    var index by mutableIntStateOf(-1)

    /** Its place when it was lifted. */
    var from = -1
        private set

    private var travel by mutableFloatStateOf(0f)
    private var origin by mutableIntStateOf(0)

    private val slot: LazyListItemInfo?
        get() = key?.let { lifted -> list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == lifted } }

    /** Where the row is drawn: where it lay when lifted, plus how far the finger went since. */
    private val drawnTop: Float get() = origin + travel

    /** How far that is from where the list laid the row out. The list may have scrolled or reordered meanwhile. */
    val shift: Float get() = slot?.let { drawnTop - it.offset } ?: 0f

    /** Lifts the row under [position], or returns false when the press landed on something that is not a row. */
    fun lift(position: Float): Boolean {
        val item = list.layoutInfo.visibleItemsInfo
            .firstOrNull { position >= it.offset && position <= it.offset + it.size } ?: return false
        val lifted = item.key as? Long ?: return false
        origin = item.offset
        travel = 0f
        index = item.index
        from = item.index
        key = lifted
        return true
    }

    fun move(by: Float) {
        travel += by
    }

    /** The place the row should trade to now, or -1. It waits while the list has not laid out the last trade. */
    fun target(): Int {
        val me = slot ?: return -1
        if (me.index != index) return -1
        // Only rows trade: the header above them has a key of another kind.
        val rows = list.layoutInfo.visibleItemsInfo.filter { it.key is Long }
        val before = rows.firstOrNull { it.index == me.index - 1 }?.let { it.offset + it.size / 2f }
        val after = rows.firstOrNull { it.index == me.index + 1 }?.let { it.offset + it.size / 2f }
        return when (ChipDragRules.step(drawnTop, me.size.toFloat(), before, after)) {
            1 -> me.index + 1
            -1 -> me.index - 1
            else -> -1
        }
    }

    /** How far the drawn row sticks out of the part of the list that shows between [top] and [bottom]. */
    fun overhang(top: Float, bottom: Float): Float {
        val me = slot ?: return 0f
        return ChipDragRules.overhang(drawnTop, me.size.toFloat(), top, bottom)
    }

    fun drop() {
        key = null
        index = -1
        travel = 0f
    }
}
