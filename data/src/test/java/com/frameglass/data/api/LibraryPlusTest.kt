package com.frameglass.data.api

import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.frameglass.data.backup.BackupCodec
import com.frameglass.data.backup.BackupRatings
import com.frameglass.data.backup.BackupSettings
import com.frameglass.data.repo.SettingsPrefs
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Library plus: the owner's rating, Home's rows and saved rows, through the rules, the settings file and the backup. */
class LibraryPlusTest {
    private val rowsKey = stringPreferencesKey("homeRows")
    private val savedKey = stringPreferencesKey("savedRows")
    private val drama = SavedRow(
        id = "k1",
        name = "Dramas of the nineties",
        filter = LibraryFilter.MOVIES,
        sort = LibrarySort.MY_RATING,
        filters = TitleFilters(
            genres = setOf("Drama", "Crime"), decade = 1990, length = LengthBand.LONG, subtitles = true, minRating = 7,
            minMyRating = 5, watch = WatchFilter.UNWATCHED,
        ),
    )
    private val shorts = SavedRow("k2", "Short ones", LibraryFilter.ALL, LibrarySort.RECENT, TitleFilters(length = LengthBand.SHORT))

    @Test
    fun aRatingIsOneToTen() {
        assertEquals(1, MyRating.valid(1))
        assertEquals(10, MyRating.valid(10))
        assertNull(MyRating.valid(0))
        assertNull(MyRating.valid(11))
        assertNull(MyRating.valid(null))
    }

    @Test
    fun nothingStoredIsTheAutomaticHome() {
        assertNull(AppSettings().homeLayout())
        assertEquals(HomeRows.DefaultOrder, AppSettings().homeOrder())
        assertFalse(AppSettings().homeRowOn(HomeRowSlot.RECENT.id))
        assertTrue(AppSettings().homeRowOn(HomeRowSlot.CONTINUE.id))
    }

    @Test
    fun theOrderAndSwitchesAreKept() {
        val order = listOf("videos", "continue", "top_rated", "watchlist", "genre", "collection", "recent")
        val set = AppSettings().withHomeOrder(order).withHomeRow("genre", on = false)
        assertEquals("videos,continue,top_rated,watchlist,-genre,collection,-recent", set.homeRows)
        assertEquals(order, set.homeOrder())
        assertEquals(listOf("videos", "continue", "top_rated", "watchlist", "collection"), set.homeLayout()!!.visible)
        assertEquals(set, set.withAutomaticHome().withHomeOrder(order).withHomeRow("genre", on = false))
        assertNull(set.withAutomaticHome().homeRows)
    }

    @Test
    fun unknownAndRemovedRowsAreSkippedAndMissingOnesComeBackInPlace() {
        // A row this build does not know and a saved row that is gone are skipped. A row the value does not name lands
        // right after the nearest one the default order has before it: Watchlist after Continue, Genre after Top rated.
        val stored = "top_rated,saved:gone,continue,someday,-videos"
        assertEquals(
            listOf("top_rated", "genre", "collection", "recent", "continue", "watchlist", "videos"),
            HomeRows.order(stored, emptyList()),
        )
        assertNull(HomeRows.normalise("someday,saved:gone", emptyList()))
        assertNull(HomeRows.normalise(",,", emptyList()))
    }

    @Test
    fun aSavedRowJoinsHomeAtTheEndAndLeavesWithItsPlace() {
        val chosen = AppSettings().withHomeRow("genre", on = false).withSavedRow(drama)
        assertEquals(HomeRows.DefaultOrder + "saved:k1", chosen.homeOrder())
        assertTrue(chosen.homeRowOn("saved:k1"))
        val moved = chosen.withHomeOrder(listOf("saved:k1") + HomeRows.DefaultOrder)
        assertEquals("saved:k1", moved.homeOrder().first())
        val gone = moved.withoutSavedRow("k1")
        assertNull(gone.savedRows)
        assertEquals(HomeRows.DefaultOrder, gone.homeOrder())
        assertFalse(gone.homeRowOn("genre"))
    }

    @Test
    fun savedRowsRoundTripAndBadOnesAreSkipped() {
        assertEquals(listOf(drama, shorts), SavedRows.decode(SavedRows.encode(listOf(drama, shorts))))
        val mixed = """[{"id":"a","name":"Fine","filter":"SERIES","sort":"NOWHERE","length":"HUGE","future":1},
            {"id":"b","name":"Chip of a later build","filter":"PODCASTS","sort":"NAME"},
            {"id":"c","name":"Folders cannot be a row","filter":"FOLDERS","sort":"NAME"},
            {"name":"No id","filter":"ALL"}]"""
        val read = SavedRows.decode(mixed)!!
        assertEquals(listOf("a"), read.map { it.id })
        assertEquals(LibrarySort.RECENT, read.single().sort)
        assertNull(read.single().filters.length)
        assertNull(SavedRows.decode("not json"))
        assertNull(SavedRows.decode("[]"))
        assertNull(SavedRows.decode(null))
    }

    @Test
    fun newIdsNeverRepeat() {
        val first = SavedRows.newId(emptyList(), 1_000)
        val second = SavedRows.newId(listOf(drama.copy(id = first)), 1_000)
        assertTrue(first != second)
        assertFalse(',' in second)
    }

    @Test
    fun theSettingsFileKeepsBothAndLeavesNothingWhenUnchosen() {
        val chosen = AppSettings(cinemaMode = true).withSavedRow(drama).withSavedRow(shorts).withHomeRow("videos", on = false)
        val file = mutablePreferencesOf()
        SettingsPrefs.write(file, chosen)
        assertEquals(chosen, SettingsPrefs.read(file))
        val plain = mutablePreferencesOf()
        SettingsPrefs.write(plain, AppSettings())
        assertFalse(plain.contains(rowsKey))
        assertFalse(plain.contains(savedKey))
    }

    @Test
    fun aDamagedFileIsTheAutomaticHome() {
        val file = mutablePreferencesOf()
        SettingsPrefs.write(file, AppSettings())
        file[rowsKey] = "nowhere,,"
        file[savedKey] = "{broken"
        val read = SettingsPrefs.read(file)
        assertNull(read.homeRows)
        assertNull(read.savedRows)
    }

    @Test
    fun theBackupCarriesTheRows() {
        val chosen = AppSettings().withSavedRow(drama).withHomeOrder(listOf("saved:k1", "videos"))
        assertEquals(chosen, BackupSettings.from(chosen).toAppSettings(fontExists = false, AppSettings()))
    }

    @Test
    fun aBackupWrittenBeforeTheRowsKeepsThePhones() {
        val json = Json { encodeDefaults = true }
        val older = json.encodeToString(BackupSettings.serializer(), BackupSettings.from(AppSettings()))
            .replace(Regex(""","homeRows":null"""), "").replace(Regex(""","savedRows":null"""), "")
        assertFalse("homeRows" in older)
        assertFalse("savedRows" in older)
        val saved = json.decodeFromString(BackupSettings.serializer(), older)
        val onPhone = AppSettings().withSavedRow(shorts).withHomeRow("genre", on = false)
        val back = saved.toAppSettings(fontExists = false, onPhone)
        assertEquals(onPhone.savedRows, back.savedRows)
        assertEquals(onPhone.homeRows, back.homeRows)
    }

    @Test
    fun aRestoredOrderIsReadAgainstTheRowsKept() {
        // The backup names a saved row it does not carry: that row is skipped and the rest comes back.
        val saved = BackupSettings.from(AppSettings()).copy(homeRows = "saved:x,videos,continue")
        val back = saved.toAppSettings(fontExists = false, AppSettings().withSavedRow(shorts))
        assertEquals(listOf(shorts), back.savedRows)
        assertEquals("videos", back.homeOrder().first())
        assertEquals("saved:k2", back.homeOrder().last())
    }

    @Test
    fun aBackupFromBeforeRatingsKeepsThePhonesRating() {
        assertEquals(7, BackupRatings.restored(null, 7))
        assertNull(BackupRatings.restored(BackupCodec.NOT_RATED, 7))
        assertEquals(3, BackupRatings.restored(3, 7))
        assertEquals(3, BackupRatings.restored(3, null))
        assertNull(BackupRatings.restored(42, null))
    }
}
