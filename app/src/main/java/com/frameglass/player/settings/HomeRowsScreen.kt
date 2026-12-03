package com.frameglass.player.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameglass.data.api.AppSettings
import com.frameglass.data.api.HomeRowSlot
import com.frameglass.data.api.HomeRows
import com.frameglass.data.api.homeOrder
import com.frameglass.data.api.homeRowOn
import com.frameglass.data.api.savedRow
import com.frameglass.data.api.withAutomaticHome
import com.frameglass.data.api.withHomeOrder
import com.frameglass.data.api.withHomeRow
import com.frameglass.data.api.withoutSavedRow
import com.frameglass.glass.FrameColors
import com.frameglass.glass.FrameSpacing
import com.frameglass.glass.FrameType
import com.frameglass.glass.GlassIconButton
import com.frameglass.glass.TileHue
import com.frameglass.player.R
import com.frameglass.player.ui.rememberUiModel

/** How a row of the page looks: its tile, its title and a short line under it. */
private class RowFace(val icon: ImageVector, val hue: TileHue, val title: String, val hint: String)

@Composable
private fun faceOf(key: String, settings: AppSettings): RowFace? = when (HomeRowSlot.of(key)) {
    HomeRowSlot.CONTINUE -> RowFace(
        Icons.Rounded.PlayCircle, TileHue.Red, stringResource(R.string.app_continue_watching),
        stringResource(R.string.app_home_row_continue_hint),
    )
    HomeRowSlot.WATCHLIST -> RowFace(
        Icons.Rounded.BookmarkBorder, TileHue.Blue, stringResource(R.string.app_filter_watchlist),
        stringResource(R.string.app_home_row_watchlist_hint),
    )
    HomeRowSlot.TOP_RATED -> RowFace(
        Icons.Rounded.Star, TileHue.Amber, stringResource(R.string.app_top_rated),
        stringResource(R.string.app_home_row_top_rated_hint),
    )
    HomeRowSlot.GENRE -> RowFace(
        Icons.Rounded.Category, TileHue.Pink, stringResource(R.string.app_home_row_genre),
        stringResource(R.string.app_home_row_genre_hint),
    )
    HomeRowSlot.COLLECTION -> RowFace(
        Icons.Rounded.VideoLibrary, TileHue.Indigo, stringResource(R.string.app_home_row_collection),
        stringResource(R.string.app_home_row_collection_hint),
    )
    HomeRowSlot.RECENT -> RowFace(
        Icons.Rounded.NewReleases, TileHue.Green, stringResource(R.string.app_sort_recent),
        stringResource(R.string.app_home_row_recent_hint),
    )
    HomeRowSlot.VIDEOS -> RowFace(
        Icons.Rounded.Videocam, TileHue.Orange, stringResource(R.string.app_section_videos),
        stringResource(R.string.app_home_row_videos_hint),
    )
    null -> HomeRows.savedIdOf(key)?.let(settings::savedRow)?.let { saved ->
        RowFace(Icons.Rounded.FilterList, TileHue.Teal, saved.name, stringResource(R.string.app_home_row_saved_hint))
    }
}

/**
 * «صفوف الرئيسية» (owner request of 2026-11-29): the rows under Home's big picture, each with a switch and a handle
 * to drag it, as on the Bar sections page, and the rows saved from Library among them with a delete button. Until
 * the owner changes a row, Home picks its rows by itself as F-U5 says; the first switch or drag stores the whole
 * list, and "Let Home choose" goes back. The big picture always stays on top and is not listed.
 */
@Composable
internal fun HomeRowsScreen() {
    val model = rememberUiModel()
    val loaded by model.settings.collectAsStateWithLifecycle()
    val settings = loaded ?: AppSettings()
    val saved = settings.homeOrder()
    val automatic = settings.homeRows == null
    val reorder = rememberReorderState<String>()

    SettingsPage(stringResource(R.string.app_settings_home_rows)) {
        item(key = "automatic") {
            SettingsSection(stringResource(R.string.app_settings_home_rows)) {
                SettingsSwitchLink(
                    icon = Icons.Rounded.AutoAwesome,
                    hue = TileHue.Violet,
                    title = stringResource(R.string.app_home_rows_auto),
                    description = stringResource(R.string.app_home_rows_auto_hint),
                    checked = automatic,
                    // Off keeps Home as the switches below show it, which is what the owner then edits.
                    onChange = { want ->
                        model.updateSettings { if (want) it.withAutomaticHome() else it.withHomeOrder(it.homeOrder()) }
                    },
                )
            }
        }
        item(key = "rows") {
            SettingsSection(stringResource(R.string.app_home_rows_section)) {
                ReorderList(reorder, saved, onSave = { next -> model.updateSettings { it.withHomeOrder(next) } }) { key, modifier, handle ->
                    val face = faceOf(key, settings) ?: return@ReorderList
                    val savedId = HomeRows.savedIdOf(key)
                    SettingsSwitchLink(
                        icon = face.icon,
                        hue = face.hue,
                        title = face.title,
                        description = face.hint,
                        checked = settings.homeRowOn(key),
                        onChange = { want -> model.updateSettings { it.withHomeRow(key, want) } },
                        modifier = modifier,
                        trailing = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (savedId != null) {
                                    GlassIconButton(
                                        icon = Icons.Rounded.DeleteOutline,
                                        contentDescription = stringResource(R.string.app_home_row_delete),
                                        onClick = { model.updateSettings { it.withoutSavedRow(savedId) } },
                                    )
                                }
                                handle()
                            }
                        },
                    )
                }
            }
        }
        item(key = "note") {
            Text(
                text = stringResource(if (automatic) R.string.app_home_rows_auto_on else R.string.app_home_rows_note),
                style = FrameType.Label,
                color = FrameColors.SecondaryText,
                modifier = Modifier.padding(horizontal = FrameSpacing.S8, vertical = FrameSpacing.S8),
            )
        }
    }
}
