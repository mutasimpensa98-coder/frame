package com.frameglass.data.api

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.frameglass.data.backup.BackupSettings
import com.frameglass.data.repo.SettingsPrefs
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The colours settings of 2026-12-05: the gradient theme names, the glow, and the switch that was "Cover tint". */
class ColoursTest {
    private val glowKey = booleanPreferencesKey("glow")
    private val themeKey = stringPreferencesKey("theme")
    private val gradients = listOf(ThemeId.INDIGO, ThemeId.SUNSET, ThemeId.OCEAN, ThemeId.EMERALD, ThemeId.AURORA)

    @Test
    fun theGlowIsOnUntilTheOwnerTurnsItOff() {
        assertTrue(AppSettings().glow)
        assertTrue(SettingsPrefs.read(mutablePreferencesOf()).glow)
    }

    @Test
    fun theSettingsFileRoundTrips() {
        val file = mutablePreferencesOf()
        val chosen = AppSettings(glow = false, coverTint = true, theme = ThemeId.SUNSET)
        SettingsPrefs.write(file, chosen)
        assertEquals(chosen, SettingsPrefs.read(file))
        assertEquals(false, file[glowKey])
    }

    @Test
    fun aDefaultIsNotFrozenIntoTheSettingsFile() {
        // Saving any setting must not write the default of the glow, or a default changed later never reaches this phone.
        val file = mutablePreferencesOf()
        SettingsPrefs.write(file, AppSettings(cinemaMode = true))
        assertFalse(file.contains(glowKey))
        SettingsPrefs.write(file, AppSettings(glow = false))
        assertTrue(file.contains(glowKey))
        SettingsPrefs.write(file, AppSettings())
        assertFalse(file.contains(glowKey))
        assertEquals(AppSettings(), SettingsPrefs.read(file))
    }

    @Test
    fun coloursFollowTheCoverIsTheSwitchThatWasCoverTint() {
        // The same key and the same value, so the owner's choice came through the change of name.
        val before = mutablePreferencesOf().apply { this[booleanPreferencesKey("coverTint")] = true }
        assertTrue(SettingsPrefs.read(before).coverTint)
        val file = mutablePreferencesOf()
        SettingsPrefs.write(file, AppSettings(coverTint = true))
        assertEquals(true, file[booleanPreferencesKey("coverTint")])
        assertFalse(AppSettings().coverTint)
    }

    @Test
    fun everyGradientThemeIsStoredByItsNameAndReadBack() {
        assertEquals(listOf("INDIGO", "SUNSET", "OCEAN", "EMERALD", "AURORA"), gradients.map { it.name })
        for (theme in gradients) {
            val file = mutablePreferencesOf()
            SettingsPrefs.write(file, AppSettings(theme = theme))
            assertEquals(theme.name, file[themeKey])
            assertEquals(theme, SettingsPrefs.read(file).theme)
        }
        // The names the first eight themes and the custom one were stored under are the ones they still have.
        assertEquals(
            listOf("BLACK", "PURE_BLACK", "MIDNIGHT", "VIOLET", "FOREST", "COFFEE", "LIGHT", "PAPER"),
            ThemeId.entries.map { it.name }.take(8),
        )
        assertEquals(ThemeId.CUSTOM, ThemeId.valueOf("CUSTOM"))
    }

    @Test
    fun aThemeNameThisBuildDoesNotKnowIsTheDefaultTheme() {
        // What a build from before the gradient themes does with "INDIGO", and what this one does with a later name.
        val file = mutablePreferencesOf()
        SettingsPrefs.write(file, AppSettings(theme = ThemeId.OCEAN, followSystem = true, accent = AccentColor.RED))
        file[themeKey] = "NEBULA"
        val read = SettingsPrefs.read(file)
        assertEquals(ThemeId.DEFAULT, read.theme)
        // Nothing else of the look is lost with it.
        assertTrue(read.followSystem)
        assertEquals(AccentColor.RED, read.accent)
    }

    @Test
    fun theBackupCarriesTheGlowAndTheGradientThemes() {
        for (theme in gradients) {
            val chosen = AppSettings(glow = false, coverTint = true, theme = theme)
            assertEquals(chosen, BackupSettings.from(chosen).toAppSettings(fontExists = false, AppSettings()))
        }
        val on = BackupSettings.from(AppSettings()).toAppSettings(fontExists = false, AppSettings(glow = false))
        assertTrue(on.glow)
    }

    @Test
    fun aBackupWrittenBeforeTheGlowKeepsWhatThePhoneHolds() {
        val json = Json { encodeDefaults = true }
        val older = json.encodeToString(BackupSettings.serializer(), BackupSettings.from(AppSettings()))
            .replace(Regex(""","glow":[^,}]*"""), "")
        assertFalse("glow" in older)
        val saved = json.decodeFromString(BackupSettings.serializer(), older)
        assertFalse(saved.toAppSettings(fontExists = false, AppSettings(glow = false)).glow)
        assertTrue(saved.toAppSettings(fontExists = false, AppSettings(glow = true)).glow)
    }
}
