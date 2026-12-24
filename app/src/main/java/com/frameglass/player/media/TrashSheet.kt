package com.frameglass.player.media

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.frameglass.data.api.TrashAction
import com.frameglass.data.api.TrashPlan
import com.frameglass.data.api.TrashResult
import com.frameglass.glass.ActivityLine
import com.frameglass.glass.FrameColors
import com.frameglass.glass.FrameShapes
import com.frameglass.glass.FrameSpacing
import com.frameglass.glass.FrameType
import com.frameglass.glass.GlassSheet
import com.frameglass.glass.OutlinePill
import com.frameglass.glass.Skeleton
import com.frameglass.glass.WhitePill
import com.frameglass.glass.bidiIsolate
import com.frameglass.glass.rememberGlassSheetState
import com.frameglass.player.R
import com.frameglass.player.model.TrashFlow
import com.frameglass.player.model.TrashStage
import com.frameglass.player.ui.DangerPill
import com.frameglass.player.ui.fileSizeLabel
import com.frameglass.player.ui.localNumber
import com.frameglass.player.ui.rememberUiModel

private const val PlanSkeletonRatio = 3.2f
private const val MaxListedNames = 5

/**
 * What the Trash page asks and answers (owner request of 2026-12-24). A delete for good goes through the red
 * confirmation with the count and the size, whose strong button is Cancel. A restore asks only when Android would
 * have to rename a video. Both end on a message that names every video that stayed behind. It is composed at the
 * root, so the message outlives the page. Android's own confirmation, if it is ever needed, is launched by
 * DeleteSheet, which listens to the same requests.
 */
@Composable
internal fun TrashSheet() {
    val flow = rememberUiModel().trash
    val sheet = rememberGlassSheetState()
    val stage = flow.stage

    LaunchedEffect(stage) {
        if (stage != null) sheet.open() else sheet.close()
    }
    // Closed by a drag, the scrim or back: that is a cancel. A run comes back with its message.
    LaunchedEffect(sheet.isOpen) {
        if (!sheet.isOpen) flow.dismiss()
    }

    // The sheet is still sliding away when the stage clears, so it keeps showing the last one.
    var last by remember { mutableStateOf(stage) }
    if (stage != null) last = stage
    val shown = last

    GlassSheet(sheet, title = sheetTitle(shown)) {
        when (shown) {
            null -> Unit
            is TrashStage.Planning -> Skeleton(Modifier.fillMaxWidth().aspectRatio(PlanSkeletonRatio), FrameShapes.Poster)
            is TrashStage.Ready -> PlanBody(shown.plan, flow)
            is TrashStage.Running -> {
                Text(
                    text = stringResource(
                        if (shown.plan.action == TrashAction.RESTORE) R.string.app_trash_restoring else R.string.app_delete_running,
                    ),
                    style = FrameType.Body,
                    color = FrameColors.SecondaryText,
                    modifier = Modifier.padding(horizontal = FrameSpacing.S12),
                )
                ActivityLine(Modifier.fillMaxWidth().padding(horizontal = FrameSpacing.S12))
            }
            is TrashStage.Finished -> ResultBody(shown.result, flow)
        }
    }
}

@Composable
private fun sheetTitle(stage: TrashStage?): String? {
    val restore = when (stage) {
        null -> return null
        is TrashStage.Planning -> stage.action == TrashAction.RESTORE
        is TrashStage.Ready -> stage.plan.action == TrashAction.RESTORE
        is TrashStage.Running -> stage.plan.action == TrashAction.RESTORE
        is TrashStage.Finished -> stage.action == TrashAction.RESTORE
    }
    return when {
        stage is TrashStage.Finished ->
            stringResource(if (restore) R.string.app_trash_restore_done_title else R.string.app_delete_done_title)
        restore -> stringResource(R.string.app_trash_restore_title)
        stage is TrashStage.Ready -> pluralStringResource(R.plurals.app_trash_delete_title, stage.plan.fileCount, stage.plan.fileCount)
        else -> stringResource(R.string.app_trash_delete)
    }
}

@Composable
private fun PlanBody(plan: TrashPlan, flow: TrashFlow) {
    val delete = plan.action == TrashAction.DELETE
    Column(
        modifier = Modifier.padding(horizontal = FrameSpacing.S12),
        verticalArrangement = Arrangement.spacedBy(FrameSpacing.S4),
    ) {
        // One video is named in full. Several show the first few, and the count says the rest.
        plan.sampleNames.forEach { name ->
            Text(
                text = bidiIsolate(name),
                style = FrameType.Body.copy(fontWeight = FontWeight.W600),
                color = FrameColors.White,
                maxLines = if (plan.fileCount == 1) 3 else 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val more = plan.fileCount - plan.sampleNames.size
        if (more > 0) {
            Text(
                text = pluralStringResource(R.plurals.app_delete_more, more, more),
                style = FrameType.Label,
                color = FrameColors.SecondaryText,
            )
        }
    }
    Column(
        modifier = Modifier.padding(horizontal = FrameSpacing.S12),
        verticalArrangement = Arrangement.spacedBy(FrameSpacing.S4),
    ) {
        PlanFact(stringResource(R.string.app_delete_files), localNumber(plan.fileCount))
        if (plan.subtitleCount > 0) {
            PlanFact(stringResource(R.string.app_trash_subtitles), localNumber(plan.subtitleCount))
        }
        if (delete) PlanFact(stringResource(R.string.app_delete_size), fileSizeLabel(plan.totalBytes))
    }
    Column(
        modifier = Modifier.padding(horizontal = FrameSpacing.S12),
        verticalArrangement = Arrangement.spacedBy(FrameSpacing.S4),
    ) {
        if (delete) {
            Text(
                text = stringResource(R.string.app_trash_delete_warning),
                style = FrameType.Body.copy(fontWeight = FontWeight.W600),
                color = FrameColors.Error,
            )
            Text(
                text = stringResource(R.string.app_trash_delete_hint),
                style = FrameType.Caption,
                color = FrameColors.SecondaryText,
            )
        } else {
            Text(
                text = pluralStringResource(R.plurals.app_trash_name_taken, plan.nameTakenCount, plan.nameTakenCount),
                style = FrameType.Body,
                color = FrameColors.White,
            )
            Text(
                text = stringResource(R.string.app_trash_name_taken_hint),
                style = FrameType.Caption,
                color = FrameColors.SecondaryText,
            )
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = FrameSpacing.S8),
        horizontalArrangement = Arrangement.spacedBy(FrameSpacing.S12),
    ) {
        if (delete) {
            // Cancel is the strong button: the safe answer is the one the eye and the thumb find first.
            WhitePill(
                text = stringResource(R.string.app_cancel),
                onClick = flow::dismiss,
                modifier = Modifier.weight(1f),
            )
            DangerPill(
                text = stringResource(R.string.app_trash_delete),
                onClick = flow::confirm,
                modifier = Modifier.weight(1f),
            )
        } else {
            OutlinePill(
                text = stringResource(R.string.app_cancel),
                onClick = flow::dismiss,
                modifier = Modifier.weight(1f),
            )
            WhitePill(
                text = stringResource(R.string.app_trash_restore),
                onClick = flow::confirm,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ResultBody(result: TrashResult?, flow: TrashFlow) {
    Column(
        modifier = Modifier.padding(horizontal = FrameSpacing.S12),
        verticalArrangement = Arrangement.spacedBy(FrameSpacing.S4),
    ) {
        when {
            result == null -> Line(stringResource(R.string.app_trash_failed))
            result.action == TrashAction.RESTORE -> RestoreLines(result)
            else -> DeleteLines(result)
        }
        if (result != null && result.failed.isNotEmpty()) {
            val failed = result.failed.size
            Text(
                text = pluralStringResource(
                    if (result.action == TrashAction.RESTORE) R.plurals.app_trash_not_restored else R.plurals.app_trash_not_deleted,
                    failed,
                    failed,
                ),
                style = FrameType.Body.copy(fontWeight = FontWeight.W600),
                color = FrameColors.Error,
            )
            Names(result.failed)
        }
    }
    WhitePill(
        text = stringResource(R.string.app_ok),
        onClick = flow::dismiss,
        modifier = Modifier.fillMaxWidth().padding(top = FrameSpacing.S8),
    )
}

@Composable
private fun RestoreLines(result: TrashResult) {
    if (result.done > 0) {
        Line(pluralStringResource(R.plurals.app_trash_restored, result.done, result.done))
        Text(
            text = stringResource(R.string.app_trash_restore_done_hint),
            style = FrameType.Caption,
            color = FrameColors.SecondaryText,
        )
    }
    if (result.renamed.isNotEmpty()) {
        Line(stringResource(R.string.app_trash_renamed_title))
        Names(result.renamed.map { (old, new) -> stringResource(R.string.app_trash_renamed_line, bidiIsolate(old), bidiIsolate(new)) })
    }
    if (result.done == 0 && result.failed.isEmpty()) Line(stringResource(R.string.app_trash_failed))
}

@Composable
private fun DeleteLines(result: TrashResult) {
    if (result.done > 0) Line(pluralStringResource(R.plurals.app_trash_deleted, result.done, result.done))
    if (result.freedBytes > 0) Line(stringResource(R.string.app_delete_done_freed, fileSizeLabel(result.freedBytes)))
    if (result.done == 0 && result.failed.isEmpty()) Line(stringResource(R.string.app_delete_done_nothing))
}

@Composable
private fun Line(text: String) {
    Text(text, style = FrameType.Body, color = FrameColors.White)
}

/** The first few names, each on one line. The count above them says how many there are in all. */
@Composable
private fun Names(names: List<String>) {
    names.take(MaxListedNames).forEach { name ->
        Text(
            text = bidiIsolate(name),
            style = FrameType.Caption,
            color = FrameColors.SecondaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
