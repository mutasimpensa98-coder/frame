package com.frameglass.data.api

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.random.Random

/*
 * Playlists, shuffle and repeat (owner request of 2026-11-29): «قوائم التشغيل والتشغيل العشوائي والتكرار».
 * A playlist is a named list of videos the owner makes: films, episodes and plain video files in the owner's order.
 * Playing one hands the player a queue, and the same queue serves "Play all" of a folder or of Library's list.
 *
 * A playlist item is kept by the identity of its file's content (MediaFile.fileId), so it survives a rename, a move
 * to another folder and a new match of its title. The lists live in two tables of their own, added by the step from
 * schema 7 to 8. They reach the screens through [FrameServices.playlists], as in ApiUpdates.kt, so FrameServices
 * and its fakes stay as they are.
 */

/** Off, the whole queue again from its start, or the one video again. */
enum class RepeatMode { OFF, ALL, ONE }

/** One video of a queue. [available] is false when its file is not on storage now: it shows dimmed and is skipped. */
data class QueueItem(
    val ref: PlayRef,
    val title: String,
    /** "S1 E2 • Name" for an episode, otherwise null. */
    val detail: String? = null,
    val available: Boolean = true,
)

/**
 * A queue as it plays. [items] stay in the order of the list they came from. [order] is the order of play, as
 * places in [items]: the list order, or the shuffled one. [position] is the place in [order] of the video playing.
 */
data class PlayQueue(
    val items: List<QueueItem>,
    val order: List<Int>,
    val position: Int,
    val shuffled: Boolean = false,
) {
    val size: Int get() = order.size

    /** The item at a place of the order of play, or null out of range. */
    fun at(place: Int): QueueItem? = order.getOrNull(place)?.let(items::getOrNull)

    val current: QueueItem get() = items[order[position]]
}

/**
 * The rules of a queue: the order of play, shuffle, next and previous, and skipping what is not on storage. Pure,
 * so they are tested without a phone. Randomness comes in as a parameter, so a test fixes it.
 */
object QueueRules {
    private fun playable(queue: PlayQueue, place: Int): Boolean = queue.at(place)?.available == true

    /**
     * A queue in list order that starts at [startIndex], or at the first video on storage after it when that one is
     * gone. Null when nothing in [items] is on storage.
     */
    fun start(items: List<QueueItem>, startIndex: Int = 0): PlayQueue? {
        if (items.none { it.available }) return null
        val queue = PlayQueue(items, items.indices.toList(), startIndex.coerceIn(0, items.lastIndex))
        if (playable(queue, queue.position)) return queue
        val place = after(queue, wrap = true) ?: return null
        return queue.copy(position = place)
    }

    /** "Shuffle": every video once in a random order, starting with the first of that order that is on storage. */
    fun startShuffled(items: List<QueueItem>, random: Random): PlayQueue? {
        if (items.none { it.available }) return null
        val queue = PlayQueue(items, items.indices.shuffled(random), 0, shuffled = true)
        if (playable(queue, 0)) return queue
        val place = after(queue, wrap = false) ?: return null
        return queue.copy(position = place)
    }

    /**
     * Shuffle turned on while a video plays: that video stays and becomes the first of the new order, and the rest
     * follow in a random order that is fixed from here on, so nothing comes twice before the queue is through.
     */
    fun shuffled(queue: PlayQueue, random: Random): PlayQueue {
        val now = queue.order[queue.position]
        val rest = queue.items.indices.filter { it != now }.shuffled(random)
        return queue.copy(order = listOf(now) + rest, position = 0, shuffled = true)
    }

    /** Shuffle turned off: the list order again, going on from the video that plays. */
    fun unshuffled(queue: PlayQueue): PlayQueue =
        queue.copy(order = queue.items.indices.toList(), position = queue.order[queue.position], shuffled = false)

    /**
     * The place that plays after the current one: the next video on storage. With [wrap], which is repeat all, the
     * search goes on from the start of the order, and comes back to the current video when it is the only one left.
     * Null at the end of the queue.
     */
    fun after(queue: PlayQueue, wrap: Boolean): Int? {
        (queue.position + 1 until queue.size).firstOrNull { playable(queue, it) }?.let { return it }
        if (!wrap) return null
        return (0..queue.position).firstOrNull { playable(queue, it) }
    }

    /** The place before the current one, by the same rules as [after], backwards. */
    fun before(queue: PlayQueue, wrap: Boolean): Int? {
        (queue.position - 1 downTo 0).firstOrNull { playable(queue, it) }?.let { return it }
        if (!wrap) return null
        return (queue.size - 1 downTo queue.position).firstOrNull { playable(queue, it) }
    }

    /** What the next-video card names, or null when nothing follows. */
    fun nextItem(queue: PlayQueue, repeat: RepeatMode): QueueItem? =
        after(queue, wrap = repeat == RepeatMode.ALL)?.let(queue::at)

    /** The queue moved to [place]. A place out of range, or one whose file is gone, changes nothing. */
    fun movedTo(queue: PlayQueue, place: Int): PlayQueue =
        if (playable(queue, place)) queue.copy(position = place) else queue

    /** The video at [place] turned out to be gone when it was opened, so the queue skips it from now on. */
    fun markedGone(queue: PlayQueue, place: Int): PlayQueue {
        val index = queue.order.getOrNull(place) ?: return queue
        val items = queue.items.toMutableList()
        items[index] = items[index].copy(available = false)
        return queue.copy(items = items)
    }

    /** The place of [ref] in the order of play, or null when the queue does not hold it. */
    fun placeOf(queue: PlayQueue, ref: PlayRef): Int? =
        queue.order.indexOfFirst { queue.items[it].ref == ref }.takeIf { it >= 0 }

    /** The step of the repeat button. With no queue there is only the one video to repeat, so "all" is left out. */
    fun nextRepeat(mode: RepeatMode, hasQueue: Boolean): RepeatMode = when (mode) {
        RepeatMode.OFF -> if (hasQueue) RepeatMode.ALL else RepeatMode.ONE
        RepeatMode.ALL -> RepeatMode.ONE
        RepeatMode.ONE -> RepeatMode.OFF
    }

    /**
     * The places the "Up next" sheet lists for a long queue: a few before the video that plays and the stretch that
     * follows it, so the sheet opens at once however long the queue is.
     */
    fun window(size: Int, position: Int, before: Int = WINDOW_BEFORE, after: Int = WINDOW_AFTER): IntRange {
        if (size <= 0) return IntRange.EMPTY
        val first = (position - before).coerceAtLeast(0)
        val last = (position + after).coerceAtMost(size - 1)
        return first..last
    }

    const val WINDOW_BEFORE = 3
    const val WINDOW_AFTER = 40
}

/** One thing the owner adds to a playlist, or plays as a queue, before it is turned into its videos. */
sealed interface PlaylistSource {
    /** A film is its one video. A series or an anime is every episode on storage, in order. */
    data class Title(val titleId: Long) : PlaylistSource

    /** One episode or one film, by its playable key. */
    data class Playable(val playableKey: String) : PlaylistSource

    /** One video file, as a row of Folders. */
    data class File(val fileRowId: Long) : PlaylistSource

    /** The videos of a folder in name order. With [direct] only those directly in it, as a row of the flat list. */
    data class Folder(val path: String, val direct: Boolean = false) : PlaylistSource
}

/** A playlist as the Playlists page lists it. */
data class PlaylistCard(
    val id: Long,
    val name: String,
    /** Every video of the list, the ones whose file is gone among them. */
    val count: Int,
    /** The length of the videos that are on storage. */
    val durationMs: Long,
    /** Pictures of its first videos, at most [PlaylistRules.COVERS], for the cover. */
    val covers: List<String>,
    /** False when no video of it is on storage now, so there is nothing to play. */
    val playable: Boolean,
)

/** One video of a playlist. */
data class PlaylistEntry(
    val itemId: Long,
    val name: String,
    /** "S1 E2 • Name" for an episode, otherwise null. */
    val detail: String?,
    val imagePath: String?,
    /** The image is the episode's own picture and the episode is not started, so the screen blurs it. */
    val hideImage: Boolean,
    val durationMs: Long,
    /** 0 to 1 for a started video, null otherwise. */
    val progress: Float?,
    val watched: Boolean,
    /** False when its file is not on storage now: it shows dimmed, is skipped in playback, and stays in the list. */
    val available: Boolean,
    val play: PlayRef?,
)

data class PlaylistView(val id: Long, val name: String, val entries: List<PlaylistEntry>) {
    /** The length of the videos that are on storage. */
    val durationMs: Long get() = entries.filter { it.available }.sumOf { it.durationMs }

    /** The list as a queue, in its order. */
    fun queueItems(): List<QueueItem> = entries.map { entry ->
        QueueItem(entry.play ?: PlayRef(), entry.name, entry.detail, available = entry.available && entry.play != null)
    }
}

/** What an add did: how many videos joined the list, and how many of those asked for were in it already. */
data class PlaylistAdded(val added: Int, val already: Int)

/** The rules of a playlist's own list. Pure, so they are tested without a phone. */
object PlaylistRules {
    /** The longest name a playlist takes. */
    const val MAX_NAME = 60

    /** Pictures on a playlist's cover. */
    const val COVERS = 4

    private val SPACES = Regex("""\s+""")

    /** A name as it is stored: one line, trimmed, at most [MAX_NAME] long. Null when nothing is left to store. */
    fun name(text: String?): String? =
        text?.replace(SPACES, " ")?.trim()?.take(MAX_NAME)?.trim()?.takeIf { it.isNotEmpty() }

    /**
     * What an add really adds: the videos of [incoming] the list does not hold yet, each once, in the order they
     * came. A playlist holds a video once, so adding a series twice does not double it.
     */
    fun <T> added(existing: Collection<T>, incoming: List<T>): List<T> {
        val held = existing.toHashSet()
        return incoming.filter { held.add(it) }
    }

    /** The list after the video at [from] moved to [to]. Anything out of range changes nothing. */
    fun <T> moved(order: List<T>, from: Int, to: Int): List<T> = ListMoves.moved(order, from, to)

    /** The list without [item]. */
    fun <T> removed(order: List<T>, item: T): List<T> = order.filter { it != item }

    /**
     * The stored order after the owner arranged the videos in view as [shown]. A video the page does not show, such
     * as one that is in the private folder now, keeps the place it had, and the shown ones fill the other places in
     * their new order. A video [shown] names that [all] does not hold is ignored, and one it leaves out stays.
     */
    fun <T> arranged(all: List<T>, shown: List<T>): List<T> {
        val known = all.toHashSet()
        val wanted = shown.filter { it in known }.distinct()
        val moving = wanted.toHashSet()
        val next = wanted.iterator()
        return all.map { if (it in moving) next.next() else it }
    }

    /** The pictures of a cover: the first [COVERS] different ones the list has. */
    fun covers(images: List<String?>): List<String> = images.filterNotNull().distinct().take(COVERS)
}

/** The owner's playlists. Every change is saved at once and shows in [all] and [playlist]. */
interface Playlists {
    /** Every playlist, the one changed last first. */
    val all: Flow<List<PlaylistCard>>

    /** One playlist with its videos in order, or null once it is deleted. */
    fun playlist(id: Long): Flow<PlaylistView?>

    /** Makes an empty playlist and returns its id, or null when [name] is blank. */
    suspend fun create(name: String): Long?

    suspend fun rename(id: Long, name: String)

    /** Deletes the list. No video file is touched. */
    suspend fun delete(id: Long)

    /** Adds the videos of [sources] at the end, in order. A video the list already holds is not added again. */
    suspend fun add(id: Long, sources: List<PlaylistSource>): PlaylistAdded

    /** Takes one video out of the list. Its file is not touched. */
    suspend fun remove(id: Long, itemId: Long)

    /** Saves the owner's order: [itemIds] are the videos in view, as PlaylistEntry.itemId, in their new order. */
    suspend fun arrange(id: Long, itemIds: List<Long>)

    /** The videos of [sources] as a queue in order, for "Play all" of a folder or of Library's list. */
    suspend fun queue(sources: List<PlaylistSource>): List<QueueItem>

    /** For a build without playlists, and for fakes. */
    object None : Playlists {
        override val all: Flow<List<PlaylistCard>> = flowOf(emptyList())
        override fun playlist(id: Long): Flow<PlaylistView?> = flowOf(null)
        override suspend fun create(name: String): Long? = null
        override suspend fun rename(id: Long, name: String) = Unit
        override suspend fun delete(id: Long) = Unit
        override suspend fun add(id: Long, sources: List<PlaylistSource>) = PlaylistAdded(0, 0)
        override suspend fun remove(id: Long, itemId: Long) = Unit
        override suspend fun arrange(id: Long, itemIds: List<Long>) = Unit
        override suspend fun queue(sources: List<PlaylistSource>): List<QueueItem> = emptyList()
    }
}

/** Implemented by the object behind [FrameServices]. */
interface PlaylistsOwner {
    val playlists: Playlists
}

val FrameServices.playlists: Playlists get() = (this as? PlaylistsOwner)?.playlists ?: Playlists.None
