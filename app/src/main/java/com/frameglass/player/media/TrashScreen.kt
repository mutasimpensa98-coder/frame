package com.frameglass.player.media

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameglass.data.api.TrashContents
import com.frameglass.data.api.TrashItem
import com.frameglass.data.api.frameServices
import com.frameglass.data.api.trash
import com.frameglass.glass.CoverImage
import com.frameglass.glass.FrameColors
import com.frameglass.glass.FrameShapes
import com.frameglass.glass.FrameSizes
import com.frameglass.glass.FrameSpacing
import com.frameglass.glass.FrameType
import com.frameglass.glass.GlassIconButton
import com.frameglass.glass.GlassSource
import com.frameglass.glass.OutlinePill
import com.frameglass.glass.PressableGlass
import com.frameglass.glass.Skeleton
import com.frameglass.glass.TopGlassBar
import com.frameglass.glass.bidiIsolate
import com.frameglass.glass.frameCanvas
import com.frameglass.glass.glassScrolled
import com.frameglass.player.R
import com.frameglass.player.library.BackButton
import com.frameglass.player.model.TrashFlow
import com.frameglass.player.select.SelectionBarSurface
import com.frameglass.player.select.SelectionState
import com.frameglass.player.select.clearance
import com.frameglass.player.ui.CenteredMessage
import com.frameglass.player.ui.DangerPill
import com.frameglass.player.ui.fileSizeLabel
import com.frameglass.player.ui.metaLine
import com.frameglass.player.ui.navigationInset
import com.frameglass.player.ui.rememberUiModel
import com.frameglass.player.ui.statusInset

private val ThumbWidth = 96.dp
private val RowIcon = 28.dp
private const val RowSkeletons = 4
private val RowSkeletonHeight = 64.dp

/**
 * «المحذوفات» (owner request of 2026-12-24): the videos in the phone's trash, newest deleted first, each with its
 * old name, its size, the folder it came from and the days Android still keeps it. A tap picks a row, as a
 * long-press does in Media Manager, and the bar at the bottom restores the picks or deletes them for good; the
 * button at the end of a row restores that one video in one tap. Nothing here deletes without the red confirmation
 * of [TrashSheet].
 */
@Composable
internal fun TrashScreen() {
    val trash = LocalContext.current.frameServices.media.trash
    val flow = rememberUiModel().trash
    val contents by remember(trash) { trash.contents }.collectAsStateWithLifecycle(null as TrashContents?)
    val selection = remember { SelectionState<TrashItem> { it.id } }
    val list = rememberLazyListState()
    val videos = contents?.items
    // Another app, or the phone itself, may have emptied the trash while this page was away.
    LifecycleResumeEffect(trash) {
        trash.refresh()
        onPauseOrDispose { }
    }
    // A pick that left the trash, by a restore or by Android, is not a pick any more.
    LaunchedEffect(videos) {
        if (videos != null) selection.retain(videos)
    }
    BackHandler(enabled = selection.active, onBack = selection::clear)

    Box(Modifier.fillMaxSize().frameCanvas()) {
        GlassSource(Modifier.fillMaxSize()) {
            if (videos != null && videos.isEmpty()) {
                CenteredMessage(
                    title = stringResource(R.string.app_trash_empty_title),
                    body = stringResource(R.string.app_trash_empty_body) + "\n\n" + stringResource(R.string.app_trash_note),
                )
                return@GlassSource
            }
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = FrameSpacing.S16,
                    end = FrameSpacing.S16,
                    top = statusInset() + FrameSizes.TopBarHeight,
                    bottom = navigationInset() + selection.clearance(FrameSpacing.S32),
                ),
                verticalArrangement = Arrangement.spacedBy(FrameSpacing.S12),
            ) {
                if (videos == null) {
                    items(RowSkeletons, key = { "skeleton$it" }) { Skeleton(Modifier.fillMaxWidth().height(RowSkeletonHeight)) }
                    return@LazyColumn
                }
                item(key = "head") { TrashHeader(videos, flow, selecting = selection.active) }
                items(videos, key = { it.id }, contentType = { "trashed" }) { item ->
                    TrashRow(
                        item = item,
                        selecting = selection.active,
                        selected = selection.isPicked(item),
                        onClick = { if (selection.active) selection.toggle(item) else selection.start(item) },
                        onRestore = { flow.restore(listOf(item)) },
                    )
                }
            }
        }
        TopGlassBar(
            title = stringResource(R.string.app_trash_title),
            scrolled = { list.glassScrolled() },
            navigation = { BackButton() },
            actions = {
                if (selection.active) {
                    GlassIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.app_media_select_done),
                        onClick = selection::clear,
                    )
                } else if (!videos.isNullOrEmpty()) {
                    GlassIconButton(
                        icon = Icons.Rounded.Checklist,
                        contentDescription = stringResource(R.string.app_media_select),
                        onClick = selection::enter,
                    )
                }
            },
        )
        if (selection.active) {
            val picked = selection.items
            SelectionBarSurface(Modifier.align(Alignment.BottomCenter)) {
                Column(
                    modifier = Modifier.padding(horizontal = FrameSpacing.S16, vertical = FrameSpacing.S8),
                    verticalArrangement = Arrangement.spacedBy(FrameSpacing.S8),
                ) {
                    Text(
                        text = metaLine(
                            listOf(
                                pluralStringResource(R.plurals.app_media_selected, picked.size, picked.size),
                                fileSizeLabel(picked.sumOf { it.totalBytes }),
                            ),
                        ),
                        style = FrameType.Label,
                        color = FrameColors.White,
                        maxLines = 1,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(FrameSpacing.S12)) {
                        OutlinePill(
                            text = stringResource(R.string.app_trash_restore),
                            onClick = { flow.restore(picked, onDone = selection::clear) },
                            modifier = Modifier.weight(1f),
                            icon = Icons.Rounded.RestoreFromTrash,
                            enabled = picked.isNotEmpty(),
                        )
                        DangerPill(
                            text = stringResource(R.string.app_trash_delete),
                            onClick = { flow.delete(picked, onDone = selection::clear) },
                            modifier = Modifier.weight(1f),
                            enabled = picked.isNotEmpty(),
                        )
                    }
                }
            }
        }
    }
}

/** What the trash holds, what it is, and the two actions on all of it. They step aside while rows are being picked. */
@Composable
private fun TrashHeader(items: List<TrashItem>, flow: TrashFlow, selecting: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(FrameShapes.Card)
            .background(FrameColors.Card)
            .padding(FrameSpacing.S16),
        verticalArrangement = Arrangement.spacedBy(FrameSpacing.S8),
    ) {
        Text(
            text = metaLine(
                listOf(
                    pluralStringResource(R.plurals.app_videos, items.size, items.size),
                    fileSizeLabel(items.sumOf { it.totalBytes }),
                ),
            ),
            style = FrameType.Title,
            color = FrameColors.White,
        )
        Text(stringResource(R.string.app_trash_note), style = FrameType.Label, color = FrameColors.SecondaryText)
        if (!selecting) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = FrameSpacing.S4),
                horizontalArrangement = Arrangement.spacedBy(FrameSpacing.S12),
            ) {
                OutlinePill(
                    text = stringResource(R.string.app_trash_restore_all),
                    onClick = { flow.restore(items) },
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.RestoreFromTrash,
                )
                DangerPill(
                    text = stringResource(R.string.app_trash_empty),
                    onClick = { flow.delete(items) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun TrashRow(item: TrashItem, selecting: Boolean, selected: Boolean, onClick: () -> Unit, onRestore: () -> Unit) {
    PressableGlass(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = FrameShapes.Poster,
        onLongClick = onClick,
        highlight = false,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(FrameSpacing.S12),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TrashThumbnail(item)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = bidiIsolate(item.name),
                    style = FrameType.Body.copy(fontWeight = FontWeight.W500),
                    color = FrameColors.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = metaLine(listOfNotNull(fileSizeLabel(item.sizeBytes), daysLeftLabel(item))),
                    style = FrameType.Caption,
                    color = FrameColors.SecondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = bidiIsolate(item.folder.ifEmpty { stringResource(R.string.app_trash_top_folder) }),
                    style = FrameType.Caption,
                    color = FrameColors.SecondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.subtitles.isNotEmpty()) {
                    val count = item.subtitles.size
                    Text(
                        text = pluralStringResource(R.plurals.app_trash_with_subtitles, count, count),
                        style = FrameType.Caption,
                        color = FrameColors.SecondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (selecting) {
                Checkbox(checked = selected, onCheckedChange = null)
            } else {
                GlassIconButton(
                    icon = Icons.Rounded.RestoreFromTrash,
                    contentDescription = stringResource(R.string.app_trash_restore_named, item.name),
                    onClick = onRestore,
                )
            }
        }
    }
}

/** "12 days left", or that today is the last one. Nothing when the phone gave no date. */
@Composable
private fun daysLeftLabel(item: TrashItem): String? {
    val days = remember(item.expiresAtMs) { item.daysLeft(System.currentTimeMillis()) } ?: return null
    return if (days == 0) stringResource(R.string.app_trash_last_day) else pluralStringResource(R.plurals.app_trash_days_left, days, days)
}

/** The picture Frame kept for a video it knew before the delete. Any other trashed video shows the plain film mark. */
@Composable
private fun TrashThumbnail(item: TrashItem) {
    Box(
        modifier = Modifier
            .width(ThumbWidth)
            .aspectRatio(FrameSizes.LandscapeRatio)
            .clip(FrameShapes.Poster)
            .background(FrameColors.Elevated),
        contentAlignment = Alignment.Center,
    ) {
        if (item.framePath != null) {
            CoverImage(item.framePath, null, Modifier.matchParentSize())
        } else {
            Icon(Icons.Rounded.Movie, contentDescription = null, modifier = Modifier.size(RowIcon), tint = FrameColors.SecondaryText)
        }
    }
}
