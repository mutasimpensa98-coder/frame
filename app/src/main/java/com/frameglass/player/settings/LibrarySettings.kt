package com.frameglass.player.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameglass.data.api.AppSettings
import com.frameglass.data.api.ChipOrder
import com.frameglass.data.api.FoldersMode
import com.frameglass.data.api.TitleCard
import com.frameglass.data.api.foldersView
import com.frameglass.data.api.frameServices
import com.frameglass.glass.FrameColors
import com.frameglass.glass.FrameType
import com.frameglass.glass.GlassSheet
import com.frameglass.glass.bidiIsolate
import com.frameglass.glass.glassSheetOrigin
import com.frameglass.glass.rememberGlassSheetState
import com.frameglass.player.R
import com.frameglass.player.folders.FolderBrowser
import com.frameglass.player.ui.localNumber
import com.frameglass.player.ui.rememberUiModel

@Composable
internal fun LibrarySettingsScreen() {
    val model = rememberUiModel()
    val library = LocalContext.current.frameServices.library
    val loaded by model.settings.collectAsStateWithLifecycle()
    val excluded by remember(library) { library.excludedFolders }.collectAsStateWithLifecycle(emptyList())
    val hidden by remember(library) { library.hiddenTitles }.collectAsStateWithLifecycle(emptyList())
    val settings = loaded ?: return

    SettingsPage(stringResource(R.string.app_settings_library)) {
        item(key = "search") { SearchSection(settings) }
        item(key = "excluded") { ExcludedSection(excluded) }
        item(key = "hidden") { HiddenSection(hidden) }
        item(key = "layout") { LayoutSection(settings) }
        item(key = "show") { ShowSection(settings) }
    }
}

@Composable
private fun SearchSection(settings: AppSettings) {
    val model = rememberUiModel()
    val library = LocalContext.current.frameServices.library
    val folders by model.folders.collectAsStateWithLifecycle()
    val scan by model.scan.collectAsStateWithLifecycle()

    SettingsSection(stringResource(R.string.app_library_section_search)) {
        ToggleRow(
            setting = Setting.SCAN_WHOLE_PHONE,
            checked = settings.scanWholePhone,
            onChange = { value -> model.updateSettings { it.copy(scanWholePhone = value) } },
        )
        SettingsDivider()
        folders.orEmpty().forEach { folder ->
            SettingRow(
                title = folder.label,
                description = if (folder.available) {
                    pluralStringResource(R.plurals.app_videos, folder.videoCount, folder.videoCount)
                } else {
                    stringResource(R.string.app_unavailable)
                },
                trailing = {
                    IconButton(onClick = { model.launch { library.removeFolder(folder.path) } }) {
                        Icon(
                            Icons.Rounded.Close,
                            stringResource(R.string.app_folder_remove, folder.label),
                            tint = FrameColors.SecondaryText,
                        )
                    }
                },
            )
            SettingsDivider()
        }
        SettingRow(
            setting = Setting.SCAN_NOW,
            // The hint gives way to the count while a scan or its matching runs.
            description = when {
                scan.running -> pluralStringResource(R.plurals.app_scan_found, scan.found, scan.found)
                scan.matching > 0 -> pluralStringResource(R.plurals.app_scan_matching, scan.matching, scan.matching)
                else -> Setting.SCAN_NOW.hintText()
            },
            onClick = model::scanNow,
        )
    }
}

@Composable
private fun ExcludedSection(excluded: List<String>) {
    val model = rememberUiModel()
    val library = LocalContext.current.frameServices.library
    val sheet = rememberGlassSheetState()

    SettingsSection(stringResource(R.string.app_excluded_title)) {
        excluded.forEach { path ->
            val name = path.substringAfterLast('/').ifEmpty { path }
            SettingRow(
                title = name,
                description = bidiIsolate(path),
                trailing = {
                    IconButton(onClick = { model.launch { library.includeFolder(path) } }) {
                        Icon(
                            Icons.Rounded.Close,
                            stringResource(R.string.app_excluded_remove, name),
                            tint = FrameColors.SecondaryText,
                        )
                    }
                },
            )
            SettingsDivider()
        }
        SettingRow(
            setting = Setting.EXCLUDE_FOLDER,
            onClick = sheet::open,
            modifier = Modifier.glassSheetOrigin(sheet),
        )
    }
    GlassSheet(sheet, title = stringResource(R.string.app_excluded_add)) {
        FolderBrowser(
            pickText = stringResource(R.string.app_excluded_pick),
            pickedText = stringResource(R.string.app_excluded_already),
            isPicked = { path -> path in excluded },
            onPick = { path ->
                sheet.close()
                model.launch { library.excludeFolder(path) }
            },
        )
    }
}

@Composable
private fun HiddenSection(hidden: List<TitleCard>) {
    val model = rememberUiModel()
    val library = LocalContext.current.frameServices.library

    SettingsSection(Setting.HIDDEN_TITLES) {
        if (hidden.isEmpty()) {
            SettingRow(title = stringResource(R.string.app_hidden_empty))
        }
        hidden.forEachIndexed { index, card ->
            if (index > 0) SettingsDivider()
            SettingRow(
                title = card.name,
                description = card.year?.let { localNumber(it) },
                trailing = {
                    TextButton(onClick = { model.launch { library.unhideTitle(card.id) } }) {
                        Text(
                            text = stringResource(R.string.app_hidden_restore),
                            style = FrameType.Label,
                            color = FrameColors.Accent,
                        )
                    }
                },
            )
        }
    }
}

/**
 * How Library is laid out (owner requests of 2026-11-22): whether Folders list every folder at once or as a tree,
 * and the way back from an order of the filter chips the owner dragged them into.
 */
@Composable
private fun LayoutSection(settings: AppSettings) {
    val model = rememberUiModel()
    val moved = !ChipOrder.isDefault(settings.libraryChips)

    SettingsSection(stringResource(R.string.app_library_section_layout)) {
        ChoiceRow(
            setting = Setting.FOLDERS_VIEW,
            options = listOf(
                FoldersMode.FLAT to stringResource(R.string.app_folders_view_flat),
                FoldersMode.TREE to stringResource(R.string.app_folders_view_tree),
            ),
            selected = settings.foldersView,
            onSelect = { mode -> model.updateSettings { it.copy(foldersMode = mode) } },
        )
        SettingsDivider()
        SettingRow(
            setting = Setting.CHIPS_RESET,
            value = if (moved) null else stringResource(R.string.app_chips_order_default),
            onClick = if (moved) {
                { model.updateSettings { it.copy(libraryChips = null) } }
            } else {
                null
            },
        )
    }
}

@Composable
private fun ShowSection(settings: AppSettings) {
    val model = rememberUiModel()

    SettingsSection(stringResource(R.string.app_library_section_show)) {
        ToggleRow(
            setting = Setting.CINEMA_MODE,
            checked = settings.cinemaMode,
            onChange = { value -> model.updateSettings { it.copy(cinemaMode = value) } },
        )
        SettingsDivider()
        ToggleRow(
            setting = Setting.HIDE_UNSEEN_STILLS,
            checked = settings.hideUnseenStills,
            onChange = { value -> model.updateSettings { it.copy(hideUnseenStills = value) } },
        )
        SettingsDivider()
        ToggleRow(
            setting = Setting.SHOW_UNAVAILABLE,
            checked = settings.showUnavailable,
            onChange = { value -> model.updateSettings { it.copy(showUnavailable = value) } },
        )
        SettingsDivider()
        ToggleRow(
            setting = Setting.SCAN_HIDDEN,
            checked = settings.scanHiddenFolders,
            onChange = { value -> model.updateSettings { it.copy(scanHiddenFolders = value) } },
        )
        SettingsDivider()
        ToggleRow(
            setting = Setting.SCAN_NOMEDIA,
            checked = settings.scanNomediaFolders,
            onChange = { value -> model.updateSettings { it.copy(scanNomediaFolders = value) } },
        )
    }
}
