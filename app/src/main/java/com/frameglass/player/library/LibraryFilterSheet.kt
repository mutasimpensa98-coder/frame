package com.frameglass.player.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.frameglass.data.api.FilterFacets
import com.frameglass.data.api.LengthBand
import com.frameglass.data.api.MyRating
import com.frameglass.data.api.TitleFilters
import com.frameglass.data.api.WatchFilter
import com.frameglass.glass.FrameShapes
import com.frameglass.glass.FrameSpacing
import com.frameglass.glass.FrameTheme
import com.frameglass.glass.FrameType
import com.frameglass.glass.GlassSheet
import com.frameglass.glass.GlassSheetState
import com.frameglass.glass.OutlinePill
import com.frameglass.glass.PressableGlass
import com.frameglass.glass.WhitePill
import com.frameglass.glass.bidiIsolate
import com.frameglass.player.R
import com.frameglass.player.settings.SectionLabel
import com.frameglass.player.ui.FrameTextField
import com.frameglass.player.ui.localNumber

private val ChipHeight = 36.dp
private val ButtonIcon = 18.dp

/**
 * The button beside the sort of Library that opens the filter sheet. With filters set it says how many and wears
 * the accent, so a list that looks short never hides why.
 */
@Composable
internal fun FilterButton(active: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = FrameTheme.colors
    val on = active > 0
    val label = if (on) stringResource(R.string.app_filters_count, localNumber(active)) else stringResource(R.string.app_filters)
    PressableGlass(onClick = onClick, modifier = modifier, shape = FrameShapes.Chip, highlight = false) {
        Row(
            modifier = Modifier
                .background(if (on) colors.accentFill else colors.elevated, FrameShapes.Chip)
                .heightIn(min = ChipHeight)
                .padding(horizontal = FrameSpacing.S12),
            horizontalArrangement = Arrangement.spacedBy(FrameSpacing.S8),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Tune, contentDescription = null, tint = if (on) colors.onAccent else colors.content, modifier = Modifier.size(ButtonIcon))
            Text(label, style = FrameType.Label, color = if (on) colors.onAccent else colors.content, maxLines = 1)
        }
    }
}

/** One chip of the filter sheet. Several in a group can be on, or one, as the group says. */
@Composable
private fun ToggleChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = FrameTheme.colors
    PressableGlass(
        onClick = onClick,
        modifier = Modifier.semantics { this.selected = selected },
        shape = FrameShapes.Chip,
        role = Role.Checkbox,
        highlight = false,
    ) {
        Text(
            text = bidiIsolate(label),
            style = FrameType.Label,
            color = if (selected) colors.onAccent else colors.secondaryContent,
            maxLines = 1,
            modifier = Modifier
                .background(if (selected) colors.accentFill else colors.elevated, FrameShapes.Chip)
                .heightIn(min = ChipHeight)
                .padding(horizontal = FrameSpacing.S16, vertical = FrameSpacing.S8),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipGroup(title: String, hint: String? = null, content: @Composable () -> Unit) {
    Column(Modifier.padding(top = FrameSpacing.S8), verticalArrangement = Arrangement.spacedBy(FrameSpacing.S8)) {
        SectionLabel(title)
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = FrameSpacing.S4),
            horizontalArrangement = Arrangement.spacedBy(FrameSpacing.S8),
            verticalArrangement = Arrangement.spacedBy(FrameSpacing.S8),
        ) { content() }
        if (hint != null) {
            Text(
                text = hint,
                style = FrameType.Caption,
                color = FrameTheme.colors.secondaryContent,
                modifier = Modifier.padding(horizontal = FrameSpacing.S8),
            )
        }
    }
}

/** A group where one choice or none is on. A tap on the one that is on turns it off. */
@Composable
private fun <T> SingleChoice(choices: List<Pair<T, String>>, current: T?, onPick: (T?) -> Unit) {
    choices.forEach { (value, label) ->
        ToggleChip(label, value == current) { onPick(if (value == current) null else value) }
    }
}

/**
 * «تصفية أغنى» (owner request of 2026-11-29): genre, decade, length, subtitles, ratings and where the owner is
 * with a title. Every change shows at once in the list behind, which keeps its chip and its sort. Genres and
 * decades are those of the titles under the chip; one picked under another chip stays listed, so it can be
 * turned off.
 */
@Composable
internal fun LibraryFilterSheet(
    state: GlassSheetState,
    filters: TitleFilters,
    facets: FilterFacets,
    onChange: (TitleFilters) -> Unit,
) {
    GlassSheet(state, title = stringResource(R.string.app_filters)) {
        val genres = facets.genres + filters.genres.filter { it !in facets.genres }.sorted()
        if (genres.isNotEmpty()) {
            ChipGroup(stringResource(R.string.app_filter_genre)) {
                genres.forEach { genre ->
                    val on = genre in filters.genres
                    ToggleChip(genre, on) { onChange(filters.copy(genres = if (on) filters.genres - genre else filters.genres + genre)) }
                }
            }
        }
        val decades = (facets.decades + listOfNotNull(filters.decade)).distinct().sortedDescending()
        if (decades.isNotEmpty()) {
            ChipGroup(stringResource(R.string.app_filter_decade)) {
                SingleChoice(decades.map { it to stringResource(R.string.app_filter_decade_value, localNumber(it)) }, filters.decade) {
                    onChange(filters.copy(decade = it))
                }
            }
        }
        ChipGroup(stringResource(R.string.app_filter_length), hint = stringResource(R.string.app_filter_length_hint)) {
            SingleChoice(
                listOf(
                    LengthBand.SHORT to stringResource(R.string.app_filter_length_short),
                    LengthBand.MEDIUM to stringResource(R.string.app_filter_length_medium),
                    LengthBand.LONG to stringResource(R.string.app_filter_length_long),
                ),
                filters.length,
            ) { onChange(filters.copy(length = it)) }
        }
        ChipGroup(stringResource(R.string.app_filter_watch)) {
            SingleChoice(
                listOf(
                    WatchFilter.UNWATCHED to stringResource(R.string.app_filter_unwatched),
                    WatchFilter.IN_PROGRESS to stringResource(R.string.app_filter_in_progress),
                    WatchFilter.WATCHED to stringResource(R.string.app_watched),
                ),
                filters.watch,
            ) { onChange(filters.copy(watch = it)) }
        }
        ChipGroup(stringResource(R.string.app_filter_rating)) {
            SingleChoice(
                TitleFilters.RATING_STEPS.map { it to stringResource(R.string.app_filter_at_least, localNumber(it)) },
                filters.minRating,
            ) { onChange(filters.copy(minRating = it)) }
        }
        ChipGroup(stringResource(R.string.app_my_rating)) {
            SingleChoice(
                TitleFilters.MY_RATING_STEPS.map { step ->
                    step to if (step == MyRating.MIN) {
                        stringResource(R.string.app_filter_rated_by_me)
                    } else {
                        stringResource(R.string.app_filter_at_least, localNumber(step))
                    }
                },
                filters.minMyRating,
            ) { onChange(filters.copy(minMyRating = it)) }
        }
        ChipGroup(stringResource(R.string.app_filter_subtitles), hint = stringResource(R.string.app_filter_subtitles_hint)) {
            ToggleChip(stringResource(R.string.app_filter_has_subtitles), filters.subtitles) {
                onChange(filters.copy(subtitles = !filters.subtitles))
            }
        }
        if (!filters.isEmpty) {
            OutlinePill(
                text = stringResource(R.string.app_filters_clear),
                onClick = { onChange(TitleFilters()) },
                modifier = Modifier.fillMaxWidth().padding(top = FrameSpacing.S16),
            )
        }
    }
}

/**
 * Saves what Library shows now, its chip, sort and filters, as a row of Home under a name the owner picks. The
 * field starts on a name made from the chip and the filters, so a tap on Save is enough.
 */
@Composable
internal fun SaveRowSheet(state: GlassSheetState, suggested: String, onSave: (String) -> Unit) {
    GlassSheet(state, title = stringResource(R.string.app_save_row)) {
        var name by rememberSaveable(state.isOpen, suggested) { mutableStateOf(suggested) }
        Text(
            text = stringResource(R.string.app_save_row_hint),
            style = FrameType.Body,
            color = FrameTheme.colors.secondaryContent,
            modifier = Modifier.padding(horizontal = FrameSpacing.S8),
        )
        FrameTextField(
            value = name,
            onValueChange = { name = it.take(MaxRowName) },
            placeholder = stringResource(R.string.app_save_row_name),
            onSubmit = { if (name.isNotBlank()) onSave(name.trim()) },
        )
        WhitePill(
            text = stringResource(R.string.app_save_row_action),
            onClick = { onSave(name.trim()) },
            enabled = name.isNotBlank(),
            modifier = Modifier.fillMaxWidth().padding(top = FrameSpacing.S8),
        )
    }
}

private const val MaxRowName = 40
