package com.frameglass.player.settings

import com.frameglass.data.api.SearchKeys

/**
 * One setting as search reads it. [title], [hint] and [page] are in the app's language and are what a result shows.
 * The three keys are search keys, each holding both languages, so an Arabic word finds a setting while the app is
 * in English and the other way round.
 */
internal class SettingText(
    val setting: Setting,
    val title: String,
    val hint: String?,
    val page: String,
    val titleKey: String,
    val hintKey: String,
    val extraKey: String,
)

/**
 * Search in Settings (owner request of 2026-12-24). It has no screen and no Android in it: the screen hands it the
 * texts of both languages, and a JVM test hands it the real string files.
 */
internal object SettingsSearchRules {
    // Where the words were found decides the order: in the name of the setting, then in its hint, then anywhere.
    private const val IN_TITLE = 0
    private const val IN_TEXT = 1
    private const val ANYWHERE = 2

    /**
     * The index for this phone. [shown] gives a text in the app's language and [other] the same text in the other
     * one. A setting that needs something this phone or this state of the app lacks is left out, so search never
     * offers a row its page does not draw.
     */
    fun index(shown: (Int) -> String, other: (Int) -> String, has: Set<Needs>): List<SettingText> =
        Setting.entries.filter { it.needs == Needs.NOTHING || it.needs in has }.map { setting ->
            fun both(id: Int?): String = if (id == null) "" else SearchKeys.of(shown(id) + " " + other(id))
            SettingText(
                setting = setting,
                title = shown(setting.title),
                hint = setting.hint?.let(shown),
                page = shown(setting.place.title),
                titleKey = both(setting.title),
                hintKey = both(setting.hint),
                extraKey = SearchKeys.of(setting.keywords) + " " + both(setting.place.title) + " " + both(setting.opens?.title),
            )
        }

    /** The words of a query as search keys. Empty for a query with nothing to look for. */
    fun words(query: String): List<String> = SearchKeys.of(query).split(' ').filter { it.isNotEmpty() }

    /**
     * Every word typed must be somewhere in the setting, as a part of a word, so "ترجمة" finds «الترجمة» and "sub"
     * finds "Subtitles". Results keep the order of the pages, behind the ones whose own name holds the words.
     */
    fun find(query: String, index: List<SettingText>): List<SettingText> {
        val words = words(query)
        if (words.isEmpty()) return emptyList()
        return index.mapNotNull { text -> rank(words, text)?.let { it to text } }.sortedBy { it.first }.map { it.second }
    }

    private fun rank(words: List<String>, text: SettingText): Int? = when {
        words.all { it in text.titleKey } -> IN_TITLE
        words.all { it in text.titleKey || it in text.hintKey } -> IN_TEXT
        words.all { it in text.titleKey || it in text.hintKey || it in text.extraKey } -> ANYWHERE
        else -> null
    }
}
