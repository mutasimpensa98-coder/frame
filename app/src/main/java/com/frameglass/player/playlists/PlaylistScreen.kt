package com.frameglass.player.playlists

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameglass.data.api.PlaylistEntry
import com.frameglass.data.api.PlaylistRules
import com.frameglass.data.api.PlaylistView
import com.frameglass.data.api.frameServices
import com.frameglass.data.api.playlists
import com.frameglass.glass.ChipDragRules
import com.frameglass.glass.EffectsLevel
import com.frameglass.glass.FrameColors
import com.frameglass.glass.FrameMotion
import com.frameglass.glass.FrameShapes
import com.frameglass.glass.FrameSizes
import com.frameglass.glass.FrameSpacing
import com.frameglass.glass.FrameType
import com.frameglass.glass.GlassIconButton
import com.frameglass.glass.GlassMenu
import com.frameglass.glass.GlassRow
import com.frameglass.glass.GlassSource
import com.frameglass.glass.OutlinePill
import com.frameglass.glass.PressableGlass
import com.frameglass.glass.ProgressLine
import com.frameglass.glass.SegmentTickHaptic
import com.frameglass.glass.SpoilerArt
import com.frameglass.glass.TopGlassBar
import com.frameglass.glass.WhitePill
import com.frameglass.glass.bidiIsolate
import com.frameglass.glass.frameCanvas
import com.frameglass.glass.glassScrolled
import com.frameglass.glass.glassSheetOrigin
import com.frameglass.glass.rememberEffectsLevel
import com.frameglass.glass.rememberGlassSheetState
import com.frameglass.player.R
import com.frameglass.player.library.BackButton
import com.frameglass.player.nav.LocalNavigator
import com.frameglass.player.ui.GridMessage
import com.frameglass.player.ui.clockLabel
import com.frameglass.player.ui.metaLine
import com.frameglass.player.ui.navigationInset
import com.frameglass.player.ui.rememberUiModel
import com.frameglass.player.ui.statusInset
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val ThumbnailWidth = 112.dp
private val HandleSize = 48.dp
private val RemoveSize = 40.dp
private const val GoneAlpha = 0.42f
private const val LiftScale = 1.02f
private val LiftShadow = 8.dp

// A row pushed past an edge of the list scrolls it: at full speed once it is this far out.
private val EdgeZone = 32.dp
private val EdgeSpeed = 900.dp

/** The header is the one item above the rows, so a row's place in the list is its place in the playlist plus this. */
private const val FirstRow = 1
private const val HeaderKey = "header"
private const val EmptyKey = "empty"

/** What the page holds once the playlist was read: the list, or null when it has been deleted. */
private class Loaded(val view: PlaylistView?)

/**
 * One playlist (owner request of 2026-11-29): its videos in order, with Play and Shuffle on top. A tap on a video
 * plays the list from there. A video is dragged to another place by the handle at its end, and taken out of the
 * list by the × beside it, which never touches its file. A video whose file is gone stays in its place, dimmed, and
 * playback skips it. The menu in the bar renames the list or deletes it, after a confirmation.
 */
@Composable
internal fun PlaylistScreen(id: Long) {
    val model = rememberUiModel()
    val navigator = LocalNavigator.current
    val playlists = LocalContext.current.frameServices.playlists
    val loaded by remember(playlists, id) { playlists.playlist(id).map(::Loaded) }.collectAsStateWithLifecycle(null as Loaded?)
    val view = loaded?.view
    val list = rememberLazyListState()
    val rename = rememberGlassSheetState()
    val delete = rememberGlassSheetState()
    // A list deleted from here, or from another page, has no page left to show. The page leaves once: a second
    // answer while it fades out must not take the page under it along.
    var left by remember { mutableStateOf(false) }
    LaunchedEffect(loaded) {
        if (loaded != null && loaded?.view == null && !left) {
            left = true
            navigator.back()
        }
    }
    val top = statusInset() + FrameSizes.TopBarHeight
    val bottom = navigationInset() + FrameSpacing.S24

    fun play(startIndex: Int, shuffle: Boolean) {
        val current = view ?: return
        QueueStarts.of(current.queueItems(), shuffle, startIndex)?.let(navigator::playQueue)
    }

    GlassSource(Modifier.fillMaxSize().frameCanvas()) {
        if (view != null) {
            PlaylistRows(
                view = view,
                list = list,
                contentPadding = PaddingValues(top = top, bottom = bottom),
                onPlay = { play(0, shuffle = false) },
                onShuffle = { play(0, shuffle = true) },
                onPlayFrom = { index -> play(index, shuffle = false) },
                onRemove = { entry -> model.launch { playlists.remove(id, entry.itemId) } },
                onArrange = { order -> model.launch { playlists.arrange(id, order) } },
            )
        }
    }
    TopGlassBar(
        title = view?.name.orEmpty(),
        scrolled = { list.glassScrolled() },
        navigation = { BackButton() },
        actions = {
            Box {
                var open by remember { mutableStateOf(false) }
                GlassIconButton(
                    icon = Icons.Rounded.MoreVert,
                    contentDescription = stringResource(R.string.app_more),
                    onClick = { open = true },
                    modifier = Modifier.glassSheetOrigin(rename).glassSheetOrigin(delete),
                )
                GlassMenu(expanded = open, onDismiss = { open = false }) {
                    GlassRow(
                        text = stringResource(R.string.app_playlist_rename),
                        icon = Icons.Rounded.Edit,
                        onClick = {
                            open = false
                            rename.open()
                        },
                    )
                    GlassRow(
                        text = stringResource(R.string.app_playlist_delete),
                        icon = Icons.Rounded.DeleteOutline,
                        onClick = {
                            open = false
                            delete.open()
                        },
                    )
                }
            }
        },
    )
    PlaylistNameSheet(rename, stringResource(R.string.app_playlist_rename), view?.name.orEmpty(), stringResource(R.string.app_playlist_save)) { name ->
        rename.close()
        model.launch { playlists.rename(id, name) }
    }
    DeletePlaylistSheet(delete, view?.name.orEmpty()) {
        // The page leaves by itself once the list is gone.
        model.launch { playlists.delete(id) }
    }
}

/**
 * The videos of a playlist in a LazyColumn, so a list of hundreds scrolls as a short one does, with the drag of
 * [RowLift] over it. The order of a drag shows from the lift until the saved order catches up with the drop.
 */
@Composable
private fun PlaylistRows(
    view: PlaylistView,
    list: LazyListState,
    contentPadding: PaddingValues,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onPlayFrom: (Int) -> Unit,
    onRemove: (PlaylistEntry) -> Unit,
    onArrange: (List<Long>) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val reduced by rememberUpdatedState(rememberEffectsLevel() == EffectsLevel.Degraded)
    val density = LocalDensity.current
    val edgeZone = with(density) { EdgeZone.toPx() }
    val edgeSpeed = with(density) { EdgeSpeed.toPx() }
    val handleZone = with(density) { (HandleSize + FrameSpacing.S16).toPx() }
    val lift = remember(list) { RowLift(list) }
    val saved = remember(view.entries) { view.entries.map { it.itemId } }
    val byId = remember(view.entries) { view.entries.associateBy { it.itemId } }
    var dragged by remember { mutableStateOf<List<Long>?>(null) }
    val order = (dragged ?: saved).mapNotNull(byId::get)
    val latestSaved by rememberUpdatedState(saved)
    val arrange by rememberUpdatedState(onArrange)
    // The row that was just dropped glides from under the finger to its place.
    var settling by remember { mutableStateOf<Long?>(null) }
    val settle = remember { Animatable(0f) }
    val dragLabel = stringResource(R.string.app_bar_drag)
    val upLabel = stringResource(R.string.app_bar_move_up)
    val downLabel = stringResource(R.string.app_bar_move_down)

    // A saved order ends the drop's own order: it is that order saved, or something newer.
    LaunchedEffect(saved) {
        if (lift.key == null) dragged = null
    }

    fun raise(position: Float): Boolean {
        if (latestSaved.size < 2 || !lift.lift(position)) return false
        dragged = latestSaved
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        return true
    }

    fun trade(to: Int) {
        val now = dragged ?: return
        val at = lift.index
        if (at - FirstRow !in now.indices || to - FirstRow !in now.indices) return
        // The list keeps its first visible item in place by its key, so a trade there would scroll the list.
        if (at == list.firstVisibleItemIndex || to == list.firstVisibleItemIndex) {
            list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        }
        dragged = PlaylistRules.moved(now, at - FirstRow, to - FirstRow)
        lift.index = to
        haptics.performHapticFeedback(SegmentTickHaptic)
    }

    fun drop() {
        val key = lift.key ?: return
        val from = lift.from - FirstRow
        val to = lift.index - FirstRow
        val shift = lift.shift
        lift.drop()
        settling = key
        scope.launch {
            settle.snapTo(shift)
            settle.animateTo(0f, if (reduced) FrameMotion.effects() else FrameMotion.defaultSpatial())
            if (settling == key) settling = null
        }
        val next = RowDragRules.toSave(latestSaved, dragged, from, to)
        if (next != null) arrange(next) else dragged = null
    }

    // While a row is in the air: scroll the list when it is pushed past an edge, and trade places as it passes its
    // neighbours. Both are read each frame, so a finger held still at an edge keeps the list moving.
    LaunchedEffect(lift, lift.key != null) {
        if (lift.key == null) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val seconds = (now - last) / 1_000_000_000f
            last = now
            // The list runs under the top bar: what shows of it starts where its content does.
            val info = list.layoutInfo
            val shownEnd = (info.viewportEndOffset - info.afterContentPadding).toFloat()
            val speed = ChipDragRules.edgeSpeed(lift.overhang(0f, shownEnd), edgeZone, edgeSpeed)
            if (speed != 0f) list.scrollBy(speed * seconds)
            val target = lift.target()
            if (target >= 0) trade(target)
        }
    }

    LazyColumn(
        state = list,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(lift, rtl, handleZone) {
                awaitEachGesture {
                    // Watched before the rows and the list see the touch. Only a press on the column of handles,
                    // at the end edge, lifts a row; everywhere else a tap still plays and a drag still scrolls.
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val fromEnd = if (rtl) down.position.x else size.width - down.position.x
                    if (!RowDragRules.onHandle(fromEnd, handleZone)) return@awaitEachGesture
                    if (!raise(down.position.y + list.layoutInfo.viewportStartOffset)) return@awaitEachGesture
                    try {
                        // From here the touch is the drag's alone.
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change != null && change.pressed) lift.move(change.positionChangeIgnoreConsumed().y)
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                    } finally {
                        drop()
                    }
                }
            },
        contentPadding = contentPadding,
    ) {
        item(key = HeaderKey, contentType = HeaderKey) {
            PlaylistHeader(view, onPlay, onShuffle)
        }
        if (view.entries.isEmpty()) {
            item(key = EmptyKey, contentType = EmptyKey) {
                GridMessage(stringResource(R.string.app_playlist_empty), Modifier.padding(horizontal = FrameSpacing.S16))
            }
        }
        itemsIndexed(order, key = { _, entry -> entry.itemId }, contentType = { _, _ -> "video" }) { index, entry ->
            val lifted = entry.itemId == lift.key
            val landing = entry.itemId == settling
            val rise by animateFloatAsState(
                targetValue = if (lifted) 1f else 0f,
                animationSpec = if (reduced) FrameMotion.effects() else FrameMotion.fastSpatial(),
                label = "rowLift",
            )
            val raised = lifted || landing || rise > 0f
            PlaylistEntryRow(
                entry = entry,
                dragLabel = dragLabel,
                onClick = { onPlayFrom(saved.indexOf(entry.itemId)) },
                onRemove = { onRemove(entry) },
                modifier = Modifier
                    .zIndex(if (raised) 1f else 0f)
                    // The row in the air is placed by the finger, and the others slide to make room.
                    .then(
                        if (lifted || landing) {
                            Modifier
                        } else {
                            Modifier.animateItem(
                                fadeInSpec = null,
                                placementSpec = if (reduced) null else FrameMotion.defaultSpatial<IntOffset>(),
                                fadeOutSpec = null,
                            )
                        },
                    )
                    .graphicsLayer {
                        translationY = if (lifted) lift.shift else if (landing) settle.value else 0f
                        val scale = lerp(1f, LiftScale, rise.coerceIn(0f, 1f))
                        scaleX = scale
                        scaleY = scale
                        shadowElevation = LiftShadow.toPx() * rise.coerceIn(0f, 1f)
                        shape = FrameShapes.Poster
                        clip = false
                    }
                    .background(if (raised) FrameColors.SolidCard else Color.Transparent, FrameShapes.Poster)
                    // A drag is no use to a screen reader, so the row offers a move of one place either way.
                    .semantics {
                        customActions = listOfNotNull(
                            CustomAccessibilityAction(upLabel) {
                                arrange(PlaylistRules.moved(latestSaved, index, index - 1))
                                true
                            }.takeIf { index > 0 },
                            CustomAccessibilityAction(downLabel) {
                                arrange(PlaylistRules.moved(latestSaved, index, index + 1))
                                true
                            }.takeIf { index < order.lastIndex },
                        )
                    },
            )
        }
    }
}

/** How much the list holds, then Play and Shuffle. With nothing on storage both wait, and a line says why. */
@Composable
private fun PlaylistHeader(view: PlaylistView, onPlay: () -> Unit, onShuffle: () -> Unit) {
    val playable = view.entries.any { it.available }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = FrameSpacing.S16, vertical = FrameSpacing.S8),
        verticalArrangement = Arrangement.spacedBy(FrameSpacing.S12),
    ) {
        Text(
            text = playlistFacts(view.entries.size, view.durationMs),
            style = FrameType.Label,
            color = FrameColors.SecondaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(FrameSpacing.S8)) {
            WhitePill(
                text = stringResource(R.string.app_play),
                onClick = onPlay,
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.PlayArrow,
                enabled = playable,
            )
            OutlinePill(
                text = stringResource(R.string.app_playlist_shuffle),
                onClick = onShuffle,
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Shuffle,
                enabled = playable,
            )
        }
        if (view.entries.isNotEmpty() && !playable) {
            Text(
                text = stringResource(R.string.app_playlist_nothing_to_play),
                style = FrameType.Caption,
                color = FrameColors.SecondaryText,
            )
        }
    }
}

/**
 * One video of the list: its picture with its progress, its name, the episode it is and how long it runs, then the
 * × that takes it out of the list and the handle that moves it. The handle only shows where to press: the drag
 * itself is the list's, so it survives the row being laid out again under the finger.
 */
@Composable
private fun PlaylistEntryRow(
    entry: PlaylistEntry,
    dragLabel: String,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(start = FrameSpacing.S16, end = FrameSpacing.S16),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PressableGlass(
            onClick = onClick,
            modifier = Modifier.weight(1f).padding(vertical = FrameSpacing.S4),
            shape = FrameShapes.Poster,
            enabled = entry.available,
            highlight = false,
        ) {
            Row(
                modifier = if (entry.available) Modifier else Modifier.alpha(GoneAlpha),
                horizontalArrangement = Arrangement.spacedBy(FrameSpacing.S12),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .width(ThumbnailWidth)
                        .aspectRatio(FrameSizes.LandscapeRatio)
                        .clip(FrameShapes.Poster)
                        .background(FrameColors.Elevated),
                ) {
                    SpoilerArt(entry.imagePath, entry.hideImage, Modifier.matchParentSize())
                    entry.progress?.let {
                        ProgressLine(it, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(FrameSpacing.S4))
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = bidiIsolate(entry.name),
                        style = FrameType.Body.copy(fontWeight = FontWeight.W600),
                        color = FrameColors.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val facts = listOfNotNull(
                        entry.detail,
                        clockLabel(entry.durationMs).takeIf { entry.durationMs > 0 },
                        stringResource(R.string.app_playlist_gone).takeIf { !entry.available },
                    )
                    if (facts.isNotEmpty()) {
                        Text(
                            text = metaLine(facts),
                            style = FrameType.Caption,
                            color = FrameColors.SecondaryText,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        GlassIconButton(
            icon = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.app_playlist_remove_item),
            onClick = onRemove,
            size = RemoveSize,
        )
        Box(Modifier.size(HandleSize), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.DragHandle, dragLabel, tint = FrameColors.SecondaryText)
        }
    }
}
