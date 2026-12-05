package com.frameglass.data.api

/*
 * Colours (owner request of 2026-12-05, storyboard «الألوان التفاعلية والتدرجات»): five ready gradient themes,
 * colours that follow the cover, and a glow on the key elements.
 *
 * The gradient themes are five more names of ThemeId (ApiPackage.kt). "Colours follow the cover" is the switch
 * that was "Cover tint": AppSettings.coverTint, with the key and the value it always had. The cover's second colour
 * is Title.secondColor in the database (schema 9), read from the cover itself and so never part of a backup. The one
 * new setting is the glow, and it is new with a default, so an install and a backup from before it need no migration.
 */

/** The preference names of the colours settings. A name never changes once a build has shipped with it. */
internal object ColoursKeys {
    const val GLOW = "glow"
}
