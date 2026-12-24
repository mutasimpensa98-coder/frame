package com.frameglass.data.backup

import com.frameglass.data.api.AccentColor
import com.frameglass.data.api.AfterVideoEnds
import com.frameglass.data.api.AppSettings
import com.frameglass.data.api.AutoSubtitleMode
import com.frameglass.data.api.BarSections
import com.frameglass.data.api.ChipOrder
import com.frameglass.data.api.EqualiserChoice
import com.frameglass.data.api.FoldersMode
import com.frameglass.data.api.HomeRows
import com.frameglass.data.api.SavedRows
import com.frameglass.data.api.MatchState
import com.frameglass.data.api.PlayerButtons
import com.frameglass.data.api.PlaylistRules
import com.frameglass.data.api.MyRating
import com.frameglass.data.api.SegmentKind
import com.frameglass.data.api.ThemeId
import com.frameglass.data.api.ThemeMode
import com.frameglass.data.api.TitleKind
import com.frameglass.data.api.ViewPlace
import com.frameglass.data.api.ViewSize
import com.frameglass.data.api.storedViewSize
import com.frameglass.data.api.withViewSize
import com.frameglass.data.logic.CustomThemeValues
import com.frameglass.data.logic.PlayableKeys
import com.frameglass.data.logic.ThemeMigration
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipInputStream

internal class BackupException(message: String) : Exception(message)

/** Holds preferences only. API keys live in their own encrypted store and have no field here. */
@Serializable
internal data class BackupSettings(
    val onlineFeatures: Boolean,
    val doubleTapSeconds: Int,
    val backgroundAudio: Boolean,
    val autoPlayNext: Boolean,
    val nightAudio: Boolean,
    val subtitleScale: Float,
    val subtitleColor: Int,
    val subtitleBackground: Boolean,
    val subtitleFontPath: String?,
    val subtitleBottomOffset: Float,
    val scanHiddenFolders: Boolean,
    val scanNomediaFolders: Boolean,
    val showUnavailable: Boolean,
    val tmdbBaseUrl: String,
    val neverSleepingHintDone: Boolean,
    val onboardingDone: Boolean,
    /** Has a default so a version 2 backup written before this setting still restores. */
    val scanWholePhone: Boolean = true,
    /** The choice before the ready themes. Still written, as the nearest old value, and read when [theme] is null. */
    val themeMode: String = ThemeMode.DARK.name,
    /** An AccentColor name. In a backup with no [theme] it is an old accent, and ThemeMigration reads it. */
    val accent: String = AccentColor.WHITE.name,
    val coverTint: Boolean = false,
    val sendReleaseName: Boolean = true,
    val sendFileHash: Boolean = true,
    val vaultLockSeconds: Int = 0,
    val cinemaMode: Boolean = false,
    /**
     * Null in a backup written before the switches existed. Restoring one keeps the switch as it is on the phone, so
     * a service the owner turned off does not start calling again.
     */
    val tmdbEnabled: Boolean? = null,
    val imdbEnabled: Boolean? = null,
    /** Null in a backup written before the setting existed, which keeps what the phone holds. */
    val autoSubtitles: String? = null,
    /** Null in a backup written before the setting existed, which keeps what the phone holds. */
    val hideUnseenStills: Boolean? = null,
    /**
     * A ThemeId name. Null in a backup written before the ready themes: [themeMode] and [accent] then restore as the
     * look they were, and the custom values below keep what the phone holds.
     */
    val theme: String? = null,
    val followSystem: Boolean? = null,
    val customHue: Float? = null,
    val customShade: Float? = null,
    val customSurface: Float? = null,
    val customAccent: Int? = null,
    // ---- View sizes (owner request of 2026-11-21). Keep this block last and whole. ----
    /**
     * A ViewSize name per place. Null in a backup written before view sizes, and for a place the owner never
     * chose a size for: both keep what the phone holds. So does a name this build does not know.
     */
    val viewLibrary: String? = null,
    val viewFolders: String? = null,
    val viewPrivate: String? = null,
    val viewLists: String? = null,
    // ---- End of view sizes. ----
    // ---- Bar sections (owner request of 2026-11-22). One field; keep this block whole. ----
    /**
     * The sections of the tab bar and their order, as BarSections writes them. Null in a backup written before this
     * setting and for a bar the owner never changed: both keep what the phone holds. So does a value with no section
     * this build knows. A backup written before the order (2026-11-29) holds only the sections that are on, and they
     * come back in the default order.
     */
    val barSections: String? = null,
    // ---- End of bar sections. ----
    // ---- Library layout (owner requests of 2026-11-22). Keep this block whole. ----
    /**
     * A FoldersMode name, and the LibraryFilter names of the chip order. Null in a backup written before them, and
     * when the owner never chose: both keep what the phone holds. So does a name this build does not know.
     */
    val foldersMode: String? = null,
    val libraryChips: List<String>? = null,
    // ---- End of library layout. ----
    // ---- Updates (owner request of 2026-11-29). One field; keep this block whole. ----
    /** The automatic update check. Null in a backup written before it, which keeps what the phone holds. */
    val updateAutoCheck: Boolean? = null,
    // ---- End of updates. ----
    // ---- Player plus (owner requests of 2026-11-29). Keep this block whole. ----
    /**
     * Null in a backup written before these settings, which keeps what the phone holds. The buttons and the
     * equaliser are also null while the owner never changed them, and a value this build cannot read keeps the
     * phone's too, as does an AfterVideoEnds name it does not know.
     */
    val playerButtons: String? = null,
    val keepVolumeBoost: Boolean? = null,
    val evenLoudness: Boolean? = null,
    val afterVideoEnds: String? = null,
    val equaliserOn: Boolean? = null,
    val equaliser: String? = null,
    val playerClock: Boolean? = null,
    // ---- End of player plus. ----
    // ---- Library plus (owner requests of 2026-11-29). Keep this block whole. ----
    /**
     * Home's rows as HomeRows writes them, and the saved rows as SavedRows writes them. Null in a backup written
     * before them, and when the owner never changed Home or saved no row: both keep what the phone holds. So does a
     * value this build cannot read. Rows a later build wrote that this one does not know are skipped.
     */
    val homeRows: String? = null,
    val savedRows: String? = null,
    // ---- End of library plus. ----
    // ---- Colours (owner request of 2026-12-05). One field; keep this block whole. ----
    /** The glow on the key elements. Null in a backup written before it, which keeps what the phone holds. */
    val glow: Boolean? = null,
    // ---- End of colours. ----
) {
    /** [current] is what the phone holds now, for the fields an older backup does not have. */
    fun toAppSettings(fontExists: Boolean, current: AppSettings): AppSettings {
        val views = withViews(base(fontExists, current), current)
        val layout = withLibraryLayout(withBar(views, current), current)
        return withColours(withLibraryPlus(withPlayerPlus(withUpdates(layout, current), current), current), current)
    }

    // ---- Colours (owner request of 2026-12-05): restored and saved apart from the lists below. ----
    private fun withColours(restored: AppSettings, current: AppSettings): AppSettings =
        restored.copy(glow = glow ?: current.glow)

    private fun coloursOf(s: AppSettings) = copy(glow = s.glow)
    // ---- End of colours. ----

    // ---- Updates (owner request of 2026-11-29): restored and saved apart from the lists below. ----
    private fun withUpdates(restored: AppSettings, current: AppSettings): AppSettings =
        restored.copy(updateAutoCheck = updateAutoCheck ?: current.updateAutoCheck)

    private fun updatesOf(s: AppSettings) = copy(updateAutoCheck = s.updateAutoCheck)
    // ---- End of updates. ----

    // ---- Player plus (owner requests of 2026-11-29): restored and saved apart from the lists below. ----
    private fun withPlayerPlus(restored: AppSettings, current: AppSettings): AppSettings = restored.copy(
        playerButtons = PlayerButtons.normalise(playerButtons) ?: current.playerButtons,
        keepVolumeBoost = keepVolumeBoost ?: current.keepVolumeBoost,
        evenLoudness = evenLoudness ?: current.evenLoudness,
        afterVideoEnds = AfterVideoEnds.parse(afterVideoEnds) ?: current.afterVideoEnds,
        equaliserOn = equaliserOn ?: current.equaliserOn,
        equaliser = EqualiserChoice.normalise(equaliser) ?: current.equaliser,
        playerClock = playerClock ?: current.playerClock,
    )

    private fun playerPlusOf(s: AppSettings) = copy(
        playerButtons = PlayerButtons.normalise(s.playerButtons),
        keepVolumeBoost = s.keepVolumeBoost,
        evenLoudness = s.evenLoudness,
        afterVideoEnds = s.afterVideoEnds.name,
        equaliserOn = s.equaliserOn,
        equaliser = EqualiserChoice.normalise(s.equaliser),
        playerClock = s.playerClock,
    )
    // ---- End of player plus. ----
    // ---- Library plus (owner requests of 2026-11-29): restored and saved apart from the lists below. ----
    private fun withLibraryPlus(restored: AppSettings, current: AppSettings): AppSettings {
        val saved = SavedRows.decode(savedRows) ?: current.savedRows
        // The phone's order may name rows the backup does not have, and the other way round: read against the rows kept.
        val rows = HomeRows.normalise(homeRows, saved.orEmpty()) ?: HomeRows.normalise(current.homeRows, saved.orEmpty())
        return restored.copy(savedRows = saved, homeRows = rows)
    }

    private fun libraryPlusOf(s: AppSettings) = copy(
        homeRows = HomeRows.normalise(s.homeRows, s.savedRows.orEmpty()),
        savedRows = s.savedRows?.takeIf { it.isNotEmpty() }?.let(SavedRows::encode),
    )
    // ---- End of library plus. ----

    // ---- Library layout (owner requests of 2026-11-22): restored and saved apart from the lists below. ----
    private fun withLibraryLayout(restored: AppSettings, current: AppSettings): AppSettings = restored.copy(
        foldersMode = FoldersMode.parse(foldersMode) ?: current.foldersMode,
        libraryChips = ChipOrder.fromNames(libraryChips) ?: current.libraryChips,
    )

    private fun libraryLayoutOf(s: AppSettings) = copy(
        foldersMode = s.foldersMode?.name,
        libraryChips = s.libraryChips?.takeIf { it.isNotEmpty() }?.let(ChipOrder::names),
    )
    // ---- End of library layout. ----

    // ---- View sizes (owner request of 2026-11-21): restored and saved apart from the lists below. ----
    private fun savedView(place: ViewPlace): String? = when (place) {
        ViewPlace.LIBRARY -> viewLibrary
        ViewPlace.FOLDERS -> viewFolders
        ViewPlace.PRIVATE -> viewPrivate
        ViewPlace.LISTS -> viewLists
    }

    private fun withViews(restored: AppSettings, current: AppSettings): AppSettings =
        ViewPlace.entries.fold(restored) { settings, place ->
            settings.withViewSize(place, ViewSize.parse(savedView(place)) ?: current.storedViewSize(place))
        }

    private fun viewsOf(s: AppSettings) = copy(
        viewLibrary = s.viewLibrary?.name,
        viewFolders = s.viewFolders?.name,
        viewPrivate = s.viewPrivate?.name,
        viewLists = s.viewLists?.name,
    )
    // ---- End of view sizes. ----

    // ---- Bar sections (owner request of 2026-11-22): restored and saved apart from the lists below. ----
    private fun withBar(restored: AppSettings, current: AppSettings): AppSettings =
        restored.copy(barSections = BarSections.normalise(barSections) ?: current.barSections)

    private fun barOf(s: AppSettings) = copy(barSections = BarSections.normalise(s.barSections))
    // ---- End of bar sections. ----

    private fun base(fontExists: Boolean, current: AppSettings): AppSettings {
        // A backup from before the ready themes holds the old choice, which comes back as the look it was.
        val old = theme == null
        val restoredTheme =
            if (theme == null) ThemeMigration.theme(themeMode) else ThemeId.valueOf(theme) to (followSystem ?: false)
        val restoredAccent = if (old) ThemeMigration.accent(accent) else AccentColor.valueOf(accent)
        return AppSettings(
            onlineFeatures = onlineFeatures,
            doubleTapSeconds = doubleTapSeconds,
            backgroundAudio = backgroundAudio,
            autoPlayNext = autoPlayNext,
            nightAudio = nightAudio,
            subtitleScale = subtitleScale,
            subtitleColor = subtitleColor,
            subtitleBackground = subtitleBackground,
            subtitleFontPath = subtitleFontPath.takeIf { fontExists },
            subtitleBottomOffset = subtitleBottomOffset,
            scanWholePhone = scanWholePhone,
            scanHiddenFolders = scanHiddenFolders,
            scanNomediaFolders = scanNomediaFolders,
            showUnavailable = showUnavailable,
            tmdbBaseUrl = tmdbBaseUrl,
            theme = restoredTheme.first,
            followSystem = restoredTheme.second,
            accent = restoredAccent,
            customHue = customHue?.let(CustomThemeValues::hue) ?: current.customHue,
            customShade = CustomThemeValues.unit(customShade, current.customShade),
            customSurface = CustomThemeValues.unit(customSurface, current.customSurface),
            customAccent = customAccent?.let(CustomThemeValues::accent) ?: current.customAccent,
            coverTint = coverTint,
            cinemaMode = cinemaMode,
            sendReleaseName = sendReleaseName,
            sendFileHash = sendFileHash,
            vaultLockSeconds = vaultLockSeconds,
            neverSleepingHintDone = neverSleepingHintDone,
            onboardingDone = onboardingDone,
            tmdbEnabled = tmdbEnabled ?: current.tmdbEnabled,
            imdbEnabled = imdbEnabled ?: current.imdbEnabled,
            autoSubtitles = autoSubtitles?.let(AutoSubtitleMode::parse) ?: current.autoSubtitles,
            hideUnseenStills = hideUnseenStills ?: current.hideUnseenStills,
        )
    }

    companion object {
        fun from(s: AppSettings) = BackupSettings(
            s.onlineFeatures, s.doubleTapSeconds, s.backgroundAudio, s.autoPlayNext, s.nightAudio, s.subtitleScale,
            s.subtitleColor, s.subtitleBackground, s.subtitleFontPath, s.subtitleBottomOffset, s.scanHiddenFolders,
            s.scanNomediaFolders, s.showUnavailable, s.tmdbBaseUrl, s.neverSleepingHintDone, s.onboardingDone,
            s.scanWholePhone, ThemeMigration.legacyMode(s).name, s.accent.name, s.coverTint, s.sendReleaseName,
            s.sendFileHash, s.vaultLockSeconds, s.cinemaMode, s.tmdbEnabled, s.imdbEnabled, s.autoSubtitles.name,
            s.hideUnseenStills, s.theme.name, s.followSystem, s.customHue, s.customShade, s.customSurface,
            s.customAccent,
        ).viewsOf(s).barOf(s).libraryLayoutOf(s).updatesOf(s).playerPlusOf(s).libraryPlusOf(s).coloursOf(s)
    }
}

@Serializable
internal data class BackupVolume(val uuid: String, val label: String?, val isRemovable: Boolean, val lastPath: String?)

@Serializable
internal data class BackupRoot(val volumeUuid: String, val relPath: String, val addedAt: Long)

@Serializable
internal data class BackupExcluded(val volumeUuid: String, val relPath: String, val addedAt: Long)

/** Identity and match only. Cached TMDB text and images come back through a refresh. */
@Serializable
internal data class BackupTitle(
    val id: Long,
    val kind: String,
    val groupKey: String,
    val groupName: String,
    val localName: String,
    val localYear: Int?,
    val tmdbId: Long?,
    val tmdbIsMovie: Boolean?,
    val anilistId: Long?,
    val malId: Long?,
    val imdbId: String?,
    val matchState: String,
    val matchConfidence: Double?,
    val manualMatch: Boolean,
    val coverFile: String?,
    val removed: Boolean,
    val createdAt: Long,
    val favorite: Boolean = false,
    /** When the title joined the watchlist. Null when it is not there, and in a backup written before the watchlist. */
    val watchlistAt: Long? = null,
    /**
     * The owner's own rating, 1 to 10, or [BackupCodec.NOT_RATED]. Null only in a backup written before ratings
     * (2026-11-29), which keeps what the phone holds.
     */
    val myRating: Int? = null,
)

/** The owner's rating through a restore. Pure, so an old backup and a new one are tested without a phone. */
internal object BackupRatings {
    /** A backup from before ratings keeps [onPhone]; a newer one says the rating, or that there is none. */
    fun restored(saved: Int?, onPhone: Int?): Int? = when (saved) {
        null -> onPhone
        BackupCodec.NOT_RATED -> null
        else -> MyRating.valid(saved)
    }
}

@Serializable
internal data class BackupAlias(val groupKey: String, val titleId: Long)

@Serializable
internal data class BackupFile(
    val fileId: String,
    val volumeUuid: String,
    val relPath: String,
    val size: Long,
    val mtime: Long,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val videoCodec: String?,
    val hdrType: String?,
    val audioSummary: String?,
    val osHash: String,
    val firstSeenAt: Long,
    val titleId: Long?,
    val releaseTags: String?,
    val hasSidecarSub: Boolean,
    val hasEmbeddedSub: Boolean,
    val playableKey: String,
    val parsedSeason: Int?,
    val parsedEpisode: Int?,
    val parsedEpisodeEnd: Int?,
    val parsedAbsolute: Int?,
    val nameKind: String,
)

@Serializable
internal data class BackupWatch(
    val playableKey: String,
    val positionMs: Long,
    val durationMs: Long,
    val watched: Boolean,
    val lastPlayedAt: Long,
    val titleId: Long?,
)

@Serializable
internal data class BackupSeriesPrefs(
    val titleId: Long,
    val audioLang: String?,
    val subLang: String?,
    val subsOff: Boolean,
    val speed: Float,
    val aspectMode: String?,
)

@Serializable
internal data class BackupFilePrefs(
    val fileId: String,
    val audioTrack: String?,
    val subtitleTrack: String?,
    val subtitleUri: String?,
    val subtitleEncoding: String?,
    val subtitleDelayMs: Long,
    val subsOff: Boolean,
    val speed: Float,
    val aspectMode: String?,
)

@Serializable
internal data class BackupDelay(val deviceKey: String, val delayMs: Long)

/** Manual intro times, the one IntroSegment source only the owner can make. */
@Serializable
internal data class BackupIntro(val titleId: Long, val season: Int?, val kind: String, val startMs: Long, val endMs: Long)

@Serializable
internal data class BackupDoc(
    val format: String = BackupCodec.FORMAT,
    val version: Int = BackupCodec.VERSION,
    val exportedAt: Long,
    val settings: BackupSettings,
    val volumes: List<BackupVolume>,
    val roots: List<BackupRoot>,
    val titles: List<BackupTitle>,
    val aliases: List<BackupAlias>,
    val files: List<BackupFile>,
    val watch: List<BackupWatch>,
    val seriesPrefs: List<BackupSeriesPrefs>,
    val filePrefs: List<BackupFilePrefs>,
    val audioDelays: List<BackupDelay>,
    val intros: List<BackupIntro>,
    val excluded: List<BackupExcluded> = emptyList(),
    // ---- Playlists (owner request of 2026-11-29). One field; keep this block whole. ----
    /** The owner's playlists. Null in a backup written before them, which keeps the lists the phone holds. */
    val playlists: List<BackupPlaylist>? = null,
    // ---- End of playlists. ----
)

// ---- Playlists (owner request of 2026-11-29). Keep this block whole. ----

/** A playlist with its videos in order. */
@Serializable
internal data class BackupPlaylist(
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
    val items: List<BackupPlaylistItem>,
)

/** One video of a playlist, by the identity of its file, as BackupFile.fileId and BackupFilePrefs.fileId are. */
@Serializable
internal data class BackupPlaylistItem(val fileId: String, val name: String, val durationMs: Long, val addedAt: Long)

/** A playlist on the phone, as far as a restore needs to know it. */
internal data class PhonePlaylist(val id: Long, val name: String, val fileIds: List<String>)

/**
 * What a restore does to the playlists: [create] are new lists, and [append] are videos to put at the end of a list
 * the phone already has, by its id.
 */
internal data class PlaylistRestore(val create: List<BackupPlaylist>, val append: Map<Long, List<BackupPlaylistItem>>)

/** Playlists through a restore. Pure, so an old backup and a new one are tested without a phone. */
internal object BackupPlaylists {
    /**
     * A restore never takes a list or a video away. A backup from before playlists changes nothing. A saved list
     * whose name the phone already has gives that list the videos it lacks, at its end; any other saved list is made
     * new. Two saved lists of one name count as one. A video that is in the private folder now ([vaulted]) stays out,
     * and a saved list with no video left to give is still made, empty, because the owner named it.
     */
    fun plan(saved: List<BackupPlaylist>?, onPhone: List<PhonePlaylist>, vaulted: Set<String>): PlaylistRestore {
        if (saved == null) return PlaylistRestore(emptyList(), emptyMap())
        val create = ArrayList<BackupPlaylist>()
        val append = LinkedHashMap<Long, List<BackupPlaylistItem>>()
        for ((name, lists) in saved.groupBy { it.name }) {
            val items = lists.flatMap { it.items }.filter { it.fileId !in vaulted }.distinctBy { it.fileId }
            val held = onPhone.firstOrNull { it.name == name }
            if (held == null) {
                create += lists.first().copy(items = items)
            } else {
                val lacking = PlaylistRules.added(held.fileIds, items.map { it.fileId }).toSet()
                val extra = items.filter { it.fileId in lacking }
                if (extra.isNotEmpty()) append[held.id] = extra
            }
        }
        return PlaylistRestore(create, append)
    }
}
// ---- End of playlists. ----

/** Takes everything that belongs to the private folder out of a backup, safety copies included. */
internal object BackupPrivacy {
    /** [titles] are titles with no public file left, and [files] are file ids held only in the private folder. */
    fun strip(doc: BackupDoc, titles: Set<Long>, files: Set<String>): BackupDoc = doc.copy(
        titles = doc.titles.filter { it.id !in titles },
        aliases = doc.aliases.filter { it.titleId !in titles },
        watch = doc.watch.filter { it.titleId !in titles && PlayableKeys.titleIdOf(it.playableKey) !in titles },
        seriesPrefs = doc.seriesPrefs.filter { it.titleId !in titles },
        filePrefs = doc.filePrefs.filter { it.fileId !in files },
        intros = doc.intros.filter { it.titleId !in titles },
        // A list never names a private video: its row leaves the list on the way in, and this holds whatever is left.
        playlists = doc.playlists?.map { list -> list.copy(items = list.items.filter { it.fileId !in files }) },
    )
}

internal object BackupCodec {
    const val FORMAT = "frame-glass-backup"
    const val VERSION = 2
    const val JSON_ENTRY = "backup.json"
    const val COVER_DIR = "covers/"

    /** BackupTitle.myRating of a title the owner has not rated, so a restore clears a rating made since. */
    const val NOT_RATED = 0

    private val json = Json {
        encodeDefaults = true
        explicitNulls = true
        prettyPrint = true
    }
    private val COVER_NAME = Regex("""covers/[A-Za-z0-9][A-Za-z0-9._-]*""")

    fun isCoverName(name: String): Boolean = COVER_NAME.matches(name)

    fun encode(doc: BackupDoc): String = json.encodeToString(BackupDoc.serializer(), doc)

    fun decode(text: String): BackupDoc {
        val root = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
            ?: throw BackupException("not a backup file")
        val format = root["format"]?.jsonPrimitive?.content
        val version = root["version"]?.jsonPrimitive?.intOrNull
        if (format != FORMAT) throw BackupException("wrong format")
        if (version != VERSION) throw BackupException("unsupported version")
        return try {
            json.decodeFromString(BackupDoc.serializer(), text)
        } catch (e: SerializationException) {
            throw BackupException("damaged backup: ${e.message}")
        } catch (e: IllegalArgumentException) {
            throw BackupException("damaged backup: ${e.message}")
        }
    }

    private fun require(condition: Boolean, problem: String) {
        if (!condition) throw BackupException(problem)
    }

    private inline fun <reified T : Enum<T>> isEnum(name: String) = enumValues<T>().any { it.name == name }

    private fun safeRelative(path: String) =
        !path.startsWith("/") && path.split('/').none { it == ".." } && !path.contains('\u0000')

    /** Everything a restore relies on. Runs before any write, so a bad file changes nothing. */
    fun validate(doc: BackupDoc, coverEntries: Set<String>) {
        require(isEnum<ThemeMode>(doc.settings.themeMode) && isEnum<AccentColor>(doc.settings.accent), "bad appearance")
        doc.settings.theme?.let { require(isEnum<ThemeId>(it), "bad appearance") }
        require(doc.settings.vaultLockSeconds >= 0, "bad lock time")
        doc.excluded.forEach { require(safeRelative(it.relPath), "bad folder path") }
        val titleIds = doc.titles.mapTo(HashSet()) { it.id }
        require(titleIds.size == doc.titles.size, "duplicate title id")
        require(doc.titles.mapTo(HashSet()) { it.groupKey }.size == doc.titles.size, "duplicate group key")
        for (title in doc.titles) {
            require(isEnum<TitleKind>(title.kind), "bad title kind")
            require(isEnum<MatchState>(title.matchState), "bad match state")
            require(title.groupKey.isNotEmpty() && title.localName.isNotEmpty(), "empty title")
            title.coverFile?.let { require(it in coverEntries, "missing cover file") }
            title.myRating?.let { require(it == NOT_RATED || MyRating.valid(it) != null, "bad rating") }
        }
        doc.aliases.forEach { require(it.titleId in titleIds, "alias of an unknown title") }
        doc.roots.forEach { require(safeRelative(it.relPath), "bad folder path") }
        val paths = HashSet<String>()
        for (file in doc.files) {
            require(file.fileId.isNotEmpty() && safeRelative(file.relPath), "bad file path")
            require(paths.add(file.volumeUuid + "/" + file.relPath), "duplicate file path")
            require(file.size >= 0, "bad file size")
            file.titleId?.let { require(it in titleIds, "file of an unknown title") }
            require(file.playableKey.isNotEmpty(), "file with no key")
        }
        for (state in doc.watch) {
            require(state.playableKey.isNotEmpty(), "progress with no key")
            require(state.positionMs >= 0 && state.durationMs >= 0, "bad position")
            state.titleId?.let { require(it in titleIds, "progress of an unknown title") }
        }
        doc.seriesPrefs.forEach { require(it.titleId in titleIds, "preferences of an unknown title") }
        for (intro in doc.intros) {
            require(intro.titleId in titleIds, "intro of an unknown title")
            require(isEnum<SegmentKind>(intro.kind) && intro.endMs >= intro.startMs, "bad intro")
        }
        for (list in doc.playlists.orEmpty()) {
            require(PlaylistRules.name(list.name) == list.name, "bad playlist name")
            list.items.forEach { require(it.fileId.isNotEmpty() && it.durationMs >= 0, "bad playlist video") }
        }
    }
}

internal class BackupArchive(val doc: BackupDoc, val covers: Map<String, File>) {
    companion object {
        private const val MAX_ENTRIES = 20_000
        private const val MAX_JSON_BYTES = 64L * 1024 * 1024
        private const val MAX_COVER_BYTES = 32L * 1024 * 1024

        private fun copy(input: InputStream, output: OutputStream, limit: Long) {
            val buffer = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read < 0) return
                total += read
                if (total > limit) throw BackupException("entry too large")
                output.write(buffer, 0, read)
            }
        }

        /** Reads and validates the whole archive into [folder]. Throws [BackupException] on anything wrong. */
        fun read(input: InputStream, folder: File): BackupArchive {
            var text: String? = null
            val covers = HashMap<String, File>()
            var count = 0
            val zip = ZipInputStream(input.buffered())
            try {
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (++count > MAX_ENTRIES) throw BackupException("too many entries")
                    val name = entry.name
                    when {
                        entry.isDirectory -> Unit
                        name == BackupCodec.JSON_ENTRY -> {
                            val bytes = java.io.ByteArrayOutputStream()
                            copy(zip, bytes, MAX_JSON_BYTES)
                            text = bytes.toString(Charsets.UTF_8.name())
                        }
                        BackupCodec.isCoverName(name) -> {
                            val file = File(folder, name.removePrefix(BackupCodec.COVER_DIR))
                            file.outputStream().use { copy(zip, it, MAX_COVER_BYTES) }
                            covers[name] = file
                        }
                        else -> throw BackupException("unknown entry")
                    }
                }
            } catch (e: java.util.zip.ZipException) {
                throw BackupException("damaged zip: ${e.message}")
            }
            val doc = BackupCodec.decode(text ?: throw BackupException("not a backup file"))
            BackupCodec.validate(doc, covers.keys)
            return BackupArchive(doc, covers)
        }
    }
}
