package com.frameglass.player.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameglass.data.api.BarSection
import com.frameglass.data.api.BarSections
import com.frameglass.data.api.barOrder
import com.frameglass.data.api.visibleSections
import com.frameglass.data.api.withOrder
import com.frameglass.data.api.withSections
import com.frameglass.glass.FrameColors
import com.frameglass.glass.FrameMotion
import com.frameglass.glass.FrameSizes
import com.frameglass.glass.FrameSpacing
import com.frameglass.glass.FrameType
import com.frameglass.glass.GlassTab
import com.frameglass.glass.LiquidTabBar
import com.frameglass.glass.TileHue
import com.frameglass.player.R
import com.frameglass.player.nav.TabRules
import com.frameglass.player.nav.icon
import com.frameglass.player.nav.label
import com.frameglass.player.ui.rememberUiModel

private val BarSection.hue: TileHue
    get() = when (this) {
        BarSection.HOME -> TileHue.Blue
        BarSection.FOLDERS -> TileHue.Amber
        BarSection.LIBRARY -> TileHue.Indigo
        BarSection.SEARCH -> TileHue.Teal
        BarSection.SETTINGS -> TileHue.Grey
    }

/** The row of a section on this page, which is where search finds it. Its name and its hint come from there. */
internal val BarSection.setting: Setting
    get() = when (this) {
        BarSection.HOME -> Setting.BAR_HOME
        BarSection.FOLDERS -> Setting.BAR_FOLDERS
        BarSection.LIBRARY -> Setting.BAR_LIBRARY
        BarSection.SEARCH -> Setting.BAR_SEARCH
        BarSection.SETTINGS -> Setting.BAR_SETTINGS
    }

// The preview bar and its caption stand over the end of the list.
private val PreviewSpace = FrameSizes.TabBarShownClearance + FrameSpacing.S32

/**
 * «أقسام الشريط» (owner requests of 2026-11-22 and 2026-11-29): which of the main pages have a tab, and in what
 * order. A switch applies at once. The last page of videos that is on cannot be turned off, and its row says so.
 * A row is dragged by the handle at its end to another place: the others make way, and the order is saved when the
 * finger lets go. A section that is off keeps its place, so it comes back there. The bar at the bottom is the real
 * one, fed with the choice as it stands and with the order of a drag while it lasts, so its new width, its tabs
 * and their order are seen before leaving the page; a tap or a drag on it moves only its own pill.
 */
@Composable
internal fun BarSectionsScreen() {
    val model = rememberUiModel()
    val settings by model.settings.collectAsStateWithLifecycle()
    val enabled = settings?.visibleSections() ?: BarSections.Default
    val saved = settings?.barOrder() ?: BarSections.DefaultOrder
    var tried by remember { mutableStateOf<BarSection?>(null) }
    val reorder = rememberReorderState<BarSection>()
    val order = reorder.order(saved)
    val shown = order.filter { it in enabled }
    val pillOn = TabRules.shown(tried, shown)

    Box(Modifier.fillMaxSize()) {
        SettingsPage(stringResource(R.string.app_settings_bar)) {
            item(key = "sections") {
                SettingsSection(stringResource(R.string.app_bar_sections)) {
                    ReorderList(reorder, saved, onSave = { next -> model.updateSettings { it.withOrder(next) } }) { section, modifier, handle ->
                        val on = section in enabled
                        val held = on && !BarSections.canTurnOff(section, enabled)
                        SettingsSwitchLink(
                            setting = section.setting,
                            icon = section.icon,
                            hue = section.hue,
                            // The last page of videos that is on says why its switch does not move.
                            description = if (held) stringResource(R.string.app_bar_last) else section.setting.hintText().orEmpty(),
                            checked = on,
                            enabled = !held,
                            // Worked out from what is stored at that moment, so two quick taps cannot empty the bar.
                            onChange = { want ->
                                model.updateSettings {
                                    it.withSections(BarSections.toggle(it.visibleSections(), section, want, it.barOrder()))
                                }
                            },
                            modifier = modifier,
                            trailing = handle,
                        )
                    }
                }
            }
            item(key = "note") {
                Text(
                    text = stringResource(R.string.app_bar_note),
                    style = FrameType.Label,
                    color = FrameColors.SecondaryText,
                    modifier = Modifier.padding(horizontal = FrameSpacing.S8, vertical = FrameSpacing.S8),
                )
            }
            item(key = "previewSpace") { Spacer(Modifier.height(PreviewSpace)) }
        }
        AnimatedVisibility(
            visible = shown.size > 1,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(FrameMotion.effects()),
            exit = fadeOut(FrameMotion.effects()),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(FrameSpacing.S8),
            ) {
                Text(
                    text = stringResource(R.string.app_bar_preview),
                    style = FrameType.Caption,
                    color = FrameColors.SecondaryText,
                )
                LiquidTabBar(
                    tabs = shown.map { GlassTab(stringResource(it.label), it.icon, key = it.id) },
                    selectedIndex = shown.indexOf(pillOn).coerceAtLeast(0),
                    onSelect = { index -> tried = shown.getOrNull(index) },
                )
            }
        }
    }
}
