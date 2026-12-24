package com.frameglass.player.settings

import androidx.annotation.StringRes
import com.frameglass.data.api.BarSection
import com.frameglass.player.R
import com.frameglass.player.nav.Route
import com.frameglass.player.nav.SettingsTopic

/** A page a setting lives on: the name search shows under a result, and where a tap on the result goes. */
internal enum class SettingsPlace(@StringRes val title: Int, val route: Route) {
    /** The main list itself, whose rows are the links to the other pages. */
    MAIN(R.string.app_tab_settings, Route.Section(BarSection.SETTINGS)),
    APPEARANCE(R.string.app_settings_appearance, Route.Settings(SettingsTopic.APPEARANCE)),
    LANGUAGE(R.string.app_settings_language, Route.Settings(SettingsTopic.LANGUAGE)),
    BAR(R.string.app_settings_bar, Route.Settings(SettingsTopic.BAR)),
    HOME_ROWS(R.string.app_settings_home_rows, Route.Settings(SettingsTopic.HOME_ROWS)),
    LIBRARY(R.string.app_settings_library, Route.Settings(SettingsTopic.LIBRARY)),
    PLAYBACK(R.string.app_settings_playback, Route.Settings(SettingsTopic.PLAYBACK)),
    PLAYER_BUTTONS(R.string.app_settings_player_buttons, Route.Settings(SettingsTopic.PLAYER_BUTTONS)),
    SUBTITLES(R.string.app_settings_subtitles, Route.Settings(SettingsTopic.SUBTITLES)),
    MEDIA(R.string.app_settings_media, Route.MediaManager),
    PRIVATE(R.string.app_settings_private, Route.PrivateFolder),
    ONLINE(R.string.app_settings_online, Route.Settings(SettingsTopic.ONLINE)),
    BACKUP(R.string.app_settings_backup, Route.Settings(SettingsTopic.BACKUP)),
    TOUR(R.string.tour_settings, Route.Tour(setup = false)),
    ABOUT(R.string.app_settings_about, Route.About),
}

/** What must be true of this phone, or of the app as it stands, for a setting to be on its page at all. */
internal enum class Needs {
    NOTHING,

    /** Android 15, where the phone's loudness control begins. */
    ANDROID_15,

    /** The phone lists a volume boost effect. */
    VOLUME_BOOST,

    /** The phone lists an equaliser. */
    EQUALISER,

    /** A build that can update itself. */
    SELF_UPDATE,

    /** A folder is picked for the automatic backup. */
    BACKUP_FOLDER,

    /** The private folder has a password, so its security rows exist. */
    PRIVATE_FOLDER,
}

/**
 * Every setting of the app, named once (owner request of 2026-12-24: search in Settings). A page draws a row by
 * handing its entry to the row, which takes the title and the hint from here, so what search finds and what the
 * page shows are the same resources. [keywords] are extra words a person may type for it, in both languages; they
 * are only ever matched, never shown. A row with [opens] is a link, and a tap on its result opens that page.
 *
 * SettingsIndexTest reads the pages' source and fails when a page draws a row that is not declared here, when an
 * entry is drawn by no page, or when a text is missing in a language.
 */
internal enum class Setting(
    val place: SettingsPlace,
    @StringRes val title: Int,
    @StringRes val hint: Int? = null,
    val keywords: String = "",
    val needs: Needs = Needs.NOTHING,
    val opens: SettingsPlace? = null,
) {
    // ---- The main list. ----
    PAGE_APPEARANCE(
        SettingsPlace.MAIN, R.string.app_settings_appearance, R.string.app_settings_appearance_hint,
        "theme dark light colours colors look مظهر ثيم سمة داكن فاتح ألوان شكل", opens = SettingsPlace.APPEARANCE,
    ),
    PAGE_LANGUAGE(
        SettingsPlace.MAIN, R.string.app_settings_language, R.string.app_settings_language_hint,
        "arabic english locale لغة عربي إنجليزي", opens = SettingsPlace.LANGUAGE,
    ),
    PAGE_BAR(
        SettingsPlace.MAIN, R.string.app_settings_bar, R.string.app_settings_bar_hint,
        "tabs bottom navigation تبويبات الشريط السفلي أقسام", opens = SettingsPlace.BAR,
    ),
    PAGE_HOME_ROWS(
        SettingsPlace.MAIN, R.string.app_settings_home_rows, R.string.app_settings_home_rows_hint,
        "home page rows order الرئيسية صفوف ترتيب", opens = SettingsPlace.HOME_ROWS,
    ),
    PAGE_LIBRARY(
        SettingsPlace.MAIN, R.string.app_settings_library, R.string.app_settings_library_hint,
        "scan folders videos مكتبة فحص مجلدات فيديوهات", opens = SettingsPlace.LIBRARY,
    ),
    PAGE_PLAYBACK(
        SettingsPlace.MAIN, R.string.app_settings_playback, R.string.app_settings_playback_hint,
        "player video sound مشغل تشغيل فيديو صوت", opens = SettingsPlace.PLAYBACK,
    ),
    PAGE_SUBTITLES(
        SettingsPlace.MAIN, R.string.app_settings_subtitles, R.string.app_settings_subtitles_hint,
        "captions srt ass ترجمة ترجمات", opens = SettingsPlace.SUBTITLES,
    ),
    PAGE_MEDIA(
        SettingsPlace.MAIN, R.string.app_settings_media, R.string.app_settings_media_hint,
        "storage space delete files cleanup مساحة تخزين حذف ملفات تنظيف", opens = SettingsPlace.MEDIA,
    ),
    PAGE_PRIVATE(
        SettingsPlace.MAIN, R.string.app_settings_private, R.string.app_settings_private_hint,
        "vault hidden secret lock خاص مخفي سري قفل خزنة", opens = SettingsPlace.PRIVATE,
    ),
    PAGE_ONLINE(
        SettingsPlace.MAIN, R.string.app_settings_online, R.string.app_settings_online_hint,
        "internet api key tmdb imdb omdb إنترنت نت مفتاح مفاتيح", opens = SettingsPlace.ONLINE,
    ),
    PAGE_BACKUP(
        SettingsPlace.MAIN, R.string.app_settings_backup, R.string.app_settings_backup_hint,
        "export import save نسخة احتياطية استرجاع تصدير استيراد", opens = SettingsPlace.BACKUP,
    ),
    PAGE_TOUR(
        SettingsPlace.MAIN, R.string.tour_settings, R.string.tour_settings_hint,
        "help guide features how شرح جولة مميزات مساعدة", opens = SettingsPlace.TOUR,
    ),
    PAGE_ABOUT(
        SettingsPlace.MAIN, R.string.app_settings_about, R.string.app_about_hint,
        "version update developer licence حول إصدار نسخة تحديث مطور", opens = SettingsPlace.ABOUT,
    ),

    // ---- Appearance. ----
    THEME(SettingsPlace.APPEARANCE, R.string.app_appearance_theme, keywords = "dark black midnight light paper background داكن أسود فاتح خلفية ثيم سمة"),
    GRADIENTS(SettingsPlace.APPEARANCE, R.string.app_appearance_gradients, keywords = "gradient colours sunset ocean aurora تدرج ألوان متدرج"),
    ACCENT(SettingsPlace.APPEARANCE, R.string.app_appearance_accent, keywords = "color colour highlight any لون أي لون تمييز"),
    CUSTOM_THEME(
        SettingsPlace.APPEARANCE, R.string.app_custom_theme, R.string.app_custom_hint,
        "own colour hue shade surface لون خاص درجة تظليل سطح",
    ),
    RESET_LOOK(SettingsPlace.APPEARANCE, R.string.app_custom_reset, keywords = "default theme الافتراضي إرجاع المظهر"),
    FOLLOW_PHONE(
        SettingsPlace.APPEARANCE, R.string.app_follow_phone, R.string.app_follow_phone_hint,
        "dark mode night system الوضع الليلي الداكن النظام",
    ),
    COVER_TINT(
        SettingsPlace.APPEARANCE, R.string.app_cover_tint, R.string.app_cover_tint_hint,
        "dynamic interactive colours poster ألوان تفاعلية ديناميكية بوستر",
    ),
    GLOW(SettingsPlace.APPEARANCE, R.string.app_glow, R.string.app_glow_hint, "halo shine هالة إضاءة لمعان"),

    // ---- Language. ----
    LANGUAGE_SYSTEM(SettingsPlace.LANGUAGE, R.string.app_language_system, R.string.app_language_system_hint, "language system لغة النظام"),
    LANGUAGE_ARABIC(SettingsPlace.LANGUAGE, R.string.app_language_arabic, keywords = "arabic language عربي لغة"),
    LANGUAGE_ENGLISH(SettingsPlace.LANGUAGE, R.string.app_language_english, keywords = "language إنجليزي انجليزي لغة"),

    // ---- Bar sections. ----
    BAR_HOME(SettingsPlace.BAR, R.string.app_tab_home, R.string.app_bar_home_hint, "tab تبويب"),
    BAR_FOLDERS(SettingsPlace.BAR, R.string.app_tab_folders, R.string.app_bar_folders_hint, "tab تبويب"),
    BAR_LIBRARY(SettingsPlace.BAR, R.string.app_tab_library, R.string.app_bar_library_hint, "tab تبويب"),
    BAR_SEARCH(SettingsPlace.BAR, R.string.app_tab_search, R.string.app_bar_search_hint, "tab تبويب"),
    BAR_SETTINGS(SettingsPlace.BAR, R.string.app_tab_settings, R.string.app_bar_settings_hint, "tab gear تبويب الترس"),

    // ---- Home rows. ----
    HOME_AUTO(SettingsPlace.HOME_ROWS, R.string.app_home_rows_auto, R.string.app_home_rows_auto_hint, "automatic تلقائي"),
    HOME_CONTINUE(SettingsPlace.HOME_ROWS, R.string.app_continue_watching, R.string.app_home_row_continue_hint, "resume row استكمال صف"),
    HOME_WATCHLIST(SettingsPlace.HOME_ROWS, R.string.app_filter_watchlist, R.string.app_home_row_watchlist_hint, "later row قائمة المشاهدة لاحقا صف"),
    HOME_TOP_RATED(SettingsPlace.HOME_ROWS, R.string.app_top_rated, R.string.app_home_row_top_rated_hint, "rating row تقييم صف"),
    HOME_GENRE(SettingsPlace.HOME_ROWS, R.string.app_home_row_genre, R.string.app_home_row_genre_hint, "category row تصنيف صف"),
    HOME_COLLECTION(SettingsPlace.HOME_ROWS, R.string.app_home_row_collection, R.string.app_home_row_collection_hint, "series films row مجموعة صف"),
    HOME_RECENT(SettingsPlace.HOME_ROWS, R.string.app_sort_recent, R.string.app_home_row_recent_hint, "new row جديد صف"),
    HOME_VIDEOS(SettingsPlace.HOME_ROWS, R.string.app_section_videos, R.string.app_home_row_videos_hint, "clips row فيديوهات صف"),

    // ---- Library. ----
    SCAN_WHOLE_PHONE(
        SettingsPlace.LIBRARY, R.string.app_scan_whole_phone, R.string.app_scan_whole_phone_hint,
        "all folders storage كل المجلدات التخزين",
    ),
    SCAN_NOW(SettingsPlace.LIBRARY, R.string.app_scan_now, R.string.app_scan_hint, "refresh rescan update تحديث إعادة فحص"),
    EXCLUDE_FOLDER(
        SettingsPlace.LIBRARY, R.string.app_excluded_add, R.string.app_excluded_add_hint,
        "excluded folders skip ignore المجلدات المستبعدة تجاهل",
    ),
    HIDDEN_TITLES(SettingsPlace.LIBRARY, R.string.app_hidden_title, keywords = "removed restore unhide محذوفة مخفية إظهار"),
    FOLDERS_VIEW(SettingsPlace.LIBRARY, R.string.app_folders_view, R.string.app_folders_view_hint, "tree flat list شجرة قائمة"),
    CHIPS_RESET(SettingsPlace.LIBRARY, R.string.app_chips_reset, R.string.app_chips_reset_hint, "filters chips order الفلاتر ترتيب"),
    CINEMA_MODE(SettingsPlace.LIBRARY, R.string.app_cinema_mode, R.string.app_cinema_mode_hint, "films series only أفلام مسلسلات فقط"),
    HIDE_UNSEEN_STILLS(
        SettingsPlace.LIBRARY, R.string.app_hide_unseen_stills, R.string.app_hide_unseen_stills_hint,
        "spoilers blur pictures حرق تمويه صور",
    ),
    SHOW_UNAVAILABLE(
        SettingsPlace.LIBRARY, R.string.app_show_unavailable, R.string.app_show_unavailable_hint,
        "missing deleted files مفقودة محذوفة غير موجودة",
    ),
    SCAN_HIDDEN(SettingsPlace.LIBRARY, R.string.app_scan_hidden, keywords = "dot folders scan مجلدات مخفية فحص"),
    SCAN_NOMEDIA(SettingsPlace.LIBRARY, R.string.app_scan_nomedia, keywords = "nomedia scan فحص"),

    // ---- Playback. ----
    DOUBLE_TAP(SettingsPlace.PLAYBACK, R.string.app_double_tap, keywords = "seek skip seconds forward back تقديم ترجيع ثواني نقر مزدوج"),
    AUTO_NEXT(SettingsPlace.PLAYBACK, R.string.app_auto_next, keywords = "autoplay episode تشغيل تلقائي الحلقة"),
    BACKGROUND_AUDIO(
        SettingsPlace.PLAYBACK, R.string.app_background_audio, R.string.app_background_audio_hint,
        "screen off sound الشاشة مطفأة صوت",
    ),
    NIGHT_AUDIO(SettingsPlace.PLAYBACK, R.string.app_night_audio, R.string.app_night_audio_hint, "quiet loud compress هادئ عالي ليل"),
    AFTER_END(
        SettingsPlace.PLAYBACK, R.string.app_after_end, R.string.app_after_end_hint,
        "finish next delete نهاية التالي حذف",
    ),
    KEEP_BOOST(
        SettingsPlace.PLAYBACK, R.string.app_keep_boost, R.string.app_keep_boost_hint,
        "volume louder amplify تضخيم الصوت أعلى", needs = Needs.VOLUME_BOOST,
    ),
    EVEN_LOUDNESS(
        SettingsPlace.PLAYBACK, R.string.app_even_loudness, R.string.app_even_loudness_hint,
        "volume normalise normalize level مستوى الصوت تسوية", needs = Needs.ANDROID_15,
    ),
    EQUALISER(
        SettingsPlace.PLAYBACK, R.string.app_equaliser, R.string.app_equaliser_hint,
        "equalizer eq bass treble إيكولايزر معادل باس", needs = Needs.EQUALISER,
    ),
    PLAYER_CLOCK(
        SettingsPlace.PLAYBACK, R.string.app_player_clock, R.string.app_player_clock_hint,
        "time hour watch phone الوقت الساعة الحالية توقيت الهاتف",
    ),
    PLAYER_BUTTONS(
        SettingsPlace.PLAYBACK, R.string.app_settings_player_buttons, R.string.app_player_buttons_hint,
        "controls أزرار المشغل تحكم", opens = SettingsPlace.PLAYER_BUTTONS,
    ),

    // ---- Player buttons. ----
    BUTTON_SUBTITLES(SettingsPlace.PLAYER_BUTTONS, R.string.app_button_subtitles, R.string.app_button_subtitles_hint, "button زر ترجمة"),
    BUTTON_AUDIO(SettingsPlace.PLAYER_BUTTONS, R.string.app_button_audio, R.string.app_button_audio_hint, "button sound زر صوت"),
    BUTTON_SPEED(SettingsPlace.PLAYER_BUTTONS, R.string.app_button_speed, R.string.app_button_speed_hint, "button fast slow زر سرعة"),
    BUTTON_FIT(SettingsPlace.PLAYER_BUTTONS, R.string.app_button_fit, R.string.app_button_fit_hint, "button zoom aspect ratio زر تكبير أبعاد"),
    BUTTON_EPISODES(SettingsPlace.PLAYER_BUTTONS, R.string.app_button_episodes, R.string.app_button_episodes_hint, "button زر حلقات"),
    BUTTON_SCREENSHOT(SettingsPlace.PLAYER_BUTTONS, R.string.app_button_screenshot, R.string.app_button_screenshot_hint, "button capture picture زر لقطة صورة"),
    BUTTON_SLEEP(SettingsPlace.PLAYER_BUTTONS, R.string.app_button_sleep, R.string.app_button_sleep_hint, "button timer زر مؤقت نوم"),
    BUTTON_AB_LOOP(SettingsPlace.PLAYER_BUTTONS, R.string.app_button_abloop, R.string.app_button_abloop_hint, "button loop زر تكرار مقطع"),
    BUTTON_ROTATE(SettingsPlace.PLAYER_BUTTONS, R.string.app_button_rotate, R.string.app_button_rotate_hint, "button orientation زر تدوير"),
    BUTTON_REPEAT(SettingsPlace.PLAYER_BUTTONS, R.string.app_button_repeat, R.string.app_button_repeat_hint, "button loop زر تكرار"),
    BUTTON_SHUFFLE(SettingsPlace.PLAYER_BUTTONS, R.string.app_button_shuffle, R.string.app_button_shuffle_hint, "button random زر عشوائي"),
    BUTTON_QUEUE(SettingsPlace.PLAYER_BUTTONS, R.string.app_button_queue, R.string.app_button_queue_hint, "button playlist زر قائمة التالي"),

    // ---- Subtitles. ----
    SUBTITLE_SIZE(SettingsPlace.SUBTITLES, R.string.app_subtitle_size, keywords = "subtitle text big small حجم الترجمة كبير صغير"),
    SUBTITLE_COLOUR(SettingsPlace.SUBTITLES, R.string.app_subtitle_colour, keywords = "subtitle color white yellow لون الترجمة أبيض أصفر"),
    SUBTITLE_POSITION(SettingsPlace.SUBTITLES, R.string.app_subtitle_position, keywords = "subtitle height bottom lift مكان الترجمة ارتفاع أسفل"),
    SUBTITLE_BACKGROUND(SettingsPlace.SUBTITLES, R.string.app_subtitle_background, keywords = "subtitle box خلفية الترجمة صندوق"),
    SUBTITLE_FONT(SettingsPlace.SUBTITLES, R.string.app_subtitle_font, R.string.app_subtitle_font_hint, "subtitle typeface ttf otf خط الترجمة"),
    AUTO_SUBTITLES(
        SettingsPlace.SUBTITLES, R.string.app_auto_subtitles, R.string.app_auto_subtitles_hint,
        "download online arabic تنزيل تحميل ترجمة عربية",
    ),

    // ---- Online features and keys. ----
    ONLINE_FEATURES(SettingsPlace.ONLINE, R.string.app_online, R.string.app_online_hint, "internet network offline إنترنت نت بدون اتصال"),
    TMDB(SettingsPlace.ONLINE, R.string.app_service_tmdb, R.string.app_key_tmdb_hint, "key covers posters ratings مفتاح أغلفة بوسترات تقييمات"),
    TMDB_SERVER(SettingsPlace.ONLINE, R.string.app_tmdb_server, R.string.app_tmdb_server_hint, "proxy url server بروكسي خادم رابط"),
    OMDB(SettingsPlace.ONLINE, R.string.app_service_omdb, R.string.app_service_omdb_hint, "key ratings مفتاح تقييمات"),
    SUBTITLE_SITES(
        SettingsPlace.ONLINE, R.string.app_online_subtitles_keyless_title, R.string.app_online_subtitles_keyless,
        "subtitles sites مواقع الترجمة",
    ),
    KEY_OPENSUBTITLES(SettingsPlace.ONLINE, R.string.app_key_opensubtitles, R.string.app_key_subtitles_hint, "subtitles api ترجمة"),
    KEY_SUBDL(SettingsPlace.ONLINE, R.string.app_key_subdl, R.string.app_key_subtitles_hint, "subtitles api ترجمة"),
    KEY_SUBSOURCE(SettingsPlace.ONLINE, R.string.app_key_subsource, R.string.app_key_subtitles_hint, "subtitles api ترجمة"),
    SEND_RELEASE(SettingsPlace.ONLINE, R.string.app_send_release, R.string.app_send_release_hint, "privacy file name خصوصية اسم الملف"),
    SEND_HASH(SettingsPlace.ONLINE, R.string.app_send_hash, R.string.app_send_hash_hint, "privacy fingerprint خصوصية"),

    // ---- Backup and restore. ----
    BACKUP_SAVE(SettingsPlace.BACKUP, R.string.app_backup, R.string.app_backup_hint, "export save zip تصدير حفظ"),
    BACKUP_RESTORE(SettingsPlace.BACKUP, R.string.app_restore, R.string.app_restore_hint, "import backup استيراد استرجاع نسخة"),
    AUTO_BACKUP(SettingsPlace.BACKUP, R.string.app_auto_backup, R.string.app_auto_backup_hint, "daily weekly schedule يومي أسبوعي جدولة"),
    AUTO_BACKUP_FOLDER(SettingsPlace.BACKUP, R.string.app_auto_backup_folder, keywords = "backup location مكان النسخ الاحتياطي"),
    BACKUP_NOW(SettingsPlace.BACKUP, R.string.app_auto_backup_now, keywords = "backup نسخة احتياطية", needs = Needs.BACKUP_FOLDER),

    // ---- Media Manager. ----
    TRASH(
        SettingsPlace.MEDIA, R.string.app_trash_title, R.string.app_trash_row_hint,
        "trash bin recycle deleted restore undelete recover سلة المهملات المحذوفات محذوفة استرجاع استعادة",
    ),

    // ---- Private folder. Its rows are behind the lock, so a result only opens the page. ----
    PRIVATE_FINGERPRINT(
        SettingsPlace.PRIVATE, R.string.app_private_fingerprint, R.string.app_private_fingerprint_hint,
        "biometric unlock بصمة فتح", needs = Needs.PRIVATE_FOLDER,
    ),
    PRIVATE_LOCK_AFTER(
        SettingsPlace.PRIVATE, R.string.app_private_lock_after, R.string.app_private_lock_after_hint,
        "timeout auto lock قفل تلقائي مهلة", needs = Needs.PRIVATE_FOLDER,
    ),
    PRIVATE_CHANGE_PASSWORD(
        SettingsPlace.PRIVATE, R.string.app_private_change_password, keywords = "private folder الخاص كلمة السر", needs = Needs.PRIVATE_FOLDER,
    ),
    PRIVATE_RESET(
        SettingsPlace.PRIVATE, R.string.app_private_reset, keywords = "forgot password private نسيت كلمة المرور الخاص",
        needs = Needs.PRIVATE_FOLDER,
    ),

    // ---- About. ----
    UPDATES(
        SettingsPlace.ABOUT, R.string.app_updates_title, keywords = "check new version update تحديث إصدار جديد فحص",
        needs = Needs.SELF_UPDATE,
    ),
    UPDATE_AUTO(
        SettingsPlace.ABOUT, R.string.app_updates_auto, R.string.app_updates_auto_hint,
        "automatic update check تحديث تلقائي", needs = Needs.SELF_UPDATE,
    ),
    LICENCES(SettingsPlace.ABOUT, R.string.app_licences, keywords = "license open source gpl ترخيص مفتوح المصدر"),
    ;

    /** Where a tap on this setting's result goes: the page a link opens, or the page the row is on. */
    val target: SettingsPlace get() = opens ?: place
}
