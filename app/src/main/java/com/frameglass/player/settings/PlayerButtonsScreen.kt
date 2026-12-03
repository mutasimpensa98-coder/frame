package com.frameglass.player.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameglass.data.api.PlayerButton
import com.frameglass.data.api.PlayerButtons
import com.frameglass.data.api.playerButtonOrder
import com.frameglass.data.api.playerButtonRow
import com.frameglass.data.api.withPlayerButtonOrder
import com.frameglass.data.api.withPlayerButtons
import com.frameglass.glass.FrameColors
import com.frameglass.glass.FrameSpacing
import com.frameglass.glass.FrameType
import com.frameglass.glass.TileHue
import com.frameglass.player.R
import com.frameglass.player.ui.rememberUiModel

// The same glyphs as the player's row, so a button is recognised on both sides.
private val PlayerButton.icon: ImageVector
    get() = when (this) {
        PlayerButton.SUBTITLES -> Icons.Rounded.ClosedCaption
        PlayerButton.AUDIO -> Icons.Rounded.Speaker
        PlayerButton.SPEED -> Icons.Rounded.Speed
        PlayerButton.FIT -> Icons.Rounded.AspectRatio
        PlayerButton.EPISODES -> Icons.Rounded.VideoLibrary
        PlayerButton.SCREENSHOT -> Icons.Rounded.PhotoCamera
        PlayerButton.SLEEP -> Icons.Rounded.Bedtime
        PlayerButton.AB_LOOP -> Icons.Rounded.Repeat
        PlayerButton.ROTATE -> Icons.Rounded.ScreenRotation
        PlayerButton.REPEAT -> Icons.Rounded.Loop
        PlayerButton.SHUFFLE -> Icons.Rounded.Shuffle
        PlayerButton.QUEUE -> Icons.AutoMirrored.Rounded.PlaylistPlay
    }

private val PlayerButton.hue: TileHue
    get() = when (this) {
        PlayerButton.SUBTITLES -> TileHue.Blue
        PlayerButton.AUDIO -> TileHue.Teal
        PlayerButton.SPEED -> TileHue.Orange
        PlayerButton.FIT -> TileHue.Indigo
        PlayerButton.EPISODES -> TileHue.Violet
        PlayerButton.SCREENSHOT -> TileHue.Pink
        PlayerButton.SLEEP -> TileHue.Sky
        PlayerButton.AB_LOOP -> TileHue.Green
        PlayerButton.ROTATE -> TileHue.Grey
        PlayerButton.REPEAT -> TileHue.Amber
        PlayerButton.SHUFFLE -> TileHue.Red
        PlayerButton.QUEUE -> TileHue.Blue
    }

@get:StringRes
private val PlayerButton.title: Int
    get() = when (this) {
        PlayerButton.SUBTITLES -> R.string.app_button_subtitles
        PlayerButton.AUDIO -> R.string.app_button_audio
        PlayerButton.SPEED -> R.string.app_button_speed
        PlayerButton.FIT -> R.string.app_button_fit
        PlayerButton.EPISODES -> R.string.app_button_episodes
        PlayerButton.SCREENSHOT -> R.string.app_button_screenshot
        PlayerButton.SLEEP -> R.string.app_button_sleep
        PlayerButton.AB_LOOP -> R.string.app_button_abloop
        PlayerButton.ROTATE -> R.string.app_button_rotate
        PlayerButton.REPEAT -> R.string.app_button_repeat
        PlayerButton.SHUFFLE -> R.string.app_button_shuffle
        PlayerButton.QUEUE -> R.string.app_button_queue
    }

@get:StringRes
private val PlayerButton.hint: Int
    get() = when (this) {
        PlayerButton.SUBTITLES -> R.string.app_button_subtitles_hint
        PlayerButton.AUDIO -> R.string.app_button_audio_hint
        PlayerButton.SPEED -> R.string.app_button_speed_hint
        PlayerButton.FIT -> R.string.app_button_fit_hint
        PlayerButton.EPISODES -> R.string.app_button_episodes_hint
        PlayerButton.SCREENSHOT -> R.string.app_button_screenshot_hint
        PlayerButton.SLEEP -> R.string.app_button_sleep_hint
        PlayerButton.AB_LOOP -> R.string.app_button_abloop_hint
        PlayerButton.ROTATE -> R.string.app_button_rotate_hint
        PlayerButton.REPEAT -> R.string.app_button_repeat_hint
        PlayerButton.SHUFFLE -> R.string.app_button_shuffle_hint
        PlayerButton.QUEUE -> R.string.app_button_queue_hint
    }

/**
 * «اختيار أزرار المشغل» (owner request of 2026-11-29): the optional buttons of the player's lower row, each with a
 * switch, in the owner's order, which a drag of the handle changes, as on the Bar sections page. Play and pause, the
 * seek bar, back, lock and ⋮ More are fixed. A button that is off is never out of reach: More lists it.
 */
@Composable
internal fun PlayerButtonsScreen() {
    val model = rememberUiModel()
    val settings by model.settings.collectAsStateWithLifecycle()
    val enabled = settings?.playerButtonRow() ?: PlayerButtons.Default
    val saved = settings?.playerButtonOrder() ?: PlayerButtons.DefaultOrder
    val reorder = rememberReorderState<PlayerButton>()

    SettingsPage(stringResource(R.string.app_settings_player_buttons)) {
        item(key = "buttons") {
            SettingsSection(stringResource(R.string.app_player_buttons_section)) {
                ReorderList(
                    state = reorder,
                    saved = saved,
                    onSave = { next -> model.updateSettings { it.withPlayerButtonOrder(next) } },
                ) { button, modifier, handle ->
                    SettingsSwitchLink(
                        icon = button.icon,
                        hue = button.hue,
                        title = stringResource(button.title),
                        description = stringResource(button.hint),
                        checked = button in enabled,
                        // Worked out from what is stored at that moment, so two quick taps both count.
                        onChange = { want ->
                            model.updateSettings {
                                it.withPlayerButtons(PlayerButtons.toggle(it.playerButtonRow(), button, want, it.playerButtonOrder()))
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
                text = stringResource(R.string.app_player_buttons_note),
                style = FrameType.Label,
                color = FrameColors.SecondaryText,
                modifier = Modifier.padding(horizontal = FrameSpacing.S8, vertical = FrameSpacing.S8),
            )
        }
    }
}
