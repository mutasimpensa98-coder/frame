package com.frameglass.data.repo

import androidx.room.withTransaction
import com.frameglass.data.api.PlaylistAdded
import com.frameglass.data.api.PlaylistCard
import com.frameglass.data.api.PlaylistRules
import com.frameglass.data.api.PlaylistSource
import com.frameglass.data.api.PlaylistView
import com.frameglass.data.api.Playlists
import com.frameglass.data.api.QueueItem
import com.frameglass.data.db.FrameDb
import com.frameglass.data.db.Playlist
import com.frameglass.data.db.PlaylistItem
import com.frameglass.data.logic.Clock
import com.frameglass.data.logic.Labels
import com.frameglass.data.logic.PlaylistSources
import com.frameglass.data.logic.PlaylistViews
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * The owner's playlists over their two tables. What a list shows comes from the shared snapshot of the library, so
 * a rename, a new cover or a file that went away shows here as it does everywhere else. A change to a list itself
 * shows at once, because the tables are read on their own and not through the snapshot's wait.
 */
internal class PlaylistsImpl(
    private val db: FrameDb,
    private val snapshots: SnapshotSource,
    private val labels: Labels,
    private val clock: Clock,
) : Playlists {
    private val dao get() = db.playlists()

    private class Stored(val playlists: List<Playlist>, val items: List<PlaylistItem>)

    private val stored: Flow<Stored> = db.invalidationTracker.createFlow("Playlist", "PlaylistItem")
        .map { Stored(dao.playlists(), dao.allItems()) }
        .flowOn(Dispatchers.IO)

    override val all: Flow<List<PlaylistCard>> =
        combine(stored, snapshots.flow) { rows, s -> PlaylistViews.cards(rows.playlists, rows.items, s, labels) }
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)

    override fun playlist(id: Long): Flow<PlaylistView?> =
        combine(stored, snapshots.flow) { rows, s ->
            rows.playlists.firstOrNull { it.id == id }?.let { playlist ->
                PlaylistViews.view(playlist, rows.items.filter { it.playlistId == id }, s, labels)
            }
        }.distinctUntilChanged().flowOn(Dispatchers.Default)

    override suspend fun create(name: String): Long? = withContext(Dispatchers.IO) {
        val clean = PlaylistRules.name(name) ?: return@withContext null
        val now = clock.now()
        dao.insert(Playlist(name = clean, createdAt = now, updatedAt = now))
    }

    override suspend fun rename(id: Long, name: String) = withContext(Dispatchers.IO) {
        val clean = PlaylistRules.name(name) ?: return@withContext
        dao.rename(id, clean, clock.now())
    }

    override suspend fun delete(id: Long) = withContext(Dispatchers.IO) {
        db.withTransaction {
            dao.deleteItems(id)
            dao.delete(id)
        }
    }

    override suspend fun add(id: Long, sources: List<PlaylistSource>): PlaylistAdded = withContext(Dispatchers.IO) {
        // Straight from the database: a pick made a moment after a scan must find the files it names.
        val s = snapshots.fresh()
        val files = PlaylistSources.files(sources, s)
        val byId = files.associateBy { it.fileId }
        db.withTransaction {
            if (dao.playlist(id) == null) return@withTransaction PlaylistAdded(0, 0)
            val held = dao.items(id)
            val fresh = PlaylistRules.added(held.map { it.fileId }, files.map { it.fileId })
            val first = (held.maxOfOrNull { it.position } ?: -1) + 1
            val now = clock.now()
            dao.insertItems(
                fresh.mapIndexed { index, fileId ->
                    val file = byId.getValue(fileId)
                    PlaylistItem(
                        playlistId = id,
                        position = first + index,
                        fileId = fileId,
                        name = PlaylistViews.storedName(file, s, labels),
                        durationMs = PlaylistViews.storedDuration(file, s),
                        addedAt = now,
                    )
                },
            )
            if (fresh.isNotEmpty()) dao.touch(id, now)
            PlaylistAdded(added = fresh.size, already = files.size - fresh.size)
        }
    }

    override suspend fun remove(id: Long, itemId: Long) = withContext(Dispatchers.IO) {
        db.withTransaction {
            dao.deleteItem(id, itemId)
            // The places close up, so the next add goes right after the last video.
            val left = dao.items(id)
            number(left.map { it.id }, left)
            dao.touch(id, clock.now())
        }
    }

    override suspend fun arrange(id: Long, itemIds: List<Long>) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val held = dao.items(id)
            val order = PlaylistRules.arranged(held.map { it.id }, itemIds)
            if (order == held.map { it.id }) return@withTransaction
            number(order, held)
            dao.touch(id, clock.now())
        }
    }

    /** Writes the places of [order], from 0, for the rows whose place changed. */
    private suspend fun number(order: List<Long>, held: List<PlaylistItem>) {
        val before = held.associate { it.id to it.position }
        order.forEachIndexed { index, itemId -> if (before[itemId] != index) dao.setPosition(itemId, index) }
    }

    override suspend fun queue(sources: List<PlaylistSource>): List<QueueItem> = withContext(Dispatchers.IO) {
        val s = snapshots.fresh()
        PlaylistViews.queue(PlaylistSources.files(sources, s), s, labels)
    }
}
