package com.frameglass.data.logic

import com.frameglass.data.api.PlayRef
import com.frameglass.data.api.PlaylistCard
import com.frameglass.data.api.PlaylistEntry
import com.frameglass.data.api.PlaylistRules
import com.frameglass.data.api.PlaylistSource
import com.frameglass.data.api.PlaylistView
import com.frameglass.data.api.QueueItem
import com.frameglass.data.db.MediaFile
import com.frameglass.data.db.Playlist
import com.frameglass.data.db.PlaylistItem

/*
 * Playlists (owner request of 2026-11-29) as pure builders over the snapshot: which files a pick stands for, and
 * how a stored list reads on screen. Nothing here touches the database, so all of it is tested on plain rows.
 */

/** Turns what the owner picked into video files, in the order a playlist or a queue plays them. */
internal object PlaylistSources {
    /**
     * Folder by folder, then name by name, each in natural order, so "2" comes before "10" at every level. The
     * videos directly in a folder play before those of the folders inside it.
     */
    private val BY_PATH = Comparator<MediaFile> { a, b ->
        val left = a.relPath.split('/')
        val right = b.relPath.split('/')
        for (i in 0 until minOf(left.size, right.size) - 1) {
            val cmp = NaturalOrder.compare(left[i], right[i])
            if (cmp != 0) return@Comparator cmp
        }
        if (left.size != right.size) left.size.compareTo(right.size) else NaturalOrder.compare(left.last(), right.last())
    }

    /**
     * The files [sources] stand for, in order, each once, and only what is on storage now. A film is its best
     * version. A series or an anime is every episode on storage in episode order, extras left out. A folder is its
     * videos in name order.
     */
    fun files(sources: List<PlaylistSource>, s: Snapshot): List<MediaFile> =
        sources.flatMap { of(it, s) }.distinctBy { it.fileId }

    private fun of(source: PlaylistSource, s: Snapshot): List<MediaFile> = when (source) {
        is PlaylistSource.Title -> s.infos[source.titleId]?.playables.orEmpty().filter { it.available }.map { it.best }
        is PlaylistSource.Playable -> listOfNotNull(s.playablesByKey[source.playableKey]?.takeIf { it.available }?.best)
        is PlaylistSource.File -> listOfNotNull(s.liveByRow[source.fileRowId])
        is PlaylistSource.Folder -> folder(source.path, source.direct, s)
    }

    private fun folder(path: String, direct: Boolean, s: Snapshot): List<MediaFile> {
        val (volume, rel) = FolderBuilder.locate(path.trimEnd('/'), s) ?: return emptyList()
        val prefix = if (rel.isEmpty()) "" else "$rel/"
        return s.visibleFiles
            .filter { it.available && it.volumeUuid == volume.uuid && it.relPath.startsWith(prefix) }
            .filter { !direct || '/' !in it.relPath.substring(prefix.length) }
            .sortedWith(BY_PATH)
    }
}

/** How a playlist and its videos read on screen. */
internal object PlaylistViews {
    private class Facts(
        val name: String,
        val detail: String?,
        val image: String?,
        /** The episode's own still or frame, which gives the story away until it is started. */
        val ownImage: String?,
        /** What a card of Library would show for it, for the cover of the playlist. */
        val cover: String?,
        val durationMs: Long,
        val progress: Float?,
        val watched: Boolean,
    )

    private fun facts(f: MediaFile, s: Snapshot, labels: Labels): Facts {
        val info = f.titleId?.let { s.infos[it] }
        val p = playableOf(f, s)
        val state = p?.watch ?: s.watch[f.playableKey].takeIf { p == null }
        val episodic = info != null && !info.isMovie && !info.isClip
        val own = if (episodic) p?.episode?.stillPath ?: f.framePath else null
        return Facts(
            name = info?.title?.name ?: ParsePaths.baseName(f.relPath),
            detail = when {
                info == null -> null
                // An extra of the title, and an episode with no number, are told apart by the file's own name.
                p == null -> CleanName.of(f.relPath, f.releaseTags)
                !episodic -> null
                p.numbered -> labels.withTitle(labels.episode(p.season, p.number), p.episode?.name)
                else -> CleanName.of(f.relPath, f.releaseTags)
            },
            image = when {
                info == null -> f.framePath
                episodic -> own ?: info.title.backdropPath ?: info.cover
                info.isClip -> f.framePath ?: info.cover
                else -> info.title.backdropPath ?: info.cover ?: f.framePath
            },
            ownImage = own,
            cover = info?.cover ?: f.framePath,
            durationMs = durationOf(f, p),
            progress = p?.partial,
            watched = state?.watched == true,
        )
    }

    private fun playableOf(f: MediaFile, s: Snapshot): Playable? =
        s.playablesByKey[f.playableKey]?.takeIf { playable -> playable.files.any { it.rowId == f.rowId } }

    /** The file's own length, or what its episode is known to run when the file was never probed. */
    private fun durationOf(f: MediaFile, p: Playable?): Long = f.durationMs.takeIf { it > 0 } ?: p?.durationMs ?: 0

    /** The file an item plays now: the copy on storage with the best picture, or any copy the library still knows. */
    private fun fileOf(item: PlaylistItem, byId: Map<String, List<MediaFile>>): MediaFile? =
        byId[item.fileId]?.let(Versions::pick)

    private fun entry(item: PlaylistItem, f: MediaFile?, s: Snapshot, labels: Labels): PlaylistEntry {
        // The library has forgotten the file, as after a delete: the row keeps the name it was added under.
        if (f == null) {
            return PlaylistEntry(
                itemId = item.id, name = item.name, detail = null, imagePath = null, hideImage = false,
                durationMs = item.durationMs, progress = null, watched = false, available = false, play = null,
            )
        }
        val facts = facts(f, s, labels)
        return PlaylistEntry(
            itemId = item.id,
            name = facts.name,
            detail = facts.detail,
            imagePath = facts.image,
            hideImage = SpoilerRule.hide(s.settings.hideUnseenStills, facts.ownImage, facts.watched, facts.progress),
            durationMs = facts.durationMs,
            progress = facts.progress,
            watched = facts.watched,
            available = f.available,
            play = if (f.available) PlayRef(fileRowId = f.rowId) else null,
        )
    }

    private fun byFileId(s: Snapshot): Map<String, List<MediaFile>> = s.files.groupBy { it.fileId }

    fun view(playlist: Playlist, items: List<PlaylistItem>, s: Snapshot, labels: Labels): PlaylistView {
        val byId = byFileId(s)
        return PlaylistView(playlist.id, playlist.name, items.map { entry(it, fileOf(it, byId), s, labels) })
    }

    /** Every playlist as a card, in the order of [playlists]. */
    fun cards(playlists: List<Playlist>, items: List<PlaylistItem>, s: Snapshot, labels: Labels): List<PlaylistCard> {
        val byId = byFileId(s)
        val byList = items.groupBy { it.playlistId }
        return playlists.map { playlist ->
            val files = byList[playlist.id].orEmpty().map { fileOf(it, byId) }
            val live = files.filterNotNull().filter { it.available }
            PlaylistCard(
                id = playlist.id,
                name = playlist.name,
                count = files.size,
                durationMs = live.sumOf { durationOf(it, playableOf(it, s)) },
                covers = PlaylistRules.covers(files.take(COVER_POOL).map { f -> f?.let { facts(it, s, labels).cover } }),
                playable = live.isNotEmpty(),
            )
        }
    }

    /** The name an item is stored under, for the day the library no longer knows its file. */
    fun storedName(f: MediaFile, s: Snapshot, labels: Labels): String {
        val facts = facts(f, s, labels)
        return listOfNotNull(facts.name, facts.detail).joinToString(" • ")
    }

    fun storedDuration(f: MediaFile, s: Snapshot): Long = durationOf(f, playableOf(f, s))

    /** [files] as a queue, in order. */
    fun queue(files: List<MediaFile>, s: Snapshot, labels: Labels): List<QueueItem> = files.map { f ->
        val facts = facts(f, s, labels)
        QueueItem(PlayRef(fileRowId = f.rowId), facts.name, facts.detail, available = f.available)
    }

    /** How far into a list the cover looks for [PlaylistRules.COVERS] different pictures. */
    private const val COVER_POOL = 24
}
