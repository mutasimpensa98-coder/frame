package com.frameglass.player.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Search in Settings on the app's real texts, in both languages (owner request of 2026-12-24). */
class SettingsSearchTest {
    private val everything = Needs.entries.toSet()
    private val inEnglish = SettingsSearchRules.index(AppStrings::english, AppStrings::arabic, everything)
    private val inArabic = SettingsSearchRules.index(AppStrings::arabic, AppStrings::english, everything)

    private fun english(query: String) = SettingsSearchRules.find(query, inEnglish).map { it.setting }
    private fun arabic(query: String) = SettingsSearchRules.find(query, inArabic).map { it.setting }

    @Test
    fun nothingTypedFindsNothing() {
        assertTrue(english("").isEmpty())
        assertTrue(english("   ").isEmpty())
        assertTrue(english("،؟!").isEmpty())
    }

    @Test
    fun aWordOfTheNameFindsTheSetting() {
        assertTrue(Setting.NIGHT_AUDIO in english("night"))
        assertTrue(Setting.CINEMA_MODE in english("cinema"))
        assertTrue(Setting.CINEMA_MODE in arabic("السينما"))
        assertTrue(Setting.TRASH in english("trash"))
        assertTrue(Setting.TRASH in arabic("المحذوفات"))
    }

    @Test
    fun theOtherLanguageFindsItToo() {
        // An Arabic word while the app is in English, and the other way round.
        assertTrue(Setting.PAGE_SUBTITLES in english("ترجمة"))
        assertTrue(Setting.AUTO_SUBTITLES in english("ترجمة تلقائية"))
        assertTrue(Setting.PAGE_SUBTITLES in arabic("subtitles"))
        assertTrue(Setting.GLOW in arabic("glow"))
        assertTrue(Setting.GLOW in english("توهج"))
    }

    @Test
    fun aResultShowsTheAppsOwnLanguage() {
        val english = SettingsSearchRules.find("glow", inEnglish).first { it.setting == Setting.GLOW }
        val arabic = SettingsSearchRules.find("glow", inArabic).first { it.setting == Setting.GLOW }
        assertEquals("Glow", english.title)
        assertEquals("Appearance", english.page)
        assertEquals("توهج", arabic.title)
        assertEquals(AppStrings.arabic(SettingsPlace.APPEARANCE.title), arabic.page)
    }

    @Test
    fun arabicFormsDigitsAndCaseDoNotMatter() {
        assertTrue(Setting.EXCLUDE_FOLDER in arabic("إستبعاد"))
        assertTrue(Setting.PAGE_SUBTITLES in arabic("الترجمه"))
        assertTrue(Setting.EQUALISER in english("EQUALISER"))
        assertTrue(Setting.TMDB in english("tmdb"))
    }

    @Test
    fun aPartOfAWordIsEnough() {
        assertTrue(Setting.PAGE_SUBTITLES in english("subt"))
        // The article is part of the Arabic word, so the bare word must find it.
        assertTrue(Setting.SUBTITLE_FONT in arabic("خط"))
    }

    @Test
    fun everyWordTypedMustBeThere() {
        assertTrue(Setting.FOLLOW_PHONE in english("dark mode"))
        assertFalse(Setting.FOLLOW_PHONE in english("dark equaliser"))
    }

    @Test
    fun extraWordsFindWhatTheNameDoesNotSay() {
        assertTrue(Setting.TRASH in english("recycle"))
        assertTrue(Setting.TRASH in arabic("سلة"))
        assertTrue(Setting.DOUBLE_TAP in english("seek"))
        assertTrue(Setting.COVER_TINT in arabic("تفاعلية"))
    }

    @Test
    fun aSettingWhoseNameHoldsTheWordsComesFirst() {
        val found = english("subtitles")
        assertEquals(Setting.PAGE_SUBTITLES, found.first())
        assertTrue(found.indexOf(Setting.PAGE_SUBTITLES) < found.indexOf(Setting.SUBTITLE_SIZE))
    }

    @Test
    fun aPageNameFindsItsSettings() {
        assertTrue(english("playback").containsAll(listOf(Setting.PAGE_PLAYBACK, Setting.AUTO_NEXT, Setting.AFTER_END)))
    }

    @Test
    fun aSettingThisPhoneLacksIsNotOffered() {
        val plain = SettingsSearchRules.index(AppStrings::english, AppStrings::arabic, emptySet())
        fun found(query: String) = SettingsSearchRules.find(query, plain).map { it.setting }
        assertFalse(Setting.EQUALISER in found("equaliser"))
        assertFalse(Setting.EVEN_LOUDNESS in found("loudness"))
        assertFalse(Setting.KEEP_BOOST in found("boost"))
        assertFalse(Setting.UPDATE_AUTO in found("updates"))
        assertFalse(Setting.BACKUP_NOW in found("back up now"))
        assertFalse(Setting.PRIVATE_CHANGE_PASSWORD in found("password"))
        // The phone gains one thing, and only what needs that thing appears.
        val android15 = SettingsSearchRules.index(AppStrings::english, AppStrings::arabic, setOf(Needs.ANDROID_15))
        assertTrue(Setting.EVEN_LOUDNESS in SettingsSearchRules.find("loudness", android15).map { it.setting })
        assertFalse(Setting.EQUALISER in SettingsSearchRules.find("equaliser", android15).map { it.setting })
    }

    @Test
    fun onlyASettingThatCanBeMissingNeedsSomething() {
        assertEquals(
            setOf(
                Setting.KEEP_BOOST, Setting.EVEN_LOUDNESS, Setting.EQUALISER, Setting.BACKUP_NOW, Setting.UPDATES,
                Setting.UPDATE_AUTO, Setting.PRIVATE_FINGERPRINT, Setting.PRIVATE_LOCK_AFTER,
                Setting.PRIVATE_CHANGE_PASSWORD, Setting.PRIVATE_RESET,
            ),
            Setting.entries.filter { it.needs != Needs.NOTHING }.toSet(),
        )
    }

    @Test
    fun withEverythingThereEverySettingCanBeFoundByItsOwnName() {
        for (text in inEnglish) assertTrue(text.setting.name, text.setting in english(text.title))
        for (text in inArabic) assertTrue(text.setting.name, text.setting in arabic(text.title))
        assertEquals(Setting.entries.size, inEnglish.size)
    }
}
