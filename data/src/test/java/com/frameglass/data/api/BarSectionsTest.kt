package com.frameglass.data.api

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

/** The sections of the tab bar: the rules, the settings file and the backup. */
class BarSectionsTest {
    private val home = BarSection.HOME
    private val folders = BarSection.FOLDERS
    private val library = BarSection.LIBRARY
    private val search = BarSection.SEARCH
    private val settings = BarSection.SETTINGS
    private val key = stringPreferencesKey("barSections")

    @Test
    fun theDefaultBarHasFoldersAndNoSearch() {
        assertEquals(listOf(home, folders, library, settings), BarSections.Default)
        assertEquals(BarSections.Default, AppSettings().visibleSections())
        assertNull(AppSettings().barSections)
    }

    @Test
    fun nothingStoredIsTheDefault() {
        assertEquals(BarSections.Default, BarSections.parse(null))
        assertNull(BarSections.normalise(null))
    }

    @Test
    fun aStoredChoiceComesBackInTheOrderItWasWrittenIn() {
        assertEquals(listOf(search, home, library), BarSections.parse("search,home,library"))
        assertEquals(listOf(library, search, home), BarSections.parse(" library , search,home "))
        // A section named twice keeps its first place, and the ones not named come back off.
        assertEquals("search,-settings,home,-folders,library", BarSections.normalise("search,home,library,home"))
    }

    @Test
    fun aValueFromBeforeTheOrderComesBackAsItWas() {
        // Written in the default order with only the sections that were on: the same bar, the rest off in place.
        assertEquals(listOf(home, library, search), BarSections.parse("home,library,search"))
        assertEquals(listOf(home, folders, library, search, settings), BarSections.order("home,library,search"))
        assertEquals("home,-folders,library,search,-settings", BarSections.normalise("home,library,search"))
    }

    @Test
    fun theOrderIsKeptAndTheSwitchesDoNotChangeIt() {
        val order = listOf(library, home, folders, search, settings)
        val set = AppSettings().withOrder(order)
        assertEquals("library,home,folders,-search,settings", set.barSections)
        assertEquals(listOf(library, home, folders, settings), set.visibleSections())
        assertEquals(order, set.barOrder())
        // Search turned on takes its own place in that order, not the default one.
        val withSearch = set.withSections(BarSections.toggle(set.visibleSections(), search, on = true, set.barOrder()))
        assertEquals(listOf(library, home, folders, search, settings), withSearch.visibleSections())
        assertEquals(order, withSearch.barOrder())
        // A section that is off keeps its place too, so it comes back where it was.
        val noHome = withSearch.withSections(BarSections.toggle(withSearch.visibleSections(), home, on = false, withSearch.barOrder()))
        assertEquals(listOf(library, folders, search, settings), noHome.visibleSections())
        assertEquals(order, noHome.barOrder())
    }

    @Test
    fun aBuildFromBeforeTheOrderSkipsTheSectionsThatAreOff() {
        // What such a build does with the string: it keeps the ids it knows, which have no minus, in its own order.
        val stored = AppSettings().withOrder(listOf(settings, library, home, folders, search)).withSections(listOf(library, settings)).barSections!!
        assertEquals("settings,library,-home,-folders,-search", stored)
        val known = stored.split(",").mapNotNull { BarSection.of(it.trim()) }
        assertEquals(listOf(settings, library), known)
    }

    @Test
    fun aMoveChangesTheOrderAndNothingElse() {
        val order = BarSections.DefaultOrder
        assertEquals(listOf(folders, library, home, search, settings), BarSections.moved(order, 0, 2))
        assertEquals(listOf(settings, home, folders, library, search), BarSections.moved(order, 4, 0))
        assertEquals(order, BarSections.moved(order, 1, 1))
        assertEquals(order, BarSections.moved(order, -1, 2))
        assertEquals(order, BarSections.moved(order, 0, 5))
        // The section that moved stays on or off as it was.
        val set = AppSettings().withOrder(BarSections.moved(order, 3, 0))
        assertEquals(listOf(home, folders, library, settings), set.visibleSections())
        assertEquals(search, set.barOrder().first())
    }

    @Test
    fun anOrderIsCompletedWithEverySectionOnce() {
        assertEquals(BarSections.DefaultOrder, BarSections.complete(emptyList()))
        // With nothing named before them, the missing sections go first.
        assertEquals(listOf(home, folders, library, search, settings), BarSections.complete(listOf(settings)))
        assertEquals(listOf(library, search, settings, home, folders), BarSections.complete(listOf(library, home)))
        assertEquals(BarSections.DefaultOrder, BarSections.complete(BarSections.DefaultOrder + home))
    }

    @Test
    fun everySetWithAContentSectionRoundTrips() {
        val all = BarSection.entries
        for (mask in 1 until (1 shl all.size)) {
            val chosen = all.filterIndexed { index, _ -> mask and (1 shl index) != 0 }
            if (chosen.none { it.isContent }) continue
            assertEquals(chosen, BarSections.parse(BarSections.encode(BarSections.DefaultOrder, chosen)))
            val reversed = BarSections.DefaultOrder.reversed()
            assertEquals(reversed.filter { it in chosen }, BarSections.parse(BarSections.encode(reversed, chosen)))
        }
    }

    @Test
    fun anIdThisBuildDoesNotKnowIsSkippedAndTheRestIsKept() {
        assertEquals(listOf(home, settings), BarSections.parse("home,watchlist,settings"))
        assertEquals("home,-folders,-library,-search,settings", BarSections.normalise("home,watchlist,settings"))
        // The stored ids are lower case, and nothing else is one.
        assertEquals(listOf(library), BarSections.parse("HOME,library"))
    }

    @Test
    fun aValueThatLeavesNoContentSectionIsTheDefault() {
        for (damaged in listOf("", ",", "settings", "watchlist", "watchlist,settings", "  ")) {
            assertEquals(damaged, BarSections.Default, BarSections.parse(damaged))
            assertNull(damaged, BarSections.normalise(damaged))
        }
    }

    @Test
    fun settingsMayLeaveTheBarAndTheLastContentSectionMayNot() {
        assertTrue(BarSections.canTurnOff(settings, BarSections.Default))
        assertTrue(BarSections.canTurnOff(settings, listOf(home, settings)))
        assertTrue(BarSections.canTurnOff(home, listOf(home, library)))
        assertFalse(BarSections.canTurnOff(home, listOf(home, settings)))
        assertFalse(BarSections.canTurnOff(library, listOf(library)))
        // A section that is off has nothing to turn off.
        assertFalse(BarSections.canTurnOff(search, BarSections.Default))
    }

    @Test
    fun noSequenceOfSwitchesEmptiesTheBarOfContent() {
        var enabled = BarSections.Default
        for (section in BarSection.entries + BarSection.entries) {
            enabled = BarSections.toggle(enabled, section, on = false)
            assertTrue(enabled.toString(), enabled.any { it.isContent })
        }
        // What is left is one content section, and its switch does not move.
        assertEquals(1, enabled.size)
        assertEquals(enabled, BarSections.toggle(enabled, enabled.single(), on = false))
    }

    @Test
    fun aSwitchTurnedOnTakesItsPlaceInBarOrder() {
        assertEquals(listOf(home, folders, library, search, settings), BarSections.toggle(BarSections.Default, search, on = true))
        assertEquals(listOf(home, library), BarSections.toggle(listOf(library), home, on = true))
        // Turning on what is on changes nothing.
        assertEquals(BarSections.Default, BarSections.toggle(BarSections.Default, home, on = true))
    }

    @Test
    fun theChoiceIsOneKeyInTheSettingsFile() {
        val chosen = AppSettings().withSections(listOf(search, home))
        assertEquals("home,-folders,-library,search,-settings", chosen.barSections)
        val file = mutablePreferencesOf()
        SettingsPrefs.write(file, chosen)
        assertEquals("home,-folders,-library,search,-settings", file[key])
        assertEquals(chosen, SettingsPrefs.read(file))
        assertEquals(listOf(home, search), SettingsPrefs.read(file).visibleSections())
    }

    @Test
    fun anInstallFromBeforeTheSettingOpensOnTheNewDefaultAndWritesNoKey() {
        // What an older version left: its own keys, and none for the bar.
        val file = mutablePreferencesOf()
        SettingsPrefs.write(file, AppSettings(cinemaMode = true))
        file.remove(key)
        val read = SettingsPrefs.read(file)
        assertNull(read.barSections)
        assertEquals(listOf(home, folders, library, settings), read.visibleSections())
        // Saving another setting does not freeze the default into the file.
        SettingsPrefs.write(file, read.copy(coverTint = true))
        assertFalse(file.contains(key))
    }

    @Test
    fun aDamagedKeyIsTheDefaultAndTheNextSaveRemovesIt() {
        val file = mutablePreferencesOf()
        SettingsPrefs.write(file, AppSettings(cinemaMode = true))
        file[key] = "settings,,nowhere"
        val read = SettingsPrefs.read(file)
        assertNull(read.barSections)
        assertTrue(read.cinemaMode)
        SettingsPrefs.write(file, read)
        assertFalse(file.contains(key))
    }

    @Test
    fun theBackupCarriesTheChoice() {
        val chosen = AppSettings().withSections(listOf(folders, library))
        val back = BackupSettings.from(chosen).toAppSettings(fontExists = false, AppSettings())
        assertEquals(chosen, back)
    }

    @Test
    fun theBackupCarriesTheOrder() {
        val chosen = AppSettings().withOrder(listOf(settings, search, library, folders, home))
        val back = BackupSettings.from(chosen).toAppSettings(fontExists = false, AppSettings())
        assertEquals(listOf(settings, library, folders, home), back.visibleSections())
        assertEquals(chosen.barOrder(), back.barOrder())
    }

    @Test
    fun aBackupWrittenBeforeTheOrderComesBackInTheDefaultOrder() {
        val saved = BackupSettings.from(AppSettings()).copy(barSections = "home,library,search")
        val back = saved.toAppSettings(fontExists = false, AppSettings().withOrder(BarSections.DefaultOrder.reversed()))
        assertEquals(listOf(home, library, search), back.visibleSections())
        assertEquals(BarSections.DefaultOrder, back.barOrder())
    }

    @Test
    fun aBackupWrittenBeforeTheSettingKeepsThePhonesBar() {
        val json = Json { encodeDefaults = true }
        val older = json.encodeToString(BackupSettings.serializer(), BackupSettings.from(AppSettings()))
            .replace(Regex(""","barSections":(null|"[a-z,]*")"""), "")
        assertFalse("barSections" in older)
        val saved = json.decodeFromString(BackupSettings.serializer(), older)
        assertNull(saved.barSections)
        val onPhone = AppSettings().withSections(listOf(home, search, settings))
        assertEquals(onPhone.barSections, saved.toAppSettings(fontExists = false, onPhone).barSections)
    }

    @Test
    fun aBackupOfTheDefaultBarAlsoKeepsThePhonesBar() {
        val saved = BackupSettings.from(AppSettings())
        assertNull(saved.barSections)
        val onPhone = AppSettings().withSections(listOf(library))
        assertEquals("-home,-folders,library,-search,-settings", saved.toAppSettings(fontExists = false, onPhone).barSections)
    }

    @Test
    fun aBackupWithNoSectionThisBuildKnowsKeepsThePhonesBar() {
        val saved = BackupSettings.from(AppSettings()).copy(barSections = "watchlist,settings")
        val onPhone = AppSettings().withSections(listOf(home, folders))
        assertEquals("home,folders,-library,-search,-settings", saved.toAppSettings(fontExists = false, onPhone).barSections)
    }
}
