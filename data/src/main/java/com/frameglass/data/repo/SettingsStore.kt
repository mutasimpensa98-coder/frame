package com.frameglass.data.repo

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.frameglass.data.api.AccentColor
import com.frameglass.data.api.ApiKeyKind
import com.frameglass.data.api.AppSettings
import com.frameglass.data.api.AfterVideoEnds
import com.frameglass.data.api.AutoSubtitleMode
import com.frameglass.data.api.BarSections
import com.frameglass.data.api.EqualiserChoice
import com.frameglass.data.api.PlayerButtons
import com.frameglass.data.api.ChipOrder
import com.frameglass.data.api.ColoursKeys
import com.frameglass.data.api.CustomThemeDefaults
import com.frameglass.data.api.FoldersMode
import com.frameglass.data.api.HomeRows
import com.frameglass.data.api.SavedRows
import com.frameglass.data.api.SettingsRepository
import com.frameglass.data.api.ViewPlace
import com.frameglass.data.api.ViewSize
import com.frameglass.data.api.storedViewSize
import com.frameglass.data.api.withViewSize
import com.frameglass.data.logic.CustomThemeValues
import com.frameglass.data.logic.ServiceUse
import com.frameglass.data.logic.ThemeMigration
import com.frameglass.data.secure.KeyVault
import com.frameglass.net.ApiKey
import com.frameglass.net.NetConfig
import com.frameglass.net.ServiceSwitches
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val Context.settingsDataStore by preferencesDataStore(
    name = "settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

private inline fun <reified T : Enum<T>> enumOf(name: String?, fallback: T): T =
    enumValues<T>().firstOrNull { it.name == name } ?: fallback

private object Prefs {
    val online = booleanPreferencesKey("onlineFeatures")
    val doubleTap = intPreferencesKey("doubleTapSeconds")
    val backgroundAudio = booleanPreferencesKey("backgroundAudio")
    val autoPlayNext = booleanPreferencesKey("autoPlayNext")
    val nightAudio = booleanPreferencesKey("nightAudio")
    val subtitleScale = floatPreferencesKey("subtitleScale")
    val subtitleColor = intPreferencesKey("subtitleColor")
    val subtitleBackground = booleanPreferencesKey("subtitleBackground")
    val subtitleFont = stringPreferencesKey("subtitleFontPath")
    val subtitleOffset = floatPreferencesKey("subtitleBottomOffset")
    val scanWholePhone = booleanPreferencesKey("scanWholePhone")
    val scanHidden = booleanPreferencesKey("scanHiddenFolders")
    val scanNomedia = booleanPreferencesKey("scanNomediaFolders")
    val showUnavailable = booleanPreferencesKey("showUnavailable")
    val tmdbBaseUrl = stringPreferencesKey("tmdbBaseUrl")
    /** Written by versions before the ready themes. Read once to migrate, and removed by the next save. */
    val legacyThemeMode = stringPreferencesKey("themeMode")
    val theme = stringPreferencesKey("theme")
    val followSystem = booleanPreferencesKey("followSystem")
    val accent = stringPreferencesKey("accent")
    val customHue = floatPreferencesKey("customHue")
    val customShade = floatPreferencesKey("customShade")
    val customSurface = floatPreferencesKey("customSurface")
    val customAccent = intPreferencesKey("customAccent")
    val coverTint = booleanPreferencesKey("coverTint")
    val cinemaMode = booleanPreferencesKey("cinemaMode")
    val hideUnseenStills = booleanPreferencesKey("hideUnseenStills")
    val sendReleaseName = booleanPreferencesKey("sendReleaseName")
    val sendFileHash = booleanPreferencesKey("sendFileHash")
    val autoSubtitles = stringPreferencesKey("autoSubtitles")
    val vaultLockSeconds = intPreferencesKey("vaultLockSeconds")
    val neverSleeping = booleanPreferencesKey("neverSleepingHintDone")
    val onboarding = booleanPreferencesKey("onboardingDone")
    val tmdbEnabled = booleanPreferencesKey("tmdbEnabled")
    val imdbEnabled = booleanPreferencesKey("imdbEnabled")
    val mediaSignal = stringPreferencesKey("internal.mediaSignal")
    val lastSweepAt = longPreferencesKey("internal.lastSweepAt")
    val clipPassDone = booleanPreferencesKey("internal.clipPassDone")
    val animePassDone = booleanPreferencesKey("internal.animePassDone")
    val imdbPausedUntil = longPreferencesKey("internal.imdbPausedUntil")

    // ---- View sizes (owner request of 2026-11-21). Keep this block last and whole. ----
    /** One key per place, absent until the owner picks a size there. */
    fun view(place: ViewPlace) = stringPreferencesKey(ViewKeys.of(place))
    // ---- End of view sizes. ----

    // ---- Bar sections (owner request of 2026-11-22). One key; keep this block whole. ----
    /** Absent until the owner changes the sections of the tab bar. */
    val barSections = stringPreferencesKey("barSections")
    // ---- End of bar sections. ----

    // ---- Library layout (owner requests of 2026-11-22). Keep this block whole. ----
    /** Both are absent until the owner picks a folders view or moves a chip. */
    val foldersMode = stringPreferencesKey(LayoutKeys.FOLDERS_MODE)
    val libraryChips = stringPreferencesKey(LayoutKeys.LIBRARY_CHIPS)
    // ---- End of library layout. ----

    // ---- Updates (owner request of 2026-11-29). One key; keep this block whole. ----
    /** Absent until the owner moves the switch: the automatic check is on. */
    val updateAutoCheck = booleanPreferencesKey("updateAutoCheck")
    // ---- End of updates. ----
    // ---- Player plus (owner requests of 2026-11-29). Keep this block whole. ----
    /** The two strings are absent until the owner changes the buttons or the equaliser. */
    val playerButtons = stringPreferencesKey(PlayerPlusKeys.PLAYER_BUTTONS)
    val keepVolumeBoost = booleanPreferencesKey(PlayerPlusKeys.KEEP_VOLUME_BOOST)
    val evenLoudness = booleanPreferencesKey(PlayerPlusKeys.EVEN_LOUDNESS)
    val afterVideoEnds = stringPreferencesKey(PlayerPlusKeys.AFTER_VIDEO_ENDS)
    val equaliserOn = booleanPreferencesKey(PlayerPlusKeys.EQUALISER_ON)
    val equaliser = stringPreferencesKey(PlayerPlusKeys.EQUALISER)

    /** Absent until the owner moves the switch: the clock in the player is on. */
    val playerClock = booleanPreferencesKey(PlayerPlusKeys.PLAYER_CLOCK)
    // ---- End of player plus. ----
    // ---- Library plus (owner requests of 2026-11-29). Keep this block whole. ----
    /** Both are absent until the owner changes Home's rows or saves a row from Library. */
    val homeRows = stringPreferencesKey(LibraryPlusKeys.HOME_ROWS)
    val savedRows = stringPreferencesKey(LibraryPlusKeys.SAVED_ROWS)
    // ---- End of library plus. ----
    // ---- Colours (owner request of 2026-12-05). Keep this block whole. ----
    /** Absent until the owner moves the switch: the glow is on. */
    val glow = booleanPreferencesKey(ColoursKeys.GLOW)

    /** Set once the pass after the update to schema 9 has given every older title its second colour. */
    val secondColoursDone = booleanPreferencesKey("internal.secondColoursDone")
    // ---- End of colours. ----
}

/** The preference names of the player plus settings. A name never changes once a build has shipped with it. */
internal object PlayerPlusKeys {
    const val PLAYER_BUTTONS = "playerButtons"
    const val KEEP_VOLUME_BOOST = "keepVolumeBoost"
    const val EVEN_LOUDNESS = "evenLoudness"
    const val AFTER_VIDEO_ENDS = "afterVideoEnds"
    const val EQUALISER_ON = "equaliserOn"
    const val EQUALISER = "equaliser"
    const val PLAYER_CLOCK = "playerClock"
}

/** The preference names of Library plus. A name never changes once a build has shipped with it. */
internal object LibraryPlusKeys {
    const val HOME_ROWS = "homeRows"
    const val SAVED_ROWS = "savedRows"
}

/** The preference names of the library layout. A name never changes once a build has shipped with it. */
internal object LayoutKeys {
    const val FOLDERS_MODE = "foldersMode"
    const val LIBRARY_CHIPS = "libraryChips"
}

/** The preference names of the view sizes. A name never changes once a build has shipped with it. */
internal object ViewKeys {
    fun of(place: ViewPlace): String = when (place) {
        ViewPlace.LIBRARY -> "viewLibrary"
        ViewPlace.FOLDERS -> "viewFolders"
        ViewPlace.PRIVATE -> "viewPrivate"
        ViewPlace.LISTS -> "viewLists"
    }
}

/** How AppSettings is laid out in the preferences file. Pure, so a round trip is tested without a phone. */
internal object SettingsPrefs {
    fun read(p: Preferences): AppSettings {
        val layout = readLibraryLayout(p, readBar(p, readViews(p, readBase(p))))
        return readColours(p, readLibraryPlus(p, readPlayerPlus(p, readUpdates(p, layout))))
    }

    // ---- Colours (owner request of 2026-12-05): read and written apart from the lists below. ----
    private fun readColours(p: Preferences, s: AppSettings): AppSettings = s.copy(glow = p[Prefs.glow] ?: s.glow)

    /** Written only once it differs from the default, so a default that changes later reaches this phone. */
    private fun writeColours(p: MutablePreferences, s: AppSettings) {
        if (s.glow == AppSettings().glow) p.remove(Prefs.glow) else p[Prefs.glow] = s.glow
    }
    // ---- End of colours. ----

    // ---- Updates (owner request of 2026-11-29): read and written apart from the lists below. ----
    private fun readUpdates(p: Preferences, s: AppSettings): AppSettings =
        s.copy(updateAutoCheck = p[Prefs.updateAutoCheck] ?: AppSettings().updateAutoCheck)

    /** Written only once it differs from the default, so a file the owner never changed keeps no key for it. */
    private fun writeUpdates(p: MutablePreferences, s: AppSettings) {
        if (s.updateAutoCheck == AppSettings().updateAutoCheck) {
            p.remove(Prefs.updateAutoCheck)
        } else {
            p[Prefs.updateAutoCheck] = s.updateAutoCheck
        }
    }
    // ---- End of updates. ----
    // ---- Player plus (owner requests of 2026-11-29): read and written apart from the lists below. ----
    private fun readPlayerPlus(p: Preferences, s: AppSettings): AppSettings = s.copy(
        playerButtons = PlayerButtons.normalise(p[Prefs.playerButtons]),
        keepVolumeBoost = p[Prefs.keepVolumeBoost] ?: s.keepVolumeBoost,
        evenLoudness = p[Prefs.evenLoudness] ?: s.evenLoudness,
        afterVideoEnds = AfterVideoEnds.parse(p[Prefs.afterVideoEnds]) ?: s.afterVideoEnds,
        equaliserOn = p[Prefs.equaliserOn] ?: s.equaliserOn,
        equaliser = EqualiserChoice.normalise(p[Prefs.equaliser]),
        playerClock = p[Prefs.playerClock] ?: s.playerClock,
    )

    private fun writePlayerPlus(p: MutablePreferences, s: AppSettings) {
        val buttons = PlayerButtons.normalise(s.playerButtons)
        if (buttons == null) p.remove(Prefs.playerButtons) else p[Prefs.playerButtons] = buttons
        // Written only once they differ from the default, so a default that changes later reaches this phone.
        val default = AppSettings()
        if (s.keepVolumeBoost == default.keepVolumeBoost) p.remove(Prefs.keepVolumeBoost) else p[Prefs.keepVolumeBoost] = s.keepVolumeBoost
        if (s.evenLoudness == default.evenLoudness) p.remove(Prefs.evenLoudness) else p[Prefs.evenLoudness] = s.evenLoudness
        if (s.afterVideoEnds == default.afterVideoEnds) p.remove(Prefs.afterVideoEnds) else p[Prefs.afterVideoEnds] = s.afterVideoEnds.name
        if (s.equaliserOn == default.equaliserOn) p.remove(Prefs.equaliserOn) else p[Prefs.equaliserOn] = s.equaliserOn
        val equaliser = EqualiserChoice.normalise(s.equaliser)
        if (equaliser == null) p.remove(Prefs.equaliser) else p[Prefs.equaliser] = equaliser
        if (s.playerClock == default.playerClock) p.remove(Prefs.playerClock) else p[Prefs.playerClock] = s.playerClock
    }
    // ---- End of player plus. ----
    // ---- Library plus (owner requests of 2026-11-29): read and written apart from the lists below. ----
    private fun readLibraryPlus(p: Preferences, s: AppSettings): AppSettings {
        val saved = SavedRows.decode(p[Prefs.savedRows])
        // The order names saved rows by id, so it is read against the rows that are there.
        return s.copy(savedRows = saved, homeRows = HomeRows.normalise(p[Prefs.homeRows], saved.orEmpty()))
    }

    private fun writeLibraryPlus(p: MutablePreferences, s: AppSettings) {
        val saved = s.savedRows?.takeIf { it.isNotEmpty() }
        if (saved == null) p.remove(Prefs.savedRows) else p[Prefs.savedRows] = SavedRows.encode(saved)
        val rows = HomeRows.normalise(s.homeRows, saved.orEmpty())
        if (rows == null) p.remove(Prefs.homeRows) else p[Prefs.homeRows] = rows
    }
    // ---- End of library plus. ----

    // ---- View sizes (owner request of 2026-11-21): read and written apart from the lists below. ----
    private fun readViews(p: Preferences, s: AppSettings): AppSettings =
        ViewPlace.entries.fold(s) { settings, place -> settings.withViewSize(place, ViewSize.parse(p[Prefs.view(place)])) }

    private fun writeViews(p: MutablePreferences, s: AppSettings) {
        for (place in ViewPlace.entries) {
            val size = s.storedViewSize(place)
            if (size == null) p.remove(Prefs.view(place)) else p[Prefs.view(place)] = size.name
        }
    }
    // ---- End of view sizes. ----

    // ---- Bar sections (owner request of 2026-11-22): read and written apart from the lists below. ----
    private fun readBar(p: Preferences, s: AppSettings): AppSettings =
        s.copy(barSections = BarSections.normalise(p[Prefs.barSections]))

    private fun writeBar(p: MutablePreferences, s: AppSettings) {
        val sections = BarSections.normalise(s.barSections)
        if (sections == null) p.remove(Prefs.barSections) else p[Prefs.barSections] = sections
    }
    // ---- End of bar sections. ----

    // ---- Library layout (owner requests of 2026-11-22): read and written apart from the lists below. ----
    private fun readLibraryLayout(p: Preferences, s: AppSettings): AppSettings = s.copy(
        foldersMode = FoldersMode.parse(p[Prefs.foldersMode]),
        libraryChips = ChipOrder.parse(p[Prefs.libraryChips]),
    )

    private fun writeLibraryLayout(p: MutablePreferences, s: AppSettings) {
        val mode = s.foldersMode
        if (mode == null) p.remove(Prefs.foldersMode) else p[Prefs.foldersMode] = mode.name
        val chips = s.libraryChips?.takeIf { it.isNotEmpty() }
        if (chips == null) p.remove(Prefs.libraryChips) else p[Prefs.libraryChips] = ChipOrder.encode(chips)
    }
    // ---- End of library layout. ----

    private fun readBase(p: Preferences): AppSettings {
        val d = AppSettings()
        // No theme key means the file was last written before the ready themes, or never: the old choice is migrated.
        val stored = p[Prefs.theme]
        val (theme, followSystem) = if (stored == null) {
            ThemeMigration.theme(p[Prefs.legacyThemeMode])
        } else {
            enumOf(stored, d.theme) to (p[Prefs.followSystem] ?: d.followSystem)
        }
        val accent = if (stored == null) ThemeMigration.accent(p[Prefs.accent]) else enumOf(p[Prefs.accent], d.accent)
        return AppSettings(
            onlineFeatures = p[Prefs.online] ?: d.onlineFeatures,
            doubleTapSeconds = p[Prefs.doubleTap] ?: d.doubleTapSeconds,
            backgroundAudio = p[Prefs.backgroundAudio] ?: d.backgroundAudio,
            autoPlayNext = p[Prefs.autoPlayNext] ?: d.autoPlayNext,
            nightAudio = p[Prefs.nightAudio] ?: d.nightAudio,
            subtitleScale = p[Prefs.subtitleScale] ?: d.subtitleScale,
            subtitleColor = p[Prefs.subtitleColor] ?: d.subtitleColor,
            subtitleBackground = p[Prefs.subtitleBackground] ?: d.subtitleBackground,
            subtitleFontPath = p[Prefs.subtitleFont],
            subtitleBottomOffset = p[Prefs.subtitleOffset] ?: d.subtitleBottomOffset,
            scanWholePhone = p[Prefs.scanWholePhone] ?: d.scanWholePhone,
            scanHiddenFolders = p[Prefs.scanHidden] ?: d.scanHiddenFolders,
            scanNomediaFolders = p[Prefs.scanNomedia] ?: d.scanNomediaFolders,
            showUnavailable = p[Prefs.showUnavailable] ?: d.showUnavailable,
            tmdbBaseUrl = p[Prefs.tmdbBaseUrl] ?: d.tmdbBaseUrl,
            theme = theme,
            followSystem = followSystem,
            accent = accent,
            customHue = CustomThemeValues.hue(p[Prefs.customHue]),
            customShade = CustomThemeValues.unit(p[Prefs.customShade], d.customShade),
            customSurface = CustomThemeValues.unit(p[Prefs.customSurface], d.customSurface),
            customAccent = CustomThemeValues.accent(p[Prefs.customAccent]),
            coverTint = p[Prefs.coverTint] ?: d.coverTint,
            cinemaMode = p[Prefs.cinemaMode] ?: d.cinemaMode,
            hideUnseenStills = p[Prefs.hideUnseenStills] ?: d.hideUnseenStills,
            sendReleaseName = p[Prefs.sendReleaseName] ?: d.sendReleaseName,
            sendFileHash = p[Prefs.sendFileHash] ?: d.sendFileHash,
            autoSubtitles = AutoSubtitleMode.parse(p[Prefs.autoSubtitles]),
            vaultLockSeconds = p[Prefs.vaultLockSeconds] ?: d.vaultLockSeconds,
            neverSleepingHintDone = p[Prefs.neverSleeping] ?: d.neverSleepingHintDone,
            onboardingDone = p[Prefs.onboarding] ?: d.onboardingDone,
            tmdbEnabled = p[Prefs.tmdbEnabled] ?: d.tmdbEnabled,
            imdbEnabled = p[Prefs.imdbEnabled] ?: d.imdbEnabled,
        )
    }

    fun write(p: MutablePreferences, s: AppSettings) {
        p[Prefs.online] = s.onlineFeatures
        p[Prefs.doubleTap] = s.doubleTapSeconds
        p[Prefs.backgroundAudio] = s.backgroundAudio
        p[Prefs.autoPlayNext] = s.autoPlayNext
        p[Prefs.nightAudio] = s.nightAudio
        p[Prefs.subtitleScale] = s.subtitleScale
        p[Prefs.subtitleColor] = s.subtitleColor
        p[Prefs.subtitleBackground] = s.subtitleBackground
        val font = s.subtitleFontPath
        if (font == null) p.remove(Prefs.subtitleFont) else p[Prefs.subtitleFont] = font
        p[Prefs.subtitleOffset] = s.subtitleBottomOffset
        p[Prefs.scanWholePhone] = s.scanWholePhone
        p[Prefs.scanHidden] = s.scanHiddenFolders
        p[Prefs.scanNomedia] = s.scanNomediaFolders
        p[Prefs.showUnavailable] = s.showUnavailable
        p[Prefs.tmdbBaseUrl] = s.tmdbBaseUrl
        p.remove(Prefs.legacyThemeMode)
        p[Prefs.theme] = s.theme.name
        p[Prefs.followSystem] = s.followSystem
        p[Prefs.accent] = s.accent.name
        p[Prefs.customHue] = CustomThemeValues.hue(s.customHue)
        p[Prefs.customShade] = CustomThemeValues.unit(s.customShade, CustomThemeDefaults.SHADE)
        p[Prefs.customSurface] = CustomThemeValues.unit(s.customSurface, CustomThemeDefaults.SURFACE)
        p[Prefs.customAccent] = CustomThemeValues.accent(s.customAccent)
        p[Prefs.coverTint] = s.coverTint
        p[Prefs.cinemaMode] = s.cinemaMode
        p[Prefs.hideUnseenStills] = s.hideUnseenStills
        p[Prefs.sendReleaseName] = s.sendReleaseName
        p[Prefs.sendFileHash] = s.sendFileHash
        p[Prefs.autoSubtitles] = s.autoSubtitles.name
        p[Prefs.vaultLockSeconds] = s.vaultLockSeconds
        p[Prefs.neverSleeping] = s.neverSleepingHintDone
        p[Prefs.onboarding] = s.onboardingDone
        p[Prefs.tmdbEnabled] = s.tmdbEnabled
        p[Prefs.imdbEnabled] = s.imdbEnabled
        writeViews(p, s)
        writeBar(p, s)
        writeLibraryLayout(p, s)
        writeUpdates(p, s)
        writePlayerPlus(p, s)
        writeLibraryPlus(p, s)
        writeColours(p, s)
    }
}

internal class SettingsStore(
    private val context: Context,
    private val vault: KeyVault,
) : SettingsRepository {
    private val store get() = context.settingsDataStore

    /** Set by the wiring: Online turned on should start matching. */
    @Volatile
    var onMetadataEnabled: () -> Unit = {}

    /**
     * Set by the wiring: a service switch moved, Online came on, or a key was saved. The flags say which service just
     * came into use under ServiceUse, so what waited for it is queued. A switch never changes a saved key.
     */
    @Volatile
    var onServicesChanged: (tmdbOn: Boolean, imdbOn: Boolean) -> Unit = { _, _ -> }

    /**
     * Set by NetConfigImpl. It runs with the saved settings before any other callback, so the queue those callbacks
     * start routes by the new switches and not by a copy the flow has not delivered yet.
     */
    @Volatile
    var onSaved: (AppSettings) -> Unit = {}

    /** Set by the wiring: a setting that changes where the search goes needs a scan. */
    @Volatile
    var onScanScopeChanged: () -> Unit = {}

    override val settings: Flow<AppSettings> = store.data.map(SettingsPrefs::read).distinctUntilChanged()

    suspend fun current(): AppSettings = settings.first()

    override suspend fun update(change: (AppSettings) -> AppSettings) {
        var enabled = false
        var scopeChanged = false
        var switched = false
        var cameOn = false to false
        val saved = store.edit { p ->
            val old = SettingsPrefs.read(p)
            val new = change(old)
            enabled = new.onlineFeatures && !old.onlineFeatures
            scopeChanged = new.scanWholePhone != old.scanWholePhone || new.scanHiddenFolders != old.scanHiddenFolders ||
                new.scanNomediaFolders != old.scanNomediaFolders
            cameOn = ServiceUse.cameOn(old, new)
            switched = new.tmdbEnabled != old.tmdbEnabled || new.imdbEnabled != old.imdbEnabled
            SettingsPrefs.write(p, new)
        }
        onSaved(SettingsPrefs.read(saved))
        if (switched || cameOn.first || cameOn.second) {
            onServicesChanged(cameOn.first, cameOn.second)
        } else if (enabled) {
            onMetadataEnabled()
        }
        if (scopeChanged) onScanScopeChanged()
    }

    override fun hasKey(kind: ApiKeyKind): Flow<Boolean> = vault.has(kind.toNet())

    override suspend fun setKey(kind: ApiKeyKind, value: String?) {
        vault.write(kind.toNet(), value)
        if (value.isNullOrBlank()) return
        // Subtitle keys work on the next tap, and nothing in the metadata queue waits for them. A key saved under a
        // switch that is off, or with Online off, starts nothing: turning it on does that.
        val s = current()
        when (kind) {
            ApiKeyKind.TMDB -> onServicesChanged(ServiceUse.tmdb(s), false)
            ApiKeyKind.OMDB -> onServicesChanged(false, ServiceUse.imdb(s))
            else -> Unit
        }
    }

    suspend fun mediaSignal(): String? = store.data.first()[Prefs.mediaSignal]

    suspend fun setMediaSignal(value: String) {
        store.edit { it[Prefs.mediaSignal] = value }
    }

    suspend fun secondColoursDone(): Boolean = store.data.first()[Prefs.secondColoursDone] == true

    suspend fun setSecondColoursDone() {
        store.edit { it[Prefs.secondColoursDone] = true }
    }

    suspend fun lastSweepAt(): Long = store.data.first()[Prefs.lastSweepAt] ?: 0

    suspend fun setLastSweepAt(value: Long) {
        store.edit { it[Prefs.lastSweepAt] = value }
    }

    suspend fun clipPassDone(): Boolean = store.data.first()[Prefs.clipPassDone] == true

    suspend fun setClipPassDone() {
        store.edit { it[Prefs.clipPassDone] = true }
    }

    /** The moment OMDb's daily allowance comes back, or 0 when it is not spent. */
    suspend fun imdbPausedUntil(): Long = store.data.first()[Prefs.imdbPausedUntil] ?: 0

    suspend fun setImdbPausedUntil(value: Long) {
        store.edit { it[Prefs.imdbPausedUntil] = value }
    }

    suspend fun animePassDone(): Boolean = store.data.first()[Prefs.animePassDone] == true

    suspend fun setAnimePassDone() {
        store.edit { it[Prefs.animePassDone] = true }
    }

    private fun ApiKeyKind.toNet(): ApiKey = ApiKey.valueOf(name)
}

/** Reads are synchronous for :net, so this keeps the last settings in memory. It stays offline until they load. */
internal class NetConfigImpl(
    scope: CoroutineScope,
    settings: SettingsStore,
    private val vault: KeyVault,
) : NetConfig, ServiceSwitches {
    private val loaded = CompletableDeferred<Unit>()

    @Volatile
    private var current: AppSettings? = null

    init {
        settings.onSaved = { current = it }
        scope.launch {
            settings.settings.collect {
                current = it
                loaded.complete(Unit)
            }
        }
    }

    suspend fun awaitLoaded() {
        loaded.await()
        vault.awaitLoaded()
    }

    override fun key(kind: ApiKey): String? = vault.read(kind)
    override val tmdbBaseUrl: String get() = current?.tmdbBaseUrl ?: AppSettings().tmdbBaseUrl
    override val onlineEnabled: Boolean get() = current?.onlineFeatures == true
    override val tmdbEnabled: Boolean get() = current?.tmdbEnabled == true
    override val imdbEnabled: Boolean get() = current?.imdbEnabled == true

    /** TMDB can answer now: Online on, its switch on and a key saved. Matching goes to OMDb otherwise. */
    val tmdbUsable: Boolean get() = current?.let(::tmdbUsableIn) == true
    val omdbUsable: Boolean get() = current?.let(::omdbUsableIn) == true

    fun tmdbUsableIn(s: AppSettings): Boolean = ServiceUse.tmdb(s) && key(ApiKey.TMDB) != null

    fun omdbUsableIn(s: AppSettings): Boolean = ServiceUse.imdb(s) && key(ApiKey.OMDB) != null
}
