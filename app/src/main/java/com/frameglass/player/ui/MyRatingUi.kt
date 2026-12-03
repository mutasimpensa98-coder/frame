package com.frameglass.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.frameglass.data.api.MyRating
import com.frameglass.data.api.frameServices
import com.frameglass.data.api.setMyRating
import com.frameglass.glass.FrameShapes
import com.frameglass.glass.FrameSpacing
import com.frameglass.glass.FrameTheme
import com.frameglass.glass.FrameType
import com.frameglass.glass.GlassRow
import com.frameglass.glass.GlassSheet
import com.frameglass.glass.GlassSheetState
import com.frameglass.glass.PressableGlass
import com.frameglass.glass.bidiIsolate
import com.frameglass.glass.rememberGlassSheetState
import com.frameglass.player.R

private const val PerLine = 5

/** "★ 8": the owner's own rating as a card writes it after the year. Null when not rated. */
@Composable
internal fun myRatingMark(rating: Int?): String? = rating?.let { stringResource(R.string.app_my_rating_mark, localNumber(it)) }

/** What the rating sheet is open for. */
internal data class RatingTarget(val titleId: Long, val name: String, val current: Int?)

/** One rating sheet per screen, opened for whichever title asked. */
@Stable
internal class RatingSheet(val sheet: GlassSheetState) {
    var target by mutableStateOf<RatingTarget?>(null)
        private set

    fun open(titleId: Long, name: String, current: Int?) {
        target = RatingTarget(titleId, name, current)
        sheet.open()
    }
}

@Composable
internal fun rememberRatingSheet(): RatingSheet {
    val sheet = rememberGlassSheetState()
    return remember(sheet) { RatingSheet(sheet) }
}

/**
 * «تقييمك الشخصي» (owner request of 2026-11-29): ten numbers in two lines and, for a rated title, a row that
 * clears the rating. A tap saves at once and closes the sheet. The save runs in the app's scope, so it finishes
 * even when the page behind closes.
 */
@Composable
internal fun MyRatingSheet(state: RatingSheet) {
    val model = rememberUiModel()
    val library = LocalContext.current.frameServices.library
    val target = state.target
    GlassSheet(state.sheet, title = stringResource(R.string.app_my_rating)) {
        if (target == null) return@GlassSheet
        Text(
            text = bidiIsolate(target.name),
            style = FrameType.Body,
            color = FrameTheme.colors.secondaryContent,
            maxLines = 2,
            modifier = Modifier.padding(horizontal = FrameSpacing.S8),
        )
        fun pick(rating: Int?) {
            state.sheet.close()
            model.launch { library.setMyRating(target.titleId, rating) }
        }
        Column(
            modifier = Modifier.padding(vertical = FrameSpacing.S8),
            verticalArrangement = Arrangement.spacedBy(FrameSpacing.S8),
        ) {
            (MyRating.MIN..MyRating.MAX).chunked(PerLine).forEach { line ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(FrameSpacing.S8)) {
                    line.forEach { value ->
                        RatingNumber(value, selected = value == target.current, Modifier.weight(1f)) { pick(value) }
                    }
                }
            }
        }
        if (target.current != null) {
            GlassRow(
                text = stringResource(R.string.app_my_rating_clear),
                icon = Icons.Rounded.StarOutline,
                onClick = { pick(null) },
            )
        }
    }
}

@Composable
private fun RatingNumber(value: Int, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = FrameTheme.colors
    val label = localNumber(value)
    val description = stringResource(R.string.app_my_rating_value, label)
    PressableGlass(
        onClick = onClick,
        modifier = modifier
            .aspectRatio(1f)
            .semantics {
                contentDescription = description
                this.selected = selected
            },
        shape = CircleShape,
        role = Role.Button,
        highlight = false,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .background(if (selected) colors.accentFill else colors.elevated, CircleShape)
                .border(1.dp, if (selected) Color.Transparent else colors.hairline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = FrameType.Title.copy(fontWeight = FontWeight.W600),
                color = if (selected) colors.onAccent else colors.content,
            )
        }
    }
}

/** A small chip for the owner's rating on Details, which opens the sheet again. */
@Composable
internal fun MyRatingChip(rating: Int, onClick: () -> Unit) {
    val colors = FrameTheme.colors
    val text = stringResource(R.string.app_my_rating_chip, localNumber(rating))
    PressableGlass(onClick = onClick, shape = FrameShapes.Chip, highlight = false) {
        Text(
            text = text,
            style = FrameType.Label,
            color = colors.onAccent,
            maxLines = 1,
            modifier = Modifier
                .background(colors.accentFill, FrameShapes.Chip)
                .padding(horizontal = FrameSpacing.S8, vertical = 2.dp),
        )
    }
}
