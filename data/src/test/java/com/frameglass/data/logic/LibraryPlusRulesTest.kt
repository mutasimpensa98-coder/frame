package com.frameglass.data.logic

import com.frameglass.data.api.AppSettings
import com.frameglass.data.api.FilterFacets
import com.frameglass.data.api.HomeRowKind
import com.frameglass.data.api.HomeRowSlot
import com.frameglass.data.api.HomeRows
import com.frameglass.data.api.LengthBand
import com.frameglass.data.api.LibraryFilter
import com.frameglass.data.api.LibrarySort
import com.frameglass.data.api.MatchState
import com.frameglass.data.api.MyRating
import com.frameglass.data.api.RatingSource
import com.frameglass.data.api.SavedRow
import com.frameglass.data.api.TitleFilters
import com.frameglass.data.api.TitleKind
import com.frameglass.data.api.WatchFilter
import com.frameglass.data.api.withHomeOrder
import com.frameglass.data.api.withHomeRow
import com.frameglass.data.api.withSavedRow
import com.frameglass.data.db.GenreLink
import com.frameglass.data.db.MediaFile
import com.frameglass.data.db.NameKinds
import com.frameglass.data.db.RatingRow
import com.frameglass.data.db.RootFolder
import com.frameglass.data.db.TitleRow
import com.frameglass.data.db.Volume
import com.frameglass.data.db.WatchState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

private val minute = TimeUnit.MINUTES.toMillis(1)

private val labels = object : Labels {
    override fun episode(season: Int, number: Int) = "S$season E$number"
    override fun withTitle(label: String, title: String?) = label
}

private fun facts(
    genres: List<String> = emptyList(),
    year: Int? = 2020,
    episodic: Boolean = false,
    lengthMs: Long = 100 * minute,
    subtitles: Boolean = false,
    rating: Double? = null,
    mine: Int? = null,
    watched: Boolean = false,
    started: Boolean = false,
) = FilterFacts(genres, year, episodic, lengthMs, subtitles, rating, mine, watched, started)

/** The filter sheet of Library: pure rules first. */
class TitleFilterRulesTest {
    @Test
    fun lengthBandsDifferForFilmsAndEpisodes() {
        assertEquals(LengthBand.SHORT, TitleFilterRules.band(29 * minute, episodic = false))
        assertEquals(LengthBand.MEDIUM, TitleFilterRules.band(30 * minute, episodic = false))
        assertEquals(LengthBand.MEDIUM, TitleFilterRules.band(120 * minute, episodic = false))
        assertEquals(LengthBand.LONG, TitleFilterRules.band(121 * minute, episodic = false))
        // A 45 minute episode is a medium one, and a 70 minute one is long.
        assertEquals(LengthBand.MEDIUM, TitleFilterRules.band(45 * minute, episodic = true))
        assertEquals(LengthBand.LONG, TitleFilterRules.band(70 * minute, episodic = true))
        assertEquals(LengthBand.SHORT, TitleFilterRules.band(22 * minute, episodic = true))
        assertNull(TitleFilterRules.band(0, episodic = false))
    }

    @Test
    fun aSeriesIsAsLongAsItsUsualEpisode() {
        assertEquals(45 * minute, TitleFilterRules.usualLength(listOf(44 * minute, 45 * minute, 90 * minute, 0)))
        assertEquals(0L, TitleFilterRules.usualLength(listOf(0, 0)))
    }

    @Test
    fun decadesStartOnTheRoundYear() {
        assertEquals(1990, TitleFilterRules.decadeOf(1999))
        assertEquals(2020, TitleFilterRules.decadeOf(2020))
    }

    @Test
    fun noFilterLetsEverythingThrough() {
        assertTrue(TitleFilterRules.matches(facts(year = null, lengthMs = 0), TitleFilters()))
        assertTrue(TitleFilters().isEmpty)
    }

    @Test
    fun anyPickedGenreIsEnough() {
        val f = TitleFilters(genres = setOf("Drama", "Comedy"))
        assertTrue(TitleFilterRules.matches(facts(genres = listOf("Comedy", "Romance")), f))
        assertFalse(TitleFilterRules.matches(facts(genres = listOf("Horror")), f))
        assertFalse(TitleFilterRules.matches(facts(), f))
    }

    @Test
    fun everyKindOfFilterMustMatch() {
        val title = facts(genres = listOf("Drama"), year = 1994, lengthMs = 140 * minute, subtitles = true, rating = 8.7, mine = 9)
        val all = TitleFilters(
            genres = setOf("Drama"), decade = 1990, length = LengthBand.LONG, subtitles = true, minRating = 8, minMyRating = 9,
            watch = WatchFilter.UNWATCHED,
        )
        assertEquals(7, all.activeCount)
        assertTrue(TitleFilterRules.matches(title, all))
        assertFalse(TitleFilterRules.matches(title.copy(year = 2001), all))
        assertFalse(TitleFilterRules.matches(title.copy(year = null), all))
        assertFalse(TitleFilterRules.matches(title.copy(lengthMs = 0), all))
        assertFalse(TitleFilterRules.matches(title.copy(hasSubtitles = false), all))
        assertFalse(TitleFilterRules.matches(title.copy(rating = 7.9), all))
        assertFalse(TitleFilterRules.matches(title.copy(rating = null), all))
        assertFalse(TitleFilterRules.matches(title.copy(myRating = 8), all))
        assertFalse(TitleFilterRules.matches(title.copy(started = true), all))
    }

    @Test
    fun ratedByMeIsAnyRating() {
        val f = TitleFilters(minMyRating = MyRating.MIN)
        assertTrue(TitleFilterRules.matches(facts(mine = 1), f))
        assertFalse(TitleFilterRules.matches(facts(mine = null), f))
    }

    @Test
    fun theWatchStates() {
        val unstarted = facts()
        val going = facts(started = true)
        val done = facts(started = true, watched = true)
        fun only(w: WatchFilter) = listOf(unstarted, going, done).filter { TitleFilterRules.matches(it, TitleFilters(watch = w)) }
        assertEquals(listOf(unstarted), only(WatchFilter.UNWATCHED))
        assertEquals(listOf(going), only(WatchFilter.IN_PROGRESS))
        assertEquals(listOf(done), only(WatchFilter.WATCHED))
    }

    @Test
    fun facetsListGenresByUseAndDecadesNewestFirst() {
        val got = TitleFilterRules.facets(
            listOf(
                facts(genres = listOf("Drama", "Drama"), year = 1995),
                facts(genres = listOf("Comedy", "Drama"), year = 2021),
                facts(genres = listOf("Action"), year = null),
            ),
        )
        assertEquals(FilterFacets(listOf("Drama", "Action", "Comedy"), listOf(2020, 1990)), got)
    }
}

private fun title(id: Long, kind: TitleKind = TitleKind.MOVIE, year: Int = 2020, mine: Int? = null, watchlist: Long? = null) = TitleRow(
    id = id, kind = kind, name = "t$id", year = year, coverPath = "/c$id", framePath = null, backdropPath = null, logoPath = null,
    dominantColor = null, collectionId = null, matchState = MatchState.AUTO, sortKey = "t$id", createdAt = 0,
    watchlistAt = watchlist, myRating = mine,
)

private fun movie(id: Long, minutes: Long = 100, subs: Boolean = false, available: Boolean = true): MediaFile =
    file(id, "t:$id", titleId = id, firstSeenAt = id, nameKind = NameKinds.MOVIE, relPath = "Movies/m$id.mkv", available = available)
        .copy(durationMs = minutes * minute, hasEmbeddedSub = subs)

private fun snapshot(
    titles: List<TitleRow>,
    files: List<MediaFile>,
    settings: AppSettings = AppSettings(),
    genres: List<GenreLink> = emptyList(),
    ratings: List<RatingRow> = emptyList(),
    watch: List<WatchState> = emptyList(),
) = Snapshot(
    titleRows = titles,
    files = files,
    episodes = emptyList(),
    watch = watch.associateBy { it.playableKey },
    ratings = ratings,
    genreLinks = genres,
    collections = emptyMap(),
    volumes = listOf(Volume("primary", "Internal", false, 0, "/storage/emulated/0")),
    roots = listOf(RootFolder(1, "primary", "Movies", 0)),
    settings = settings,
    now = TimeUnit.DAYS.toMillis(100),
    mounted = setOf("primary"),
)

/** The filters and the owner's rating over a real snapshot, as Library and Home read them. */
class LibraryPlusViewsTest {
    private val titles = listOf(title(1, mine = 6), title(2, year = 1994, mine = 9), title(3), title(4, mine = 9))
    private val files = listOf(movie(1, minutes = 25), movie(2, minutes = 150, subs = true), movie(3), movie(4))
    private val genres = listOf(GenreLink(1, "Drama"), GenreLink(2, "Drama"), GenreLink(3, "Comedy"), GenreLink(4, "Action"))
    private val ratings = listOf(RatingRow(1, RatingSource.TMDB, 7.5), RatingRow(2, RatingSource.IMDB, 8.4))
    private val s = snapshot(titles, files, genres = genres, ratings = ratings)

    private fun ids(filters: TitleFilters, sort: LibrarySort = LibrarySort.NAME) =
        TitleLists.library(s, LibraryFilter.ALL, sort, filters).map { it.id }

    @Test
    fun theCardsCarryTheOwnersRating() {
        val cards = TitleLists.library(s, LibraryFilter.ALL, LibrarySort.NAME)
        assertEquals(listOf(6, 9, null, 9), cards.map { it.myRating })
    }

    @Test
    fun myRatingSortsRatedTitlesFirstBestFirst() {
        assertEquals(listOf(2L, 4L, 1L, 3L), TitleLists.library(s, LibraryFilter.ALL, LibrarySort.MY_RATING).map { it.id })
    }

    @Test
    fun filtersNarrowTheList() {
        assertEquals(listOf(1L, 2L), ids(TitleFilters(genres = setOf("Drama"))))
        assertEquals(listOf(2L), ids(TitleFilters(decade = 1990)))
        assertEquals(listOf(1L), ids(TitleFilters(length = LengthBand.SHORT)))
        assertEquals(listOf(2L), ids(TitleFilters(length = LengthBand.LONG)))
        assertEquals(listOf(2L), ids(TitleFilters(subtitles = true)))
        // The IMDb rating stands in where TMDB has none.
        assertEquals(listOf(2L), ids(TitleFilters(minRating = 8)))
        assertEquals(listOf(1L, 2L, 4L), ids(TitleFilters(minMyRating = MyRating.MIN)))
        assertEquals(listOf(2L, 4L), ids(TitleFilters(minMyRating = 7), LibrarySort.NAME))
    }

    @Test
    fun theFacetsComeFromTheChipInView() {
        assertEquals(listOf("Drama", "Action", "Comedy"), TitleLists.facets(s, LibraryFilter.ALL).genres)
        assertEquals(listOf(2020, 1990), TitleLists.facets(s, LibraryFilter.ALL).decades)
        assertTrue(TitleLists.facets(s, LibraryFilter.SERIES).genres.isEmpty())
    }

    @Test
    fun aSeriesIsJudgedByItsEpisodes() {
        val series = title(10, kind = TitleKind.SERIES)
        val eps = (1..3).map { n ->
            file(100L + n, "t:10:s1:e$n", season = 1, episode = n, titleId = 10, relPath = "Show/e$n.mkv").copy(durationMs = 70 * minute)
        }
        val snap = snapshot(listOf(series), eps)
        assertEquals(listOf(10L), TitleLists.library(snap, LibraryFilter.SERIES, LibrarySort.NAME, TitleFilters(length = LengthBand.LONG)).map { it.id })
        assertTrue(TitleLists.library(snap, LibraryFilter.SERIES, LibrarySort.NAME, TitleFilters(length = LengthBand.MEDIUM)).isEmpty())
    }
}

/** Home's rows as the owner chose them. */
class HomeRowsBuilderTest {
    private val drama = SavedRow("k1", "My dramas", LibraryFilter.ALL, LibrarySort.MY_RATING, TitleFilters(genres = setOf("Drama")))
    // Title 6 is a rated drama whose file is gone from the phone, so no row of Home holds it.
    private val titles = (1L..6L).map { title(it, mine = if (it <= 2 || it == 6L) it.toInt() else null, watchlist = if (it == 5L) 1 else null) }
    private val files = (1L..5L).map { movie(it) } + movie(6, available = false)
    private val genres = listOf(GenreLink(1, "Drama"), GenreLink(2, "Drama"), GenreLink(6, "Drama"))
    private val ratings = (1L..5L).map { RatingRow(it, RatingSource.TMDB, 5.0 + it) }
    private val started = listOf(WatchState("t:3", 5_000, 6_000_000, false, 50, 3), WatchState("t:4", 5_000, 6_000_000, false, 40, 4))

    private fun feed(settings: AppSettings) =
        HomeBuilder.build(snapshot(titles, files, settings, genres, ratings, started), labels)

    @Test
    fun withNothingChosenSavedRowsFollowTheAutomaticRows() {
        val home = feed(AppSettings().withSavedRow(drama))
        assertEquals(listOf(HomeRowKind.WATCHLIST, HomeRowKind.TOP_RATED, HomeRowKind.SAVED), home.rows.map { it.kind })
        val saved = home.rows.last()
        assertEquals("k1", saved.label)
        // Sorted by the owner's rating, and only what is on storage now.
        assertEquals(listOf(2L, 1L), saved.titles.map { it.id })
        assertTrue(home.continueWatching.isNotEmpty())
    }

    @Test
    fun chosenRowsFollowTheOwnersOrderAndSwitches() {
        val order = listOf("saved:k1", "top_rated", "continue", "watchlist", "genre", "collection", "recent", "videos")
        val chosen = AppSettings().withSavedRow(drama).withHomeOrder(order).withHomeRow(HomeRowSlot.WATCHLIST.id, on = false)
        val home = feed(chosen)
        assertEquals(listOf(HomeRowKind.SAVED, HomeRowKind.TOP_RATED), home.rows.map { it.kind })
        assertEquals(2, HomeRows.continueIndex(chosen, home.rows))
        // The automatic Home always has Continue watching first.
        assertEquals(0, HomeRows.continueIndex(AppSettings(), home.rows))
    }

    @Test
    fun continueWatchingOffTakesItsCardsAway() {
        val home = feed(AppSettings().withHomeRow(HomeRowSlot.CONTINUE.id, on = false))
        assertTrue(home.continueWatching.isEmpty())
        assertTrue(home.heroes.all { it.continueItem == null })
    }

    @Test
    fun recentlyAddedTurnedOnShowsBesideTheOthers() {
        val home = feed(AppSettings().withHomeRow(HomeRowSlot.RECENT.id, on = true))
        assertTrue(HomeRowKind.RECENT in home.rows.map { it.kind })
        assertTrue(HomeRowKind.TOP_RATED in home.rows.map { it.kind })
    }

    @Test
    fun viewAllOfASavedRowListsItWhole() {
        val s = snapshot(titles, files, AppSettings().withSavedRow(drama), genres, ratings, started)
        assertEquals(listOf(2L, 1L), HomeBuilder.rowTitles(s, HomeRowKind.SAVED, "k1").map { it.id })
        assertTrue(HomeBuilder.rowTitles(s, HomeRowKind.SAVED, "gone").isEmpty())
    }
}
