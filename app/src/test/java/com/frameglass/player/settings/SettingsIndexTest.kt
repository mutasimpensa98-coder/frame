package com.frameglass.player.settings

import com.frameglass.data.api.BarSection
import com.frameglass.data.api.PlayerButton
import com.frameglass.player.R
import com.frameglass.player.nav.label
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The real texts of the app, read from its string files, so the index is tested on what the owner will see. */
internal object AppStrings {
    private val names: Map<Int, String> =
        R.string::class.java.fields.associate { it.getInt(null) to it.name }

    private fun read(folder: String): Map<String, String> {
        val text = File("src/main/res/$folder/strings.xml").readText()
        return Regex("""<string name="(\w+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL).findAll(text)
            .associate { it.groupValues[1] to it.groupValues[2].replace("\\'", "'").replace("\\\"", "\"") }
    }

    val english: Map<String, String> = read("values")
    val arabicOnly: Map<String, String> = read("values-ar")

    fun nameOf(id: Int): String = names.getValue(id)

    fun english(id: Int): String = english.getValue(nameOf(id))

    /** As Android answers: the Arabic text, or the default one where a name is not translated. */
    fun arabic(id: Int): String = arabicOnly[nameOf(id)] ?: english(id)
}

/**
 * Keeps the index of the search in Settings honest (owner request of 2026-12-24). It reads the source of the
 * screens, so it fails on the day a row is added to a page without being declared in [Setting], and on the day an
 * entry stays behind after its row is gone.
 */
class SettingsIndexTest {
    private val root = File("src/main/java/com/frameglass/player")

    // Where the rows are declared and handed on. Every call there is a definition, not a row of a page.
    private val parts = "settings/SettingsParts.kt"

    /**
     * Rows that take their title as text because they show data, not a setting: a folder, a hidden title, a saved
     * row, a fact of the statistics. A page may have exactly this many. One more means a new row was written without
     * the index: declare it in Setting and pass `setting = ...`, or, if it really is data, raise the number here.
     */
    private val dataRows = mapOf(
        // A scanned folder, an excluded folder, the "nothing hidden" line and a hidden title.
        "settings/LibrarySettings.kt" to 4,
        // A row the owner saved from Library, under his own name for it.
        "settings/HomeRowsScreen.kt" to 1,
        // Figures of the statistics page and a fact of a title's details, which are not settings.
        "stats/StatsScreen.kt" to 5,
        "details/DetailSheets.kt" to 1,
    )

    private val rowCall = Regex("""\b(SettingRow|ToggleRow|ChoiceRow|SettingsLink|SettingsSwitchLink)\s*\(""")
    private val fromIndex = Regex("""\bsetting\s*=""")

    private fun sources(): List<Pair<String, String>> = root.walkTopDown()
        .filter { it.isFile && it.extension == "kt" }
        .map { it.relativeTo(root).invariantSeparatorsPath to it.readText() }
        .toList()

    /** The arguments a call passes itself, without what the calls nested in them pass. */
    private fun ownArguments(text: String, open: Int): String {
        val own = StringBuilder()
        var depth = 0
        var i = open
        while (i < text.length) {
            when (val c = text[i]) {
                '(', '{', '[' -> depth++
                ')', '}', ']' -> if (--depth == 0) return own.toString()
                else -> if (depth == 1) own.append(c)
            }
            i++
        }
        return own.toString()
    }

    private fun rows(text: String): List<String> = rowCall.findAll(text)
        .filter { call -> !text.substring(text.lastIndexOf('\n', call.range.first) + 1, call.range.first).contains("fun ") }
        .map { call -> ownArguments(text, call.range.last) }
        .toList()

    @Test
    fun everyRowOfAPageIsDeclaredInTheIndex() {
        val found = sources().filter { it.first != parts }
            .associate { (file, text) -> file to rows(text).count { !fromIndex.containsMatchIn(it) } }
            .filterValues { it > 0 }
        assertEquals(
            "A settings row takes its title as text. Declare it in Setting and pass `setting = Setting.X`, " +
                "so search can find it; or count it in dataRows if it shows data.",
            dataRows,
            found,
        )
    }

    @Test
    fun theTestSeesTheRowsItIsMeantToJudge() {
        // If the row functions are renamed, the check above would pass by seeing nothing at all.
        val declared = sources().filter { it.first != parts }.sumOf { (_, text) -> rows(text).count { fromIndex.containsMatchIn(it) } }
        assertTrue("only $declared rows were found in the pages", declared >= 60)
    }

    @Test
    fun everyEntryIsDrawnByAPage() {
        val pages = sources().filter { it.first != "settings/SettingsIndex.kt" }.joinToString("\n") { it.second }
        val unused = Setting.entries.filter { !Regex("""\bSetting\.${it.name}\b""").containsMatchIn(pages) }
        assertEquals("These settings are in the index and on no page, so search would offer a row that is not there.", emptyList<Setting>(), unused)
    }

    @Test
    fun everyTextIsThereInBothLanguages() {
        // Names that are the same in every language: a language's own name, and a service.
        val untranslated = setOf("app_language_arabic", "app_language_english", "app_service_tmdb")
        val used = Setting.entries.flatMap { listOfNotNull(it.title, it.hint) } + SettingsPlace.entries.map { it.title }
        val missing = used.map(AppStrings::nameOf).distinct()
            .filter { it !in AppStrings.english || (it !in AppStrings.arabicOnly && it !in untranslated) }
        assertEquals(emptyList<String>(), missing)
    }

    @Test
    fun noPageNamesTwoSettingsAlike() {
        val twins = Setting.entries.groupBy { it.place to it.title }.filterValues { it.size > 1 }.values
        assertEquals(emptyList<List<Setting>>(), twins.toList())
    }

    @Test
    fun aLinkOpensAnotherPageThanItsOwn() {
        Setting.entries.filter { it.opens != null }.forEach { assertTrue(it.name, it.opens != it.place) }
        // Every row of the main list is a link, and every page but the list itself has a link that opens it.
        assertTrue(Setting.entries.filter { it.place == SettingsPlace.MAIN }.all { it.opens != null })
        assertEquals(
            SettingsPlace.entries.toSet() - SettingsPlace.MAIN,
            Setting.entries.mapNotNull { it.opens }.toSet(),
        )
    }

    @Test
    fun theRowsDrawnFromAListOfTheAppNameTheSameThingAsTheList() {
        BarSection.entries.forEach { assertEquals(it.label, it.setting.title) }
        assertEquals(BarSection.entries.size, BarSection.entries.map { it.setting }.toSet().size)
        assertEquals(PlayerButton.entries.size, PlayerButton.entries.map { it.setting }.toSet().size)
        PlayerButton.entries.forEach { assertEquals(SettingsPlace.PLAYER_BUTTONS, it.setting.place) }
    }
}
