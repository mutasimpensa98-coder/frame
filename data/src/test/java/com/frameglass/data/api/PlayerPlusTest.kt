package com.frameglass.data.api

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.frameglass.data.backup.BackupSettings
import com.frameglass.data.repo.SettingsPrefs
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The player plus settings of 2026-11-29: the button rules, the settings file and the backup. */
class PlayerPlusTest {
    private val subtitles = PlayerButton.SUBTITLES
    private val audio = PlayerButton.AUDIO
    private val speed = PlayerButton.SPEED
    private val fit = PlayerButton.FIT
    private val episodes = PlayerButton.EPISODES
    private val screenshot = PlayerButton.SCREENSHOT
    private val sleep = PlayerButton.SLEEP
    private val loop = PlayerButton.AB_LOOP
    private val rotate = PlayerButton.ROTATE
    private val repeat = PlayerButton.REPEAT
    private val shuffle = PlayerButton.SHUFFLE
    private val queue = PlayerButton.QUEUE
    private val buttonsKey = stringPreferencesKey("playerButtons")
    private val equaliserKey = stringPreferencesKey("equaliser")

    @Test
    fun theDefaultRowIsTheRowThePlayerAlwaysHad() {
        assertEquals(listOf(subtitles, audio, speed, fit, episodes), PlayerButtons.Default)
        assertEquals(PlayerButtons.Default, AppSettings().playerButtonRow())
        assertEquals(PlayerButtons.DefaultOrder, AppSettings().playerButtonOrder())
        assertNull(AppSettings().playerButtons)
        // What the default row hides and was a row of More already needs no row of its own there. Repeat, shuffle
        // and the queue (2026-11-29) never were rows of More, so they are until the owner makes them buttons.
        assertEquals(listOf(repeat, shuffle, queue), PlayerButtons.inMore(null))
    }

    @Test
    fun theOrderAndTheSwitchesAreKeptApart() {
        val order = listOf(speed, subtitles, audio, fit, episodes, screenshot, sleep, loop, rotate, repeat, shuffle, queue)
        val set = AppSettings().withPlayerButtonOrder(order)
        assertEquals("speed,subtitles,audio,fit,episodes,-screenshot,-sleep,-abloop,-rotate,-repeat,-shuffle,-queue", set.playerButtons)
        assertEquals(listOf(speed, subtitles, audio, fit, episodes), set.playerButtonRow())
        val withShot = set.withPlayerButtons(PlayerButtons.toggle(set.playerButtonRow(), screenshot, on = true, set.playerButtonOrder()))
        assertEquals(listOf(speed, subtitles, audio, fit, episodes, screenshot), withShot.playerButtonRow())
        val noAudio = withShot.withPlayerButtons(PlayerButtons.toggle(withShot.playerButtonRow(), audio, on = false, withShot.playerButtonOrder()))
        assertEquals(listOf(speed, subtitles, fit, episodes, screenshot), noAudio.playerButtonRow())
        // A button that is off keeps its place, so it comes back there.
        assertEquals(order, noAudio.playerButtonOrder())
    }

    @Test
    fun aButtonTurnedOffIsReachableFromMore() {
        val set = AppSettings().withPlayerButtons(listOf(fit, sleep))
        assertEquals(listOf(fit, sleep), set.playerButtonRow())
        // The four that were always rows of More stay there; the rest join More while they are off.
        assertEquals(listOf(subtitles, audio, speed, episodes, repeat, shuffle, queue), PlayerButtons.inMore(set.playerButtons))
        // Every button can go, because More holds them all then.
        val none = AppSettings().withPlayerButtons(emptyList())
        assertEquals(emptyList<PlayerButton>(), none.playerButtonRow())
        assertEquals(listOf(subtitles, audio, speed, fit, episodes, repeat, shuffle, queue), PlayerButtons.inMore(none.playerButtons))
        for (button in PlayerButton.entries) {
            assertTrue(button.name, button.alwaysInMore || button in PlayerButtons.inMore(none.playerButtons))
        }
    }

    @Test
    fun aButtonTheValueDoesNotNameTakesItsDefaultState() {
        // As a value written by a build that knew fewer buttons: the missing ones come back as they would by default.
        // Each missing button goes after the nearest one the default order has before it.
        assertEquals(listOf(audio, speed, fit, episodes, subtitles), PlayerButtons.parse("audio,subtitles"))
        assertEquals(listOf(subtitles, audio, speed, fit, episodes), PlayerButtons.parse("fit,-sleep"))
        assertEquals(
            "audio,speed,fit,episodes,-screenshot,-sleep,-abloop,-rotate,-repeat,-shuffle,-queue,subtitles",
            PlayerButtons.normalise("audio,subtitles"),
        )
    }

    @Test
    fun unknownIdsAreSkippedAndADamagedValueIsTheDefault() {
        assertEquals(listOf(subtitles, audio, speed, fit, episodes), PlayerButtons.parse("cast,subtitles"))
        for (damaged in listOf("", ",", "cast", "  ", "-cast,pip")) {
            assertEquals(damaged, PlayerButtons.Default, PlayerButtons.parse(damaged))
            assertNull(damaged, PlayerButtons.normalise(damaged))
        }
        // A button named twice keeps its first place.
        assertEquals(PlayerButtons.order("rotate,subtitles"), PlayerButtons.order("rotate,subtitles,rotate"))
    }

    @Test
    fun aMoveChangesTheOrderAndNothingElse() {
        val order = PlayerButtons.DefaultOrder
        assertEquals(listOf(audio, speed, subtitles) + order.drop(3), PlayerButtons.moved(order, 0, 2))
        assertEquals(order, PlayerButtons.moved(order, 2, 2))
        assertEquals(order, PlayerButtons.moved(order, -1, 2))
        assertEquals(order, PlayerButtons.moved(order, 0, order.size))
        val set = AppSettings().withPlayerButtonOrder(PlayerButtons.moved(order, 8, 0))
        assertEquals(rotate, set.playerButtonOrder().first())
        assertEquals(PlayerButtons.Default, set.playerButtonRow())
    }

    @Test
    fun anOrderIsCompletedWithEveryButtonOnce() {
        assertEquals(PlayerButtons.DefaultOrder, PlayerButtons.complete(emptyList()))
        assertEquals(PlayerButtons.DefaultOrder, PlayerButtons.complete(PlayerButtons.DefaultOrder + audio))
        assertEquals(
            listOf(subtitles, rotate, repeat, shuffle, queue, audio, speed, fit, episodes, screenshot, sleep, loop),
            PlayerButtons.complete(listOf(rotate, audio)),
        )
    }

    @Test
    fun afterVideoEndsReadsOnlyItsOwnNames() {
        assertEquals(AfterVideoEnds.NOTHING, AppSettings().afterVideoEnds)
        assertEquals(AfterVideoEnds.OFFER_DELETE, AfterVideoEnds.parse("OFFER_DELETE"))
        assertNull(AfterVideoEnds.parse("offer_delete"))
        assertNull(AfterVideoEnds.parse(null))
    }

    @Test
    fun anEqualiserChoiceRoundTripsAndOnlyFitsItsOwnDevice() {
        assertNull(EqualiserChoice.parse(null))
        assertEquals(EqualiserChoice(preset = "Rock"), EqualiserChoice.parse("preset:Rock"))
        assertEquals(EqualiserChoice(bands = listOf(300, 0, -150, 0, 600)), EqualiserChoice.parse("bands:300,0,-150,0,600"))
        assertEquals("bands:300,0,-150", EqualiserChoice.normalise(" bands:300, 0 ,-150".trim()))
        for (damaged in listOf("", "preset:", "bands:", "bands:1,x", "rock", "bands:,")) {
            assertNull(damaged, EqualiserChoice.parse(damaged))
        }
        val custom = EqualiserChoice(bands = listOf(-2000, 0, 2000))
        assertEquals(listOf(-1500, 0, 1500), EqualiserChoice.levelsFor(custom, 3, -1500, 1500))
        assertNull(EqualiserChoice.levelsFor(custom, 5, -1500, 1500))
        assertNull(EqualiserChoice.levelsFor(EqualiserChoice(preset = "Rock"), 3, -1500, 1500))
        val set = AppSettings().withEqualiser(EqualiserChoice(preset = "Jazz"))
        assertEquals("preset:Jazz", set.equaliser)
        assertEquals(EqualiserChoice(preset = "Jazz"), set.equaliserChoice())
        assertNull(set.withEqualiser(null).equaliser)
    }

    private fun chosen() = AppSettings()
        .withPlayerButtonOrder(listOf(rotate, fit, subtitles))
        .withPlayerButtons(listOf(rotate, audio))
        .withEqualiser(EqualiserChoice(bands = listOf(100, -200, 300)))
        .copy(keepVolumeBoost = true, evenLoudness = true, afterVideoEnds = AfterVideoEnds.OFFER_DELETE, equaliserOn = true)
        .copy(playerClock = false)

    @Test
    fun theSettingsFileRoundTrips() {
        val file = mutablePreferencesOf()
        SettingsPrefs.write(file, chosen())
        assertEquals(chosen(), SettingsPrefs.read(file))
        assertEquals("rotate,-repeat,-shuffle,-queue,-fit,-episodes,-screenshot,-sleep,-abloop,-subtitles,audio,-speed", file[buttonsKey])
        assertEquals("bands:100,-200,300", file[equaliserKey])
    }

    @Test
    fun anInstallFromBeforeTheSettingsReadsTheDefaultsAndWritesNoChoiceKey() {
        val file = mutablePreferencesOf()
        SettingsPrefs.write(file, AppSettings(cinemaMode = true))
        for (name in listOf("playerButtons", "equaliser", "afterVideoEnds")) file.remove(stringPreferencesKey(name))
        for (name in listOf("keepVolumeBoost", "evenLoudness", "equaliserOn", "playerClock")) file.remove(booleanPreferencesKey(name))
        val read = SettingsPrefs.read(file)
        assertEquals(AppSettings(cinemaMode = true), read)
        SettingsPrefs.write(file, read)
        assertFalse(file.contains(buttonsKey))
        assertFalse(file.contains(equaliserKey))
    }

    @Test
    fun damagedKeysAreTheDefaults() {
        val file = mutablePreferencesOf()
        SettingsPrefs.write(file, AppSettings())
        file[buttonsKey] = "nowhere,,"
        file[equaliserKey] = "bands:loud"
        file[stringPreferencesKey("afterVideoEnds")] = "EXPLODE"
        val read = SettingsPrefs.read(file)
        assertNull(read.playerButtons)
        assertNull(read.equaliser)
        assertEquals(AfterVideoEnds.NOTHING, read.afterVideoEnds)
    }

    @Test
    fun theBackupCarriesEverything() {
        val back = BackupSettings.from(chosen()).toAppSettings(fontExists = false, AppSettings())
        assertEquals(chosen(), back)
    }

    @Test
    fun aBackupWrittenBeforeTheSettingsKeepsWhatThePhoneHolds() {
        val json = Json { encodeDefaults = true }
        val older = json.encodeToString(BackupSettings.serializer(), BackupSettings.from(AppSettings()))
            .replace(Regex(""","(playerButtons|keepVolumeBoost|evenLoudness|afterVideoEnds|equaliserOn|equaliser|playerClock)":[^,}]*"""), "")
        for (name in listOf("playerButtons", "keepVolumeBoost", "evenLoudness", "afterVideoEnds", "equaliserOn", "\"equaliser\"", "playerClock")) {
            assertFalse(name, name in older)
        }
        val saved = json.decodeFromString(BackupSettings.serializer(), older)
        val onPhone = chosen()
        val back = saved.toAppSettings(fontExists = false, onPhone)
        assertEquals(onPhone.playerButtons, back.playerButtons)
        assertEquals(onPhone.keepVolumeBoost, back.keepVolumeBoost)
        assertEquals(onPhone.evenLoudness, back.evenLoudness)
        assertEquals(onPhone.afterVideoEnds, back.afterVideoEnds)
        assertEquals(onPhone.equaliserOn, back.equaliserOn)
        assertEquals(onPhone.equaliser, back.equaliser)
        assertEquals(onPhone.playerClock, back.playerClock)
    }

    @Test
    fun aBackupOfTheDefaultsRestoresTheSwitchesAndKeepsTheUnchosenStrings() {
        // The owner never changed the buttons or the equaliser there, so the phone's own choice of them stays.
        val back = BackupSettings.from(AppSettings()).toAppSettings(fontExists = false, chosen())
        assertEquals(chosen().playerButtons, back.playerButtons)
        assertEquals(chosen().equaliser, back.equaliser)
        assertFalse(back.keepVolumeBoost)
        assertFalse(back.equaliserOn)
        assertEquals(AfterVideoEnds.NOTHING, back.afterVideoEnds)
        assertTrue(back.playerClock)
    }

    @Test
    fun aBackupWithValuesThisBuildCannotReadKeepsThePhones() {
        val saved = BackupSettings.from(AppSettings()).copy(playerButtons = "cast", afterVideoEnds = "LATER", equaliser = "bands:x")
        val back = saved.toAppSettings(fontExists = false, chosen())
        assertEquals(chosen().playerButtons, back.playerButtons)
        assertEquals(chosen().afterVideoEnds, back.afterVideoEnds)
        assertEquals(chosen().equaliser, back.equaliser)
    }

    @Test
    fun aDefaultIsNotFrozenIntoTheSettingsFile() {
        // Saving any setting must not write the defaults of the others, or a default changed later never reaches this phone.
        val file = mutablePreferencesOf()
        SettingsPrefs.write(file, AppSettings(cinemaMode = true))
        for (name in listOf("keepVolumeBoost", "evenLoudness", "equaliserOn", "playerClock")) {
            assertFalse(name, file.contains(booleanPreferencesKey(name)))
        }
        assertFalse(file.contains(stringPreferencesKey("afterVideoEnds")))
        // What the owner chose is written, read back, and removed again when it returns to the default.
        val chosen = AppSettings(keepVolumeBoost = true, equaliserOn = true, afterVideoEnds = AfterVideoEnds.OFFER_DELETE, playerClock = false)
        SettingsPrefs.write(file, chosen)
        assertEquals(chosen, SettingsPrefs.read(file))
        assertEquals(false, file[booleanPreferencesKey("playerClock")])
        SettingsPrefs.write(file, AppSettings())
        assertFalse(file.contains(booleanPreferencesKey("keepVolumeBoost")))
        assertFalse(file.contains(booleanPreferencesKey("playerClock")))
        assertFalse(file.contains(stringPreferencesKey("afterVideoEnds")))
        assertEquals(AppSettings(), SettingsPrefs.read(file))
    }
}
