package com.frameglass.data.repo

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.frameglass.data.api.AppSettings
import com.frameglass.data.backup.BackupSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The automatic update check (owner request of 2026-11-29) in the settings file and in a backup. */
class UpdateSettingsTest {
    private val key = booleanPreferencesKey("updateAutoCheck")

    @Test
    fun theCheckIsOnByDefaultAndWritesNoKeyThen() {
        assertTrue(AppSettings().updateAutoCheck)
        val file = mutablePreferencesOf()
        SettingsPrefs.write(file, AppSettings())
        assertNull(file[key])
        assertTrue(SettingsPrefs.read(file).updateAutoCheck)
    }

    @Test
    fun turnedOffItStaysOff() {
        val file = mutablePreferencesOf()
        SettingsPrefs.write(file, AppSettings(updateAutoCheck = false))
        assertEquals(false, file[key])
        assertFalse(SettingsPrefs.read(file).updateAutoCheck)
        SettingsPrefs.write(file, AppSettings())
        assertNull(file[key])
    }

    @Test
    fun aBackupCarriesTheSwitch() {
        val off = AppSettings(updateAutoCheck = false)
        val saved = BackupSettings.from(off)
        assertEquals(false, saved.updateAutoCheck)
        assertFalse(saved.toAppSettings(fontExists = false, current = AppSettings()).updateAutoCheck)
    }

    @Test
    fun anOlderBackupKeepsWhatThePhoneHolds() {
        val older = BackupSettings.from(AppSettings()).copy(updateAutoCheck = null)
        val phone = AppSettings(updateAutoCheck = false)
        assertFalse(older.toAppSettings(fontExists = false, current = phone).updateAutoCheck)
    }
}
