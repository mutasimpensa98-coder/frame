package com.frameglass.data.logic

import com.frameglass.data.api.AppSettings
import com.frameglass.data.api.MatchState
import com.frameglass.data.api.PlayRef
import com.frameglass.data.api.PlaylistSource
import com.frameglass.data.api.TitleKind
import com.frameglass.data.db.EpisodeLite
import com.frameglass.data.db.MediaFile
import com.frameglass.data.db.NameKinds
import com.frameglass.data.db.Playlist
import com.frameglass.data.db.PlaylistItem
import com.frameglass.data.db.TitleRow
import com.frameglass.data.db.Volume
import com.frameglass.data.db.WatchState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Playlists (owner request of 2026-11-29) over the snapshot, with invented names only. */
class PlaylistViewsTest {
    private val internal = "/storage/emulated/0"
    private val labels = object : Labels {
        override fun episode(season: Int, number: Int) = "S$season E$number"
        override fun withTitle(label: String, title: String?) = if (title == null) label else "$label • $title"
    }

    private fun title(id: Long, kind: TitleKind, name: String, state: MatchState = MatchState.AUTO, cover: String? = "cover$id") = TitleRow(
        id = id, kind = kind, name = name, year = 2020, coverPath = cover, framePath = null, backdropPath = null,
        logoPath = null, dominantColor = null, collectionId = null, matchState = state, sortKey = name, createdAt = 0,
    )

    private val film = title(1, TitleKind.MOVIE, "A Film")
    private val show = title(2, TitleKind.SERIES, "A Show")

    private fun filmFile(rowId: Long, height: Int = 1080, available: Boolean = true) =
        file(rowId, "t:1", titleId = 1, nameKind = NameKinds.MOVIE, relPath = "Movies/film$rowId.mkv", height = height, available = available)
            .copy(durationMs = 100 * 60_000L)

    private fun episode(rowId: Long, number: Int, available: Boolean = true, season: Int = 1, episodeId: Long? = null) = file(
        rowId, "t:2:s$season:e$number", season = season, episode = number, titleId = 2, available = available,
        relPath = "Shows/A Show/S0$season/e$number.mkv", episodeId = episodeId,
    )

    private fun snapshot(
        files: List<MediaFile>,
        titles: List<TitleRow> = listOf(film, show),
        episodes: List<EpisodeLite> = emptyList(),
        watch: List<WatchState> = emptyList(),
        settings: AppSettings = AppSettings(),
    ) = Snapshot(
        titleRows = titles,
        files = files,
        episodes = episodes,
        watch = watch.associateBy { it.playableKey },
        ratings = emptyList(),
        genreLinks = emptyList(),
        collections = emptyMap(),
        volumes = listOf(Volume("primary", "Internal", false, 0, internal)),
        roots = emptyList(),
        settings = settings,
        now = 0,
        mounted = setOf("primary"),
    )

    private fun rows(sources: List<PlaylistSource>, s: Snapshot): List<Long> = PlaylistSources.files(sources, s).map { it.rowId }

    @Test
    fun aSeriesAddsItsEpisodesOnStorageInEpisodeOrder() {
        val s = snapshot(
            listOf(episode(10, 3), episode(11, 1), episode(12, 2, available = false), episode(13, 1, season = 2), episode(14, 10)),
        )
        assertEquals(listOf(11L, 10L, 14L, 13L), rows(listOf(PlaylistSource.Title(2)), s))
    }

    @Test
    fun anExtraOfASeriesIsNotOneOfItsEpisodes() {
        val extra = file(20, "f:id20", titleId = 2, nameKind = NameKinds.EXTRA, relPath = "Shows/A Show/NCOP1.mkv")
        val s = snapshot(listOf(episode(10, 1), extra))
        assertEquals(listOf(10L), rows(listOf(PlaylistSource.Title(2)), s))
        // Picked by itself in Folders, the extra is a video like any other.
        assertEquals(listOf(20L), rows(listOf(PlaylistSource.File(20)), s))
    }

    @Test
    fun aFilmAddsItsBestVersionOnce() {
        val s = snapshot(listOf(filmFile(1, height = 720), filmFile(2, height = 2160), filmFile(3, height = 4320, available = false)))
        assertEquals(listOf(2L), rows(listOf(PlaylistSource.Title(1)), s))
        assertEquals(listOf(2L), rows(listOf(PlaylistSource.Playable("t:1"), PlaylistSource.Title(1)), s))
    }

    @Test
    fun picksComeInTheOrderTheyWereMadeAndNothingComesTwice() {
        val s = snapshot(listOf(filmFile(1), episode(10, 1), episode(11, 2)))
        val picked = listOf(
            PlaylistSource.Playable("t:2:s1:e2"), PlaylistSource.Title(1), PlaylistSource.Title(2), PlaylistSource.File(1),
        )
        assertEquals(listOf(11L, 1L, 10L), rows(picked, s))
    }

    @Test
    fun whatIsNotOnStorageIsNotAdded() {
        val s = snapshot(listOf(filmFile(1, available = false), episode(10, 1, available = false)))
        val picked = listOf(
            PlaylistSource.Title(1), PlaylistSource.Title(2), PlaylistSource.Playable("t:2:s1:e1"), PlaylistSource.File(10),
            PlaylistSource.Title(99), PlaylistSource.Folder("$internal/Movies"),
        )
        assertEquals(emptyList<Long>(), rows(picked, s))
    }

    private fun clip(rowId: Long, rel: String) =
        file(rowId, "t:1", titleId = 1, nameKind = NameKinds.MOVIE, relPath = rel)

    @Test
    fun aFolderOfTheTreeAddsEverythingUnderItInNameOrder() {
        val s = snapshot(
            listOf(
                clip(1, "Clips/10.mp4"), clip(2, "Clips/2.mp4"), clip(3, "Clips/Trip 10/b.mp4"), clip(4, "Clips/Trip 2/a.mp4"),
                clip(5, "Clips2/x.mp4"), clip(6, "Other/y.mp4"),
            ),
        )
        // Its own videos first, 2 before 10, then the folders inside it, "Trip 2" before "Trip 10".
        assertEquals(listOf(2L, 1L, 4L, 3L), rows(listOf(PlaylistSource.Folder("$internal/Clips")), s))
    }

    @Test
    fun aRowOfTheFlatListAddsOnlyTheVideosDirectlyInIt() {
        val s = snapshot(listOf(clip(1, "Clips/b.mp4"), clip(2, "Clips/a.mp4"), clip(3, "Clips/Trip/c.mp4")))
        assertEquals(listOf(2L, 1L), rows(listOf(PlaylistSource.Folder("$internal/Clips", direct = true)), s))
        assertEquals(emptyList<Long>(), rows(listOf(PlaylistSource.Folder("/somewhere/else")), s))
    }

    private fun item(id: Long, fileId: String, position: Int, name: String = "stored $id") =
        PlaylistItem(id = id, playlistId = 7, position = position, fileId = fileId, name = name, durationMs = 5_000, addedAt = 0)

    private val list = Playlist(id = 7, name = "Evening", createdAt = 0, updatedAt = 0)

    @Test
    fun aFilmAndAnEpisodeReadAsTheyDoInTheLibrary() {
        val named = EpisodeLite(id = 50, titleId = 2, season = 1, number = 1, name = "Pilot", stillPath = "still", runtime = 40, airDate = null, fetchedAt = 1)
        val s = snapshot(listOf(filmFile(1), episode(10, 1, episodeId = 50)), episodes = listOf(named))
        val view = PlaylistViews.view(list, listOf(item(1, "id1", 0), item(2, "id10", 1)), s, labels)
        val (movie, pilot) = view.entries
        assertEquals("A Film", movie.name)
        assertNull(movie.detail)
        assertEquals("cover1", movie.imagePath)
        assertEquals(PlayRef(fileRowId = 1), movie.play)
        assertEquals(100 * 60_000L, movie.durationMs)
        assertEquals("A Show", pilot.name)
        assertEquals("S1 E1 • Pilot", pilot.detail)
        assertEquals("still", pilot.imagePath)
        assertEquals(PlayRef(fileRowId = 10), pilot.play)
        assertEquals("Evening", view.name)
    }

    @Test
    fun anUnseenEpisodeKeepsItsPictureHiddenWhileTheSettingIsOn() {
        val named = EpisodeLite(id = 50, titleId = 2, season = 1, number = 1, name = null, stillPath = "still", runtime = null, airDate = null, fetchedAt = 1)
        val files = listOf(episode(10, 1, episodeId = 50))
        val items = listOf(item(1, "id10", 0))
        fun hidden(settings: AppSettings, watch: List<WatchState> = emptyList()) =
            PlaylistViews.view(list, items, snapshot(files, episodes = listOf(named), watch = watch, settings = settings), labels)
                .entries.single().hideImage
        assertTrue(hidden(AppSettings(hideUnseenStills = true)))
        assertFalse(hidden(AppSettings(hideUnseenStills = false)))
        assertFalse(hidden(AppSettings(hideUnseenStills = true), listOf(watch("t:2:s1:e1", position = 5_000))))
    }

    @Test
    fun aVideoWhoseFileIsGoneStaysInTheListDimmed() {
        val s = snapshot(listOf(filmFile(1, available = false), episode(10, 1)))
        val view = PlaylistViews.view(list, listOf(item(1, "id1", 0), item(2, "id10", 1), item(3, "forgotten", 2, "Old clip")), s, labels)
        assertEquals(3, view.entries.size)
        val (gone, here, forgotten) = view.entries
        // Still a row of the library: it keeps its name and picture, and has nothing to play.
        assertEquals("A Film", gone.name)
        assertFalse(gone.available)
        assertNull(gone.play)
        assertTrue(here.available)
        // The library no longer knows the file at all: the name it was added under is what is left.
        assertEquals("Old clip", forgotten.name)
        assertFalse(forgotten.available)
        assertNull(forgotten.play)
        assertEquals(5_000L, forgotten.durationMs)
        // Only what can play counts toward the length.
        assertEquals(here.durationMs, view.durationMs)
        assertEquals(listOf(false, true, false), view.queueItems().map { it.available })
    }

    @Test
    fun anItemFollowsItsFileThroughARenameAndANewMatch() {
        // The same content under another path, another row and another title: the item still finds it by its file id.
        val moved = file(99, "t:1", titleId = 1, nameKind = NameKinds.MOVIE, relPath = "Elsewhere/renamed.mkv").copy(fileId = "id10")
        val view = PlaylistViews.view(list, listOf(item(1, "id10", 0)), snapshot(listOf(moved)), labels)
        assertEquals("A Film", view.entries.single().name)
        assertEquals(PlayRef(fileRowId = 99), view.entries.single().play)
    }

    @Test
    fun ofTwoCopiesTheOneOnStoragePlays() {
        val copies = listOf(filmFile(1, height = 2160, available = false), filmFile(2, height = 720).copy(fileId = "id1"))
        val view = PlaylistViews.view(list, listOf(item(1, "id1", 0)), snapshot(copies), labels)
        assertEquals(PlayRef(fileRowId = 2), view.entries.single().play)
    }

    @Test
    fun aVideoWithNoTitleShowsItsFileName() {
        // Its title was hidden from the library, so there is no card to read a name from.
        val s = snapshot(listOf(clip(1, "Clips/holiday.mp4")), titles = listOf(show))
        val entry = PlaylistViews.view(list, listOf(item(1, "id1", 0)), s, labels).entries.single()
        assertEquals("holiday", entry.name)
        assertNull(entry.detail)
        assertTrue(entry.available)
    }

    @Test
    fun aCardCountsEveryVideoAndAddsUpWhatCanPlay() {
        val s = snapshot(listOf(filmFile(1), episode(10, 1), episode(11, 2, available = false)))
        val other = Playlist(id = 8, name = "Empty", createdAt = 0, updatedAt = 0)
        val items = listOf(item(1, "id1", 0), item(2, "id10", 1), item(3, "id11", 2), item(4, "forgotten", 3))
        val (evening, empty) = PlaylistViews.cards(listOf(list, other), items, s, labels)
        assertEquals(4, evening.count)
        assertEquals(100 * 60_000L + 1_000_000L, evening.durationMs)
        assertEquals(listOf("cover1", "cover2"), evening.covers)
        assertTrue(evening.playable)
        assertEquals(0, empty.count)
        assertFalse(empty.playable)
        assertEquals(emptyList<String>(), empty.covers)
    }

    @Test
    fun aQueueFromPicksNamesEachVideo() {
        val s = snapshot(listOf(filmFile(1), episode(10, 1)))
        val queue = PlaylistViews.queue(PlaylistSources.files(listOf(PlaylistSource.Title(2), PlaylistSource.Title(1)), s), s, labels)
        assertEquals(listOf(PlayRef(fileRowId = 10), PlayRef(fileRowId = 1)), queue.map { it.ref })
        assertEquals(listOf("A Show", "A Film"), queue.map { it.title })
        assertEquals(listOf("S1 E1", null), queue.map { it.detail })
        assertEquals("A Show • S1 E1", PlaylistViews.storedName(s.liveByRow.getValue(10), s, labels))
    }
}
