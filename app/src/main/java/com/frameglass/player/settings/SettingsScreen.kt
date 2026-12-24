package com.frameglass.player.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CallToAction
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameglass.data.api.frameServices
import com.frameglass.data.api.updates
import com.frameglass.glass.FrameSizes
import com.frameglass.glass.FrameSpacing
import com.frameglass.glass.GlassSource
import com.frameglass.glass.TileHue
import com.frameglass.glass.TopGlassBar
import com.frameglass.glass.glassScrolled
import com.frameglass.player.R
import com.frameglass.player.library.BackButton
import com.frameglass.player.nav.LocalNavigator
import com.frameglass.player.search.SearchAction
import com.frameglass.player.search.SearchBack
import com.frameglass.player.search.SearchBar
import com.frameglass.player.search.SearchBarSpace
import com.frameglass.player.search.rememberSearchMode
import com.frameglass.player.ui.navigationInset
import com.frameglass.player.ui.statusInset

/**
 * F-U14, as a clear main list in the style of image 05. Every row opens its own page. With [asPage] it was opened
 * from the gear, because Settings has no tab in the bar, and it carries a back arrow like any other page.
 *
 * The search button turns the top bar into a search field, as in Library (owner request of 2026-12-24). The list
 * stays until a word is typed, and then gives way to the settings that hold it, from every page.
 */
@Composable
internal fun SettingsScreen(asPage: Boolean = false) {
    val navigator = LocalNavigator.current
    val list = rememberLazyListState()
    val language = rememberLanguageLabel()
    val update by LocalContext.current.frameServices.updates.state.collectAsStateWithLifecycle()
    val search = rememberSearchMode()
    val searching = search.asked.isNotBlank()
    SearchBack(search)

    Box(Modifier.fillMaxSize()) {
        GlassSource(Modifier.fillMaxSize()) {
            if (searching) {
                SettingsResults(
                    query = search.asked,
                    top = statusInset() + SearchBarSpace,
                    bottom = navigationInset() + FrameSizes.TabBarClearance,
                )
                return@GlassSource
            }
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = FrameSpacing.S16,
                    end = FrameSpacing.S16,
                    top = statusInset() + if (search.open) SearchBarSpace else FrameSizes.TopBarHeight,
                    bottom = navigationInset() + FrameSizes.TabBarClearance,
                ),
                verticalArrangement = Arrangement.spacedBy(FrameSpacing.S8),
            ) {
                item(key = "general") {
                    SettingsSection(stringResource(R.string.app_settings_group_general)) {
                        SettingsLink(
                            setting = Setting.PAGE_APPEARANCE,
                            icon = Icons.Rounded.Palette,
                            hue = TileHue.Pink,
                            onClick = { navigator.push(Setting.PAGE_APPEARANCE.target.route) },
                        )
                        SettingsDivider(LinkDividerInset)
                        SettingsLink(
                            setting = Setting.PAGE_LANGUAGE,
                            icon = Icons.Rounded.Language,
                            hue = TileHue.Blue,
                            value = language,
                            onClick = { navigator.push(Setting.PAGE_LANGUAGE.target.route) },
                        )
                        SettingsDivider(LinkDividerInset)
                        SettingsLink(
                            setting = Setting.PAGE_BAR,
                            icon = Icons.Rounded.CallToAction,
                            hue = TileHue.Orange,
                            onClick = { navigator.push(Setting.PAGE_BAR.target.route) },
                        )
                        SettingsDivider(LinkDividerInset)
                        SettingsLink(
                            setting = Setting.PAGE_HOME_ROWS,
                            icon = Icons.Rounded.ViewAgenda,
                            hue = TileHue.Sky,
                            onClick = { navigator.push(Setting.PAGE_HOME_ROWS.target.route) },
                        )
                    }
                }
                item(key = "watching") {
                    SettingsSection(stringResource(R.string.app_settings_group_watching)) {
                        SettingsLink(
                            setting = Setting.PAGE_LIBRARY,
                            icon = Icons.Rounded.VideoLibrary,
                            hue = TileHue.Indigo,
                            onClick = { navigator.push(Setting.PAGE_LIBRARY.target.route) },
                        )
                        SettingsDivider(LinkDividerInset)
                        SettingsLink(
                            setting = Setting.PAGE_PLAYBACK,
                            icon = Icons.Rounded.PlayCircle,
                            hue = TileHue.Red,
                            onClick = { navigator.push(Setting.PAGE_PLAYBACK.target.route) },
                        )
                        SettingsDivider(LinkDividerInset)
                        SettingsLink(
                            setting = Setting.PAGE_SUBTITLES,
                            icon = Icons.Rounded.Subtitles,
                            hue = TileHue.Teal,
                            onClick = { navigator.push(Setting.PAGE_SUBTITLES.target.route) },
                        )
                    }
                }
                item(key = "storage") {
                    SettingsSection(stringResource(R.string.app_settings_group_storage)) {
                        SettingsLink(
                            setting = Setting.PAGE_MEDIA,
                            icon = Icons.Rounded.Storage,
                            hue = TileHue.Orange,
                            onClick = { navigator.push(Setting.PAGE_MEDIA.target.route) },
                        )
                        SettingsDivider(LinkDividerInset)
                        SettingsLink(
                            setting = Setting.PAGE_PRIVATE,
                            icon = Icons.Rounded.Lock,
                            hue = TileHue.Violet,
                            onClick = { navigator.push(Setting.PAGE_PRIVATE.target.route) },
                        )
                    }
                }
                item(key = "app") {
                    SettingsSection(stringResource(R.string.app_settings_group_app)) {
                        SettingsLink(
                            setting = Setting.PAGE_ONLINE,
                            icon = Icons.Rounded.Key,
                            hue = TileHue.Amber,
                            onClick = { navigator.push(Setting.PAGE_ONLINE.target.route) },
                        )
                        SettingsDivider(LinkDividerInset)
                        SettingsLink(
                            setting = Setting.PAGE_BACKUP,
                            icon = Icons.Rounded.Restore,
                            hue = TileHue.Green,
                            onClick = { navigator.push(Setting.PAGE_BACKUP.target.route) },
                        )
                        SettingsDivider(LinkDividerInset)
                        SettingsLink(
                            setting = Setting.PAGE_TOUR,
                            icon = Icons.Rounded.Explore,
                            hue = TileHue.Sky,
                            onClick = { navigator.push(Setting.PAGE_TOUR.target.route) },
                        )
                        SettingsDivider(LinkDividerInset)
                        SettingsLink(
                            setting = Setting.PAGE_ABOUT,
                            icon = Icons.Rounded.Info,
                            hue = TileHue.Grey,
                            // Owner request of 2026-11-29: a new version the owner did not skip is named here.
                            value = if (update.badge) stringResource(R.string.app_updates_badge) else null,
                            onClick = { navigator.push(Setting.PAGE_ABOUT.target.route) },
                        )
                    }
                }
            }
        }
        if (search.open) {
            SearchBar(
                query = search.words,
                onChange = { search.words = it },
                placeholder = stringResource(R.string.app_settings_search),
                onClose = search::close,
                autoFocus = true,
            )
        } else {
            TopGlassBar(
                title = stringResource(R.string.app_tab_settings),
                scrolled = { list.glassScrolled() },
                navigation = if (asPage) {
                    { BackButton() }
                } else {
                    null
                },
                actions = { SearchAction(search, stringResource(R.string.app_settings_search)) },
            )
        }
    }
}
