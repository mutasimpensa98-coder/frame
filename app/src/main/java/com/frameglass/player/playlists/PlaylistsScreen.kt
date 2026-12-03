package com.frameglass.player.playlists

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameglass.data.api.PlaylistCard
import com.frameglass.data.api.Playlists
import com.frameglass.data.api.frameServices
import com.frameglass.data.api.playlists
import com.frameglass.glass.FrameColors
import com.frameglass.glass.FrameShapes
import com.frameglass.glass.FrameSizes
import com.frameglass.glass.FrameSpacing
import com.frameglass.glass.FrameType
import com.frameglass.glass.GlassIconButton
import com.frameglass.glass.GlassRow
import com.frameglass.glass.GlassSheet
import com.frameglass.glass.GlassSource
import com.frameglass.glass.PressableGlass
import com.frameglass.glass.TopGlassBar
import com.frameglass.glass.bidiIsolate
import com.frameglass.glass.glassScrolled
import com.frameglass.glass.glassSheetOrigin
import com.frameglass.glass.rememberGlassSheetState
import com.frameglass.player.R
import com.frameglass.player.library.BackButton
import com.frameglass.player.nav.LocalNavigator
import com.frameglass.player.nav.Navigator
import com.frameglass.player.nav.Route
import com.frameglass.player.ui.CenteredMessage
import com.frameglass.player.ui.navigationInset
import com.frameglass.player.ui.rememberUiModel
import com.frameglass.player.ui.statusInset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val CoverWidth = 112.dp
private const val NothingToPlayAlpha = 0.45f

/** Plays one playlist from its first video, or shuffled, without opening its page. Nothing on storage plays nothing. */
internal fun CoroutineScope.playPlaylist(playlists: Playlists, navigator: Navigator, id: Long, shuffle: Boolean) {
    launch {
        val view = playlists.playlist(id).first() ?: return@launch
        QueueStarts.of(view.queueItems(), shuffle)?.let(navigator::playQueue)
    }
}

/**
 * «قوائم التشغيل» (owner request of 2026-11-29): every playlist the owner made, the one changed last first, each
 * with a cover from its first videos, how many it holds and how long they run. A tap opens a list. A long press
 * plays it, shuffles it, renames it or deletes it. The plus in the bar makes a new, empty one.
 */
@Composable
internal fun PlaylistsScreen() {
    val model = rememberUiModel()
    val navigator = LocalNavigator.current
    val playlists = LocalContext.current.frameServices.playlists
    val scope = rememberCoroutineScope()
    val loaded by remember(playlists) { playlists.all }.collectAsStateWithLifecycle(null as List<PlaylistCard>?)
    val list = rememberLazyListState()
    val newSheet = rememberGlassSheetState()
    val menu = rememberGlassSheetState()
    val rename = rememberGlassSheetState()
    val delete = rememberGlassSheetState()
    // The list a long press landed on. It stays while its sheets slide away.
    var picked by remember { mutableStateOf<PlaylistCard?>(null) }
    val top = statusInset() + FrameSizes.TopBarHeight
    val bottom = navigationInset() + FrameSpacing.S24

    GlassSource(Modifier.fillMaxSize().background(FrameColors.Canvas)) {
        val lists = loaded
        when {
            lists == null -> Unit
            lists.isEmpty() -> CenteredMessage(
                title = stringResource(R.string.app_playlists_empty_title),
                body = stringResource(R.string.app_playlists_empty_body),
            )
            else -> LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = top, bottom = bottom),
            ) {
                items(lists, key = { it.id }) { card ->
                    PlaylistCardRow(
                        card = card,
                        onClick = { navigator.push(Route.Playlist(card.id)) },
                        onLongClick = {
                            picked = card
                            menu.open()
                        },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }
    TopGlassBar(
        title = stringResource(R.string.app_playlists),
        scrolled = { list.glassScrolled() },
        navigation = { BackButton() },
        actions = {
            GlassIconButton(
                icon = Icons.Rounded.Add,
                contentDescription = stringResource(R.string.app_playlist_new),
                onClick = newSheet::open,
                modifier = Modifier.glassSheetOrigin(newSheet),
            )
        },
    )

    PlaylistNameSheet(newSheet, stringResource(R.string.app_playlist_new), "", stringResource(R.string.app_playlist_create)) { name ->
        newSheet.close()
        // A new list opens at once, so the owner sees where its videos will go.
        model.launch { playlists.create(name)?.let { navigator.push(Route.Playlist(it)) } }
    }
    val card = picked
    GlassSheet(menu, title = card?.name) {
        if (card != null) {
            if (card.playable) {
                GlassRow(
                    text = stringResource(R.string.app_play),
                    icon = Icons.Rounded.PlayArrow,
                    onClick = {
                        menu.close()
                        scope.playPlaylist(playlists, navigator, card.id, shuffle = false)
                    },
                )
                GlassRow(
                    text = stringResource(R.string.app_playlist_shuffle),
                    icon = Icons.Rounded.Shuffle,
                    onClick = {
                        menu.close()
                        scope.playPlaylist(playlists, navigator, card.id, shuffle = true)
                    },
                )
            }
            GlassRow(
                text = stringResource(R.string.app_playlist_rename),
                icon = Icons.Rounded.Edit,
                onClick = {
                    menu.close()
                    rename.open()
                },
            )
            GlassRow(
                text = stringResource(R.string.app_playlist_delete),
                icon = Icons.Rounded.DeleteOutline,
                onClick = {
                    menu.close()
                    delete.open()
                },
            )
        }
    }
    PlaylistNameSheet(rename, stringResource(R.string.app_playlist_rename), card?.name.orEmpty(), stringResource(R.string.app_playlist_save)) { name ->
        rename.close()
        card?.let { model.launch { playlists.rename(it.id, name) } }
    }
    DeletePlaylistSheet(delete, card?.name.orEmpty()) {
        card?.let { model.launch { playlists.delete(it.id) } }
    }
}

/** One playlist as a row: its cover, its name, and how much it holds. */
@Composable
private fun PlaylistCardRow(card: PlaylistCard, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier) {
    PressableGlass(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().padding(horizontal = FrameSpacing.S16, vertical = FrameSpacing.S4),
        shape = FrameShapes.Poster,
        onLongClick = onLongClick,
        highlight = false,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(FrameSpacing.S12),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlaylistCover(
                covers = card.covers,
                modifier = Modifier
                    .width(CoverWidth)
                    .aspectRatio(FrameSizes.LandscapeRatio)
                    // A list with nothing on storage has nothing to play, and reads so before it is opened.
                    .alpha(if (card.playable || card.count == 0) 1f else NothingToPlayAlpha),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(FrameSpacing.S4)) {
                Text(
                    text = bidiIsolate(card.name),
                    style = FrameType.Body.copy(fontWeight = FontWeight.W600),
                    color = FrameColors.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = playlistFacts(card.count, card.durationMs),
                    style = FrameType.Caption,
                    color = FrameColors.SecondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
