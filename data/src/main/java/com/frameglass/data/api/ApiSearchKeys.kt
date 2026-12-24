package com.frameglass.data.api

import com.frameglass.data.logic.SearchText
import com.frameglass.data.meta.Keys

/**
 * The key the app searches by: Arabic letter forms folded together, digits of both scripts as one, lower case, and
 * everything that is not a letter or a digit as a space. Search in Settings (owner request of 2026-12-24) compares
 * words with it, so it finds a setting the way Library finds a title.
 */
object SearchKeys {
    fun of(text: String): String = SearchText.clean(Keys.normalize(text))
}
