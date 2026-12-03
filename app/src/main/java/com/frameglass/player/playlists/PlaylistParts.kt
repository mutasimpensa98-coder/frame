package com.frameglass.player.playlists

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.frameglass.data.api.PlaylistRules
import com.frameglass.data.api.PlaylistSource
import com.frameglass.glass.CoverImage
import com.frameglass.glass.FrameColors
import com.frameglass.glass.FrameShapes
import com.frameglass.glass.FrameSpacing
import com.frameglass.glass.FrameTheme
import com.frameglass.glass.FrameType
import com.frameglass.glass.GlassRow
import com.frameglass.glass.GlassSheet
import com.frameglass.glass.GlassSheetState
import com.frameglass.glass.OutlinePill
import com.frameglass.glass.WhitePill
import com.frameglass.glass.bidiIsolate
import com.frameglass.player.R
import com.frameglass.player.ui.DangerPill
import com.frameglass.player.ui.FrameTextField
import com.frameglass.player.ui.durationLabel
import com.frameglass.player.ui.metaLine
import com.frameglass.player.ui.rememberUiModel

private const val MillisPerMinute = 60_000L
private val CoverGap = 1.dp

/** "12 videos  •  3h 20m": how much a playlist holds. The length counts only what is on storage. */
@Composable
internal fun playlistFacts(count: Int, durationMs: Long): String {
    val minutes = ((durationMs + MillisPerMinute / 2) / MillisPerMinute).toInt()
    return metaLine(
        listOfNotNull(
            pluralStringResource(R.plurals.app_videos, count, count),
            durationLabel(minutes).takeIf { minutes > 0 },
        ),
    )
}

/**
 * The cover of a playlist, made from the pictures of its first videos: one picture whole, or up to four in a
 * square of quarters. A list with no picture yet shows the playlist mark.
 */
@Composable
internal fun PlaylistCover(covers: List<String>, modifier: Modifier = Modifier) {
    Box(modifier.clip(FrameShapes.Poster).background(FrameColors.Elevated), contentAlignment = Alignment.Center) {
        when {
            covers.isEmpty() -> Icon(
                Icons.AutoMirrored.Rounded.PlaylistPlay,
                null,
                Modifier.size(28.dp),
                tint = FrameColors.SecondaryText,
            )
            covers.size == 1 -> CoverImage(covers.first(), null, Modifier.fillMaxSize(), RectangleShape)
            else -> Column(Modifier.fillMaxSize()) {
                for (line in 0 until 2) {
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        for (cell in 0 until 2) {
                            val path = covers.getOrNull(line * 2 + cell)
                            Box(Modifier.weight(1f).fillMaxSize().padding(CoverGap)) {
                                if (path != null) CoverImage(path, null, Modifier.fillMaxSize(), RectangleShape)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * "Play all" and "Shuffle" over a list that is not a playlist: a folder's videos (owner request of 2026-11-29). They
 * start a queue of what the list holds now, and save nothing.
 */
@Composable
internal fun QueueButtons(onPlay: () -> Unit, onShuffle: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(FrameSpacing.S8)) {
        OutlinePill(stringResource(R.string.app_playlist_play_all), onPlay, icon = Icons.Rounded.PlayArrow)
        OutlinePill(stringResource(R.string.app_playlist_shuffle), onShuffle, icon = Icons.Rounded.Shuffle)
    }
}

/**
 * The "Add to playlist" row of a long-press menu. [sources] is read when the row is tapped; [onPicked] closes the
 * menu, and the sheet that asks which list opens in its place.
 */
@Composable
internal fun AddToPlaylistRow(supporting: String? = null, onPicked: () -> Unit, sources: () -> List<PlaylistSource>) {
    val model = rememberUiModel()
    GlassRow(
        text = stringResource(R.string.app_playlist_add),
        supporting = supporting,
        icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
        onClick = {
            onPicked()
            model.playlists.ask(sources())
        },
    )
}

/** A sheet that asks for a playlist's name: for a new list and for a rename. [action] is the word on its button. */
@Composable
internal fun PlaylistNameSheet(state: GlassSheetState, title: String, initial: String, action: String, onSave: (String) -> Unit) {
    GlassSheet(state, title = title) {
        PlaylistNameField(initial, action, resetKey = state.isOpen, onSave = onSave)
    }
}

/** The name field with its button. The button waits for a name that is not blank. */
@Composable
internal fun PlaylistNameField(initial: String, action: String, resetKey: Any?, onSave: (String) -> Unit) {
    var name by rememberSaveable(resetKey, initial) { mutableStateOf(initial) }
    val clean = PlaylistRules.name(name)
    FrameTextField(
        value = name,
        onValueChange = { name = it.take(PlaylistRules.MAX_NAME) },
        placeholder = stringResource(R.string.app_playlist_name),
        onSubmit = { clean?.let(onSave) },
    )
    WhitePill(
        text = action,
        onClick = { clean?.let(onSave) },
        enabled = clean != null,
        modifier = Modifier.fillMaxWidth().padding(top = FrameSpacing.S8),
    )
}

/**
 * The confirmation before a playlist is deleted. Only the list goes, never a video file, and the sheet says so. The
 * red button is never the default: it takes its own tap.
 */
@Composable
internal fun DeletePlaylistSheet(state: GlassSheetState, name: String, onDelete: () -> Unit) {
    GlassSheet(state, title = stringResource(R.string.app_playlist_delete_title, bidiIsolate(name))) {
        Text(
            text = stringResource(R.string.app_playlist_delete_body),
            style = FrameType.Body,
            color = FrameTheme.colors.secondaryContent,
            modifier = Modifier.padding(horizontal = FrameSpacing.S8),
        )
        DangerPill(
            text = stringResource(R.string.app_playlist_delete),
            onClick = {
                state.close()
                onDelete()
            },
            modifier = Modifier.fillMaxWidth().padding(top = FrameSpacing.S8),
        )
        OutlinePill(stringResource(R.string.app_cancel), state::close, Modifier.fillMaxWidth())
    }
}
