package com.frameglass.data.api

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf

/*
 * The contract between :data and the screens in :app and :player.
 * All image fields are absolute local file paths, or null when there is no image yet.
 */

enum class TitleKind { MOVIE, SERIES, ANIME }
enum class LibraryFilter { ALL, MOVIES, SERIES, ANIME, VIDEOS, FAVORITES, WATCHLIST, FOLDERS }
/** MY_RATING (owner request of 2026-11-29) puts the titles the owner rated first, best first. */
enum class LibrarySort { RECENT, NAME, RATING, MY_RATING }
enum class RatingSource { TMDB, IMDB }
enum class MatchState { UNMATCHED, QUEUED, AUTO, NEEDS_CHOICE, MANUAL, NONE_FOUND }
enum class SegmentKind { OP, ED, RECAP }
enum class ApiKeyKind { TMDB, OMDB, OPENSUBTITLES, SUBDL, SUBSOURCE }

data class RatingInfo(val source: RatingSource, val value: Double)

/** Identifies something to play. Exactly one field is set. */
data class PlayRef(
    val playableKey: String? = null,
    val fileRowId: Long? = null,
    val uri: String? = null,
)

data class TitleCard(
    val id: Long,
    val kind: TitleKind,
    val name: String,
    val year: Int?,
    val coverPath: String?,
    val rating: RatingInfo?,
    /** 0 to 1 for a started title, null otherwise. */
    val progress: Float?,
    val unavailable: Boolean,
    val watched: Boolean,
    /** The first genre, for the line of facts of a list row and of a large card. Null for a clip or an unmatched title. */
    val genre: String? = null,
    /** The owner's own rating, 1 to 10, or null when not rated (owner request of 2026-11-29). */
    val myRating: Int? = null,
)

data class HeroItem(
    val titleId: Long,
    val kind: TitleKind,
    val name: String,
    val logoPath: String?,
    val backdropPath: String?,
    val coverPath: String?,
    val genre: String?,
    val year: Int?,
    val dominantColor: Int?,
    /** A second colour of the same cover, for "Colours follow the cover". Null when the cover is close to one colour. */
    val secondColor: Int? = null,
    /** True for a started title, and for a watched film left midway when played again: the pill reads Resume, otherwise Play. */
    val resumable: Boolean,
    val play: PlayRef?,
    /** A personal or social video, which must not be labelled a movie. */
    val clip: Boolean = false,
    /**
     * The Continue watching card this hero stands for, which [HomeFeed.continueWatching] leaves out. A screen that
     * cannot draw the hero puts the card back, so a title in progress never leaves Home.
     */
    val continueItem: ContinueItem? = null,
)

data class ContinueItem(
    val titleId: Long,
    val play: PlayRef,
    val name: String,
    /** "S1 E2", or null for a movie. */
    val episodeLabel: String?,
    val episodeTitle: String?,
    val imagePath: String?,
    val progress: Float,
    val timeLeftMs: Long,
    val newEpisode: Boolean,
    /**
     * Set only when this card is the newest episode the owner has and the series announced the next one, which is not
     * out yet. Home words it as a short hint in place of the episode title.
     */
    val upcoming: UpcomingEpisode? = null,
    /** The card shows the next episode's own still or frame before it is started, so Home blurs it. */
    val hideImage: Boolean = false,
)

/**
 * An episode a series announced on TMDB. [airDate] is TMDB's yyyy-MM-dd, the network's local date and not the phone's,
 * so the episode may reach Libya that night or early the next day. It is kept until [airDate] + 1 day.
 */
data class UpcomingEpisode(val season: Int, val number: Int, val airDate: String)

/** One item for the launcher shortcuts and the home-screen widget. Never a clip or a private-folder video. */
data class ResumeEntry(
    val titleId: Long,
    val play: PlayRef,
    val name: String,
    /** "S1 E2", or null for a movie. */
    val episodeLabel: String?,
    /** The poster, or the video frame when there is none. */
    val coverPath: String?,
    /** A 16:9 image: the episode still, the backdrop or the frame. */
    val imagePath: String?,
    val progress: Float,
)

/** A title "What should I watch tonight?" may pick: an unstarted available film or series. */
data class PickOption(val titleId: Long, val isMovie: Boolean, val genres: List<String>)

/**
 * WATCHLIST is the owner's own row, not an automatic one: it comes first in HomeFeed.rows when the watchlist holds
 * an unstarted title, and it is not counted in HomeFeed.MAX_AUTOMATIC_ROWS. SAVED is a row the owner saved from
 * Library's filters (owner request of 2026-11-29); its HomeRow.label is the SavedRow.id, not a name to show.
 */
enum class HomeRowKind {
    TOP_RATED, GENRE, COLLECTION, VIDEOS, RECENT, WATCHLIST, SAVED;

    /** Counted among the F-U5 automatic rows. */
    val automatic: Boolean get() = this != VIDEOS && this != WATCHLIST && this != SAVED
}

data class HomeRow(val kind: HomeRowKind, val label: String?, val titles: List<TitleCard>, val moreCount: Int)

data class HomeFeed(
    val heroes: List<HeroItem>,
    val continueWatching: List<ContinueItem>,
    val rows: List<HomeRow>,
    /** True when nothing on Home can be played: no video was found, or none is available now. */
    val empty: Boolean,
    /**
     * True when Cinema mode is on and videos exist, but none of them is a film, a series or an anime. [empty] is false
     * then, and heroes, continueWatching and rows are all empty. Home says so plainly and offers to turn the mode off
     * with SettingsRepository.update { it.copy(cinemaMode = false) }.
     */
    val cinemaEmpty: Boolean = false,
) {
    companion object {
        /** F-U5: Continue watching and the title rows, together. The Videos row is not counted. */
        const val MAX_AUTOMATIC_ROWS = 3
    }
}

data class FolderEntry(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val videoCount: Int,
    val sizeBytes: Long,
    val isNew: Boolean,
    val hasSubtitle: Boolean,
    val coverPath: String?,
    val progress: Float?,
    val unavailable: Boolean,
    val play: PlayRef?,
    /**
     * A folder of the flat list or of a folder search: the row stands for the videos directly in the folder, not
     * for those in folders inside it, which have rows of their own. Its count and size are those videos, a tap
     * opens them alone, and a delete or a move takes them alone.
     */
    val direct: Boolean = false,
    /** The short parent path that tells two folders of one name apart in the flat list. Null when the name is unique. */
    val hint: String? = null,
)

data class FolderView(val path: String?, val name: String?, val entries: List<FolderEntry>)

data class RootFolderInfo(val path: String, val label: String, val videoCount: Int, val available: Boolean)

data class CastMember(val personId: Long, val name: String, val character: String?, val photoPath: String?)

data class TitleDetail(
    val id: Long,
    val kind: TitleKind,
    val name: String,
    val originalName: String?,
    val year: Int?,
    val overview: String?,
    val runtimeMinutes: Int?,
    val genres: List<String>,
    val coverPath: String?,
    val backdropPath: String?,
    val logoPath: String?,
    val dominantColor: Int?,
    /** A second colour of the same cover, for "Colours follow the cover". Null when the cover is close to one colour. */
    val secondColor: Int? = null,
    val rating: RatingInfo?,
    val imdbRating: RatingInfo?,
    val credits: List<Pair<String, String>>,
    val cast: List<CastMember>,
    val collectionName: String?,
    val collection: List<TitleCard>,
    val matchState: MatchState,
    /** Resume when started, otherwise the first thing to play. */
    val play: PlayRef?,
    /** "S1 E2" or null, shown on the primary pill for a series. */
    val playLabel: String?,
    val resumable: Boolean,
    val seasons: List<Int>,
    val unavailable: Boolean,
    val favorite: Boolean = false,
    /** On the watchlist, which is separate from favourites. A title leaves it by itself once it is watched (F-S3). */
    val watchlist: Boolean = false,
    /** Facts about the files behind this title, shown on Details, most useful for unmatched videos. */
    val files: List<FileFacts> = emptyList(),
    /** The next episode of a returning series, while it is still to come. Null for films, ended series and OMDb matches. */
    val upcoming: UpcomingEpisode? = null,
    /** A YouTube video key for the trailer button, from TMDB. The app opens it outside, with ACTION_VIEW. */
    val trailerKey: String? = null,
    /** The owner's own rating, 1 to 10, or null when not rated. Set with LibraryRepository.setMyRating. */
    val myRating: Int? = null,
)

data class EpisodeRow(
    val season: Int,
    val number: Int,
    val label: String,
    val title: String,
    val imagePath: String?,
    val durationMs: Long,
    val progress: Float?,
    val watched: Boolean,
    val available: Boolean,
    /** Known from TMDB, or from OMDb while TMDB is off, but no file exists. Shown dimmed. */
    val missing: Boolean,
    val play: PlayRef?,
    /** The episode's IMDb rating. Only a series matched through OMDb has one, and it is null while IMDb is off. */
    val rating: RatingInfo? = null,
    /** The image is the episode's own still or frame and the episode is not started, so the screen blurs it. */
    val hideImage: Boolean = false,
)

data class PersonView(val personId: Long, val name: String, val photoPath: String?, val titles: List<TitleCard>)

data class SearchResults(val titles: List<TitleCard>, val people: List<CastMember>, val genres: List<String>)

data class MatchChoice(
    /** "tmdb:<id>", or "imdb:tt<id>" for OMDb's choices while TMDB is off. */
    val providerId: String,
    val kind: TitleKind,
    val name: String,
    val year: Int?,
    /** A remote URL. It loads only through Net.callFactory(), and not while its service is switched off. */
    val posterUrl: String?,
    /** Always null for OMDb's choices. */
    val overview: String?,
)

data class ScanState(val running: Boolean, val found: Int, val matching: Int, val currentFolder: String? = null)

sealed interface WatchTarget {
    data class Playable(val playableKey: String) : WatchTarget
    data class Season(val titleId: Long, val season: Int) : WatchTarget
    data class Title(val titleId: Long) : WatchTarget
}

interface LibraryRepository {
    val home: Flow<HomeFeed>
    val scanState: Flow<ScanState>
    val folders: Flow<List<RootFolderInfo>>

    fun titles(filter: LibraryFilter, sort: LibrarySort): Flow<List<TitleCard>>
    fun folder(path: String?): Flow<FolderView>

    /**
     * Every folder that holds videos directly, as one list with no folder inside a folder (owner request of
     * 2026-11-22). Each entry is FolderEntry.direct. Two folders of one name carry FolderEntry.hint.
     */
    fun flatFolders(sort: FolderSort = FolderSort.NAME): Flow<FolderView> = flowOf(FolderView(null, null, emptyList()))

    /** The videos directly in [path] and nothing of the folders inside it: what a FolderEntry.direct row opens. */
    fun folderVideos(path: String): Flow<FolderView> = flowOf(FolderView(path, null, emptyList()))

    /**
     * Folders and videos whose name holds every word of [query]: first the folders that hold videos directly, as
     * FolderEntry.direct rows, then the videos. [under] keeps the search inside one folder, and with [deep] off
     * only the videos directly in it are searched. A blank query finds nothing.
     */
    fun searchFolders(query: String, under: String? = null, deep: Boolean = true): Flow<FolderView> =
        flowOf(FolderView(under, null, emptyList()))
    fun title(id: Long): Flow<TitleDetail?>
    fun episodes(titleId: Long, season: Int): Flow<List<EpisodeRow>>
    fun search(query: String): Flow<SearchResults>
    fun person(personId: Long): Flow<PersonView?>
    fun genre(name: String): Flow<List<TitleCard>>
    fun rowTitles(row: HomeRowKind, label: String?): Flow<List<TitleCard>>

    /**
     * Up to three items to resume, read straight from the database, for the launcher shortcuts and the widget. The
     * first is the F-S10 resume item.
     */
    suspend fun quickResume(): List<ResumeEntry> = emptyList()

    /**
     * Emits when progress, files or titles change. It loads nothing itself, so a listener can wait for a quiet moment
     * before it calls quickResume.
     */
    val resumeChanges: Flow<Unit> get() = emptyFlow()

    /** Titles "What should I watch tonight?" may pick from. */
    val tonightPool: Flow<List<PickOption>> get() = flowOf(emptyList())

    /** Called on every app open. Must return quickly and never delay the first screen. */
    fun startCatchUp()
    suspend fun addFolder(path: String)
    suspend fun removeFolder(path: String)
    suspend fun rescan()

    /** A swipe to refresh: scan the files, then fetch art, text and ratings again for what is due. */
    suspend fun refreshAll() = rescan()
    suspend fun setManualCover(titleId: Long, image: Uri)
    suspend fun matchChoices(titleId: Long, query: String? = null): List<MatchChoice>
    suspend fun applyMatch(titleId: Long, choice: MatchChoice)
    suspend fun removeFromLibrary(titleId: Long)
    suspend fun setWatched(target: WatchTarget, watched: Boolean)
    suspend fun setFavorite(titleId: Long, favorite: Boolean)
    suspend fun setWatchlist(titleId: Long, onWatchlist: Boolean) = Unit
    /** Folders the owner excluded. Their videos leave the library and scanning skips them. */
    val excludedFolders: Flow<List<String>>
    suspend fun excludeFolder(path: String)
    suspend fun includeFolder(path: String)
    /** Titles hidden with removeFromLibrary, so they can be brought back. */
    val hiddenTitles: Flow<List<TitleCard>>
    suspend fun unhideTitle(titleId: Long)
    suspend fun exportBackup(target: Uri): Result<Unit>
    suspend fun importBackup(source: Uri): Result<Unit>
}

data class SidecarSubtitle(val path: String, val label: String, val language: String?, val mimeType: String)

data class SkipSegment(val kind: SegmentKind, val startMs: Long, val endMs: Long, val source: String)

data class TrackPrefs(
    val audioLanguage: String? = null,
    val subtitleLanguage: String? = null,
    val subtitlesOff: Boolean = false,
    val speed: Float = 1f,
    val subtitleUri: String? = null,
    val subtitleEncoding: String? = null,
    val subtitleDelayMs: Long = 0,
    /** Fit, Fill, 16:9, 4:3 or Crop as an enum name owned by :player. */
    val aspectMode: String? = null,
)

data class PlaybackItem(
    val ref: PlayRef,
    val playableKey: String,
    val fileRowId: Long?,
    val titleId: Long?,
    /** Absolute path for local files, or the content uri for Open with. */
    val uri: String,
    val title: String,
    /** "S1 E4 • Otchigin", or null for a movie. */
    val subtitle: String?,
    val season: Int?,
    val episode: Int?,
    val posterPath: String?,
    /** Where the video was left, or 0 to start it from the beginning. */
    val resumeMs: Long,
    val durationMs: Long,
    val sidecars: List<SidecarSubtitle>,
    val segments: List<SkipSegment>,
    val prefs: TrackPrefs,
    val next: PlayRef?,
    val nextLabel: String?,
    /** In the private folder: block screenshots, keep the name out of notifications and recents. */
    val isPrivate: Boolean = false,
    /**
     * [resumeMs] is a place inside a video already marked watched: a rewatch left midway (owner request of
     * 2026-12-24). The player resumes it when the owner picks the video, and starts it from the beginning when it
     * only comes up as the next one.
     */
    val rewatch: Boolean = false,
)

interface PlaybackRepository {
    suspend fun open(ref: PlayRef): PlaybackItem?
    /** [speed] is the playing speed, so the watch log can tell playback from a seek. */
    suspend fun savePosition(item: PlaybackItem, positionMs: Long, durationMs: Long, speed: Float = 1f)
    suspend fun markFinished(item: PlaybackItem)
    suspend fun savePrefs(item: PlaybackItem, prefs: TrackPrefs)
    suspend fun saveManualIntro(item: PlaybackItem, startMs: Long, endMs: Long, wholeSeries: Boolean)
    suspend fun bluetoothDelayMs(deviceKey: String): Long
    suspend fun saveBluetoothDelay(deviceKey: String, ms: Long)
    /** Stored on every position save, for restore after the app is killed. */
    suspend fun lastSession(): PlayRef?
}

data class AppSettings(
    val onlineFeatures: Boolean = true,
    val doubleTapSeconds: Int = 10,
    val backgroundAudio: Boolean = false,
    val autoPlayNext: Boolean = true,
    val nightAudio: Boolean = false,
    val subtitleScale: Float = 1f,
    val subtitleColor: Int = 0xFFFFFFFF.toInt(),
    val subtitleBackground: Boolean = false,
    val subtitleFontPath: String? = null,
    val subtitleBottomOffset: Float = 0f,
    /** Finds every video on the phone with no folder choice. On by default. */
    val scanWholePhone: Boolean = true,
    val scanHiddenFolders: Boolean = false,
    val scanNomediaFolders: Boolean = false,
    val showUnavailable: Boolean = false,
    val tmdbBaseUrl: String = "https://api.themoviedb.org",
    /** Owner request of 2026-11-21. The default is the dark look the app always had. */
    val theme: ThemeId = ThemeId.DEFAULT,
    /**
     * Follow the phone's dark or light setting. The side that matches [theme] shows it, and the other side shows
     * BLACK or LIGHT.
     */
    val followSystem: Boolean = false,
    val accent: AccentColor = AccentColor.DEFAULT,
    /** The custom theme: background hue in degrees, 0 to 360. */
    val customHue: Float = CustomThemeDefaults.HUE,
    /** The custom theme: 0 is pure black, 1 the lightest canvas. */
    val customShade: Float = CustomThemeDefaults.SHADE,
    /** The custom theme: how far cards and bars sit from the canvas, 0 below it and 1 well above. */
    val customSurface: Float = CustomThemeDefaults.SURFACE,
    /** The "any colour" accent as ARGB, used while [accent] is CUSTOM. */
    val customAccent: Int = CustomThemeDefaults.ACCENT,
    /**
     * "Colours follow the cover" (owner request of 2026-12-05): the background behind the top of Home and behind
     * Details is made from two colours of the cover shown. It was "Cover tint", which spread one soft colour, and
     * keeps that name and its stored key, so the owner's choice came through the change.
     */
    val coverTint: Boolean = false,
    /**
     * Home and LibraryFilter.ALL hold only films, series and anime. LibraryFilter.VIDEOS then lists everything else, so
     * random videos stay reachable. Favorites, Folders, Search and Media Manager do not change. Off by default.
     */
    val cinemaMode: Boolean = false,
    /** Owner request of 2026-11-12: blur an episode's own picture until it is started, so it gives nothing away. */
    val hideUnseenStills: Boolean = true,
    /** Decision D9: extra fields a tapped subtitle search may send. Both are on, and both can be turned off. */
    val sendReleaseName: Boolean = true,
    val sendFileHash: Boolean = true,
    /** Waiver of 2026-11-08: fetch a subtitle by itself when a video has no Arabic one. Never sends the D9 fields. */
    val autoSubtitles: AutoSubtitleMode = AutoSubtitleMode.DEFAULT,
    /** Auto-lock the private folder this many seconds after leaving it. 0 locks at once. */
    val vaultLockSeconds: Int = 0,
    val neverSleepingHintDone: Boolean = false,
    val onboardingDone: Boolean = false,
    /**
     * Service switches for the keys page. Moving one never touches its saved key. Off means no call to that service
     * and no badge from it: TitleCard.rating, TitleDetail.rating, TitleDetail.imdbRating and EpisodeRow.rating leave
     * it out, so with TMDB off a card shows the IMDb rating where one exists.
     *
     * TMDB off, IMDb on with an OMDb key: new titles match through OMDb, which gives the poster, plot, genres, runtime,
     * cast names, directors and writers, the IMDb rating, and per episode the title, air date and IMDb rating. OMDb is
     * English only and has none of these, so they stay null or empty for those titles: TitleDetail.originalName,
     * backdropPath, logoPath, collectionName and collection, CastMember.photoPath and character, HeroItem.logoPath,
     * and every episode image (EpisodeRow.imagePath and ContinueItem.imagePath fall back to the video frame or the
     * poster). HeroItem.backdropPath and TitleDetail.backdropPath are null for any matched title with a poster and no
     * backdrop, so Hero and Details show the poster whole, not a video frame. Their cast members have negative
     * personIds. Fix match then offers OMDb's choices, whose providerId starts with "imdb:". Turning TMDB back on
     * gives those titles full TMDB data, and keeps their progress, favourites, manual covers and manual matches.
     */
    val tmdbEnabled: Boolean = true,
    val imdbEnabled: Boolean = true,
    // ---- View sizes (owner request of 2026-11-21). Keep this block last and whole; see ApiViews.kt. ----
    /** Null until the owner picks a size for that place, which shows ViewPlace.default. Read through viewSize(). */
    val viewLibrary: ViewSize? = null,
    val viewFolders: ViewSize? = null,
    val viewPrivate: ViewSize? = null,
    val viewLists: ViewSize? = null,
    // ---- End of view sizes. ----
    // ---- Bar sections (owner request of 2026-11-22). One field; keep this block whole; see ApiBar.kt. ----
    /** The sections of the tab bar as BarSections writes them. Null until the owner changes them: the default bar. */
    val barSections: String? = null,
    // ---- End of bar sections. ----
    // ---- Library layout (owner requests of 2026-11-22). Keep this block whole; see ApiLibraryLayout.kt. ----
    /** Null until the owner picks, which shows FoldersMode.DEFAULT. Read through foldersView. */
    val foldersMode: FoldersMode? = null,
    /** The order of the filter chips of Library. Null until a chip is moved, which shows ChipOrder.DEFAULT. */
    val libraryChips: List<LibraryFilter>? = null,
    // ---- End of library layout. ----
    // ---- Updates (owner request of 2026-11-29). One field; keep this block whole; see ApiUpdates.kt. ----
    /**
     * Look for a new version on GitHub once a day when the app opens. On by default. It has its own switch and not
     * Online features, because it sends nothing about the library. "Check now" works with it off.
     */
    val updateAutoCheck: Boolean = true,
    // ---- End of updates. ----
    // ---- Player plus (owner requests of 2026-11-29). Keep this block whole; see ApiPlayerPlus.kt. ----
    /** The player's optional buttons as PlayerButtons writes them. Null until the owner changes them: the default row. */
    val playerButtons: String? = null,
    /** A volume boost above 100 % carries over to the next video. Off: every video starts at 100 %. */
    val keepVolumeBoost: Boolean = false,
    /** Android 15 and later: stronger loudness control for audio tracks that carry loudness data. */
    val evenLoudness: Boolean = false,
    val afterVideoEnds: AfterVideoEnds = AfterVideoEnds.NOTHING,
    /** The equaliser applies to every video while this is on. Turning it off keeps [equaliser]. */
    val equaliserOn: Boolean = false,
    /** The equaliser's setting as EqualiserChoice writes it. Null until the owner picks: the device's flat bands. */
    val equaliser: String? = null,
    /**
     * The phone's clock beside the player's time readout (owner request of 2026-12-24). On by default. It shows and
     * keeps time only while the controls show.
     */
    val playerClock: Boolean = true,
    // ---- End of player plus. ----
    // ---- Library plus (owner requests of 2026-11-29). Keep this block whole; see ApiLibraryPlus.kt. ----
    /**
     * Home's rows in the owner's order, with a minus before the ones that are off, as HomeRows writes them. Null
     * until the owner changes them, which is the automatic Home of F-U5. Read through homeLayout().
     */
    val homeRows: String? = null,
    /** Rows saved from Library's filters, in the order they were saved. Null when there is none. */
    val savedRows: List<SavedRow>? = null,
    // ---- End of library plus. ----
    // ---- Colours (owner request of 2026-12-05). One field; keep this block whole; see ApiColours.kt. ----
    /**
     * A soft halo of the accent round the primary pill, the selection pill of the tab bar and the selected filter
     * chip. On by default. The app turns it off by itself in power saving and on a light theme, and the player
     * never has it.
     */
    val glow: Boolean = true,
    // ---- End of colours. ----
)

interface SettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun update(change: (AppSettings) -> AppSettings)
    fun hasKey(kind: ApiKeyKind): Flow<Boolean>
    /** Stores the key encrypted with an AndroidKeyStore AES-GCM key. Null removes it. */
    suspend fun setKey(kind: ApiKeyKind, value: String?)
}

interface FrameServices {
    val library: LibraryRepository
    val playback: PlaybackRepository
    val settings: SettingsRepository
    val media: MediaManager
    val vault: PrivateVault
    val subtitles: OnlineSubtitles
}

/** The Application class implements this. Everything gets its services through it. */
interface FrameServicesOwner {
    val services: FrameServices
}

val Context.frameServices: FrameServices
    get() = (applicationContext as FrameServicesOwner).services
