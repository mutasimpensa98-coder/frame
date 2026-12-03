package com.frameglass.player.playlists

import com.frameglass.data.api.PlayQueue
import com.frameglass.data.api.PlaylistSource
import com.frameglass.data.api.QueueItem
import com.frameglass.data.api.QueueRules
import com.frameglass.data.api.TitleCard
import kotlin.random.Random

/**
 * How the app starts a queue (owner request of 2026-11-29), free of any screen: "Play" and "Shuffle" of a
 * playlist, of a folder and of Library's list all go through here.
 */
internal object QueueStarts {
    /**
     * The queue for [items]: in their order from [startIndex], or shuffled. Null when nothing in them is on storage,
     * so there is nothing to open the player for.
     */
    fun of(items: List<QueueItem>, shuffle: Boolean, startIndex: Int = 0, random: Random = Random.Default): PlayQueue? =
        if (shuffle) QueueRules.startShuffled(items, random) else QueueRules.start(items, startIndex)

    /** Library's list as it is shown, for "Play all": every title with a file on storage, in the order of the list. */
    fun ofTitles(titles: List<TitleCard>): List<PlaylistSource> =
        titles.filter { !it.unavailable }.map { PlaylistSource.Title(it.id) }
}

/** The rows of a list that the owner can drag, by a handle at the end of each row. */
internal object RowDragRules {
    /**
     * True when a press at [fromEnd] pixels from the end edge of the list landed on the column of handles, which is
     * [zone] wide. Anywhere else the press is the list's own: a tap on a row, or a scroll.
     */
    fun onHandle(fromEnd: Float, zone: Float): Boolean = fromEnd in 0f..zone

    /**
     * The order to save when a drag ends, or null to save nothing: the row did not move, or the list changed under
     * the drag, as when a video was added meanwhile, and the stored list is then the one to show.
     */
    fun <T> toSave(saved: List<T>, dragged: List<T>?, from: Int, to: Int): List<T>? {
        if (dragged == null || from == to) return null
        if (from !in saved.indices || to !in saved.indices) return null
        val moved = saved.toMutableList().apply { add(to, removeAt(from)) }
        return dragged.takeIf { it == moved }
    }
}
