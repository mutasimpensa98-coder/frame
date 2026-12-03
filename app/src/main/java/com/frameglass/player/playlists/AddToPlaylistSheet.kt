package com.frameglass.player.playlists

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameglass.data.api.PlaylistCard
import com.frameglass.data.api.frameServices
import com.frameglass.data.api.playlists
import com.frameglass.glass.ActivityLine
import com.frameglass.glass.FrameSpacing
import com.frameglass.glass.FrameTheme
import com.frameglass.glass.FrameType
import com.frameglass.glass.GlassRow
import com.frameglass.glass.GlassSheet
import com.frameglass.glass.OutlinePill
import com.frameglass.glass.WhitePill
import com.frameglass.glass.bidiIsolate
import com.frameglass.glass.rememberGlassSheetState
import com.frameglass.player.R
import com.frameglass.player.model.PlaylistOutcome
import com.frameglass.player.nav.LocalNavigator
import com.frameglass.player.nav.Route
import com.frameglass.player.ui.rememberUiModel

/**
 * "Add to playlist" (owner request of 2026-11-29): one sheet at the root for every menu and for the selection bar.
 * It lists a new list first, then the lists the owner has, and after the add it says how many videos joined and how
 * many were there already. An add goes on when the screen behind it closes, so the sheet lives with the whole app.
 */
@Composable
internal fun AddToPlaylistSheet() {
    val flow = rememberUiModel().playlists
    val navigator = LocalNavigator.current
    val sheet = rememberGlassSheetState()
    val asking = flow.asking != null
    val ended = flow.outcome

    LaunchedEffect(asking, flow.adding, ended) {
        if (asking || flow.adding || ended != null) sheet.open() else sheet.close()
    }
    LaunchedEffect(sheet.isOpen) {
        if (!sheet.isOpen) flow.dismiss()
    }

    // The sheet is still sliding away when the outcome clears, so it keeps showing the last one.
    var last by remember { mutableStateOf(ended) }
    if (ended != null) last = ended
    val outcome = if (asking || flow.adding) null else last

    GlassSheet(sheet, title = stringResource(R.string.app_playlist_add)) {
        when {
            flow.adding -> ActivityLine(Modifier.fillMaxWidth())
            outcome != null -> {
                Text(
                    text = outcomeText(outcome),
                    style = FrameType.Body,
                    color = FrameTheme.colors.content,
                    modifier = Modifier.padding(horizontal = FrameSpacing.S8),
                )
                if (outcome is PlaylistOutcome.Added) {
                    WhitePill(
                        text = stringResource(R.string.app_playlist_open),
                        onClick = {
                            sheet.close()
                            navigator.push(Route.Playlist(outcome.playlistId))
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = FrameSpacing.S8),
                    )
                }
                OutlinePill(stringResource(R.string.app_ok), sheet::close, Modifier.fillMaxWidth())
            }
            else -> PickList(sheet.isOpen, onNew = flow::addToNew, onPick = { flow.addTo(it.id, it.name) })
        }
    }
}

@Composable
private fun outcomeText(outcome: PlaylistOutcome): String = when (outcome) {
    PlaylistOutcome.Nothing -> stringResource(R.string.app_playlist_nothing)
    PlaylistOutcome.Failed -> stringResource(R.string.app_playlist_failed)
    is PlaylistOutcome.Added -> {
        val name = bidiIsolate(outcome.name)
        val added = if (outcome.added == 0) {
            stringResource(R.string.app_playlist_all_already, name)
        } else {
            pluralStringResource(R.plurals.app_playlist_added, outcome.added, outcome.added, name)
        }
        val already = pluralStringResource(R.plurals.app_playlist_already, outcome.already, outcome.already)
        if (outcome.added > 0 && outcome.already > 0) "$added\n$already" else added
    }
}

/** A new list first: its row opens a name field in its place. Then every list the owner has, the newest first. */
@Composable
private fun PickList(open: Boolean, onNew: (String) -> Unit, onPick: (PlaylistCard) -> Unit) {
    val playlists = LocalContext.current.frameServices.playlists
    val lists by remember(playlists) { playlists.all }.collectAsStateWithLifecycle(emptyList())
    // With no list yet there is only a new one to make, so its field is open from the start.
    var naming by remember(open) { mutableStateOf(false) }
    if (naming || lists.isEmpty()) {
        PlaylistNameField("", stringResource(R.string.app_playlist_create_add), resetKey = open, onSave = onNew)
    } else {
        GlassRow(
            text = stringResource(R.string.app_playlist_new),
            icon = Icons.Rounded.Add,
            onClick = { naming = true },
        )
    }
    lists.forEach { list ->
        GlassRow(
            text = bidiIsolate(list.name),
            supporting = playlistFacts(list.count, list.durationMs),
            onClick = { onPick(list) },
        )
    }
}
