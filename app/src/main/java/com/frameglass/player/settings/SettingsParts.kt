package com.frameglass.player.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.frameglass.glass.ColorIconTile
import com.frameglass.glass.FrameColors
import com.frameglass.glass.FrameShapes
import com.frameglass.glass.FrameSizes
import com.frameglass.glass.FrameSpacing
import com.frameglass.glass.FrameType
import com.frameglass.glass.GlassMenu
import com.frameglass.glass.GlassRow
import com.frameglass.glass.GlassSource
import com.frameglass.glass.TileHue
import com.frameglass.glass.TopGlassBar
import com.frameglass.glass.bidiIsolate
import com.frameglass.glass.frameCanvas
import com.frameglass.glass.glassScrolled
import com.frameglass.player.library.BackButton
import com.frameglass.player.ui.navigationInset
import com.frameglass.player.ui.rememberUiModel
import com.frameglass.player.ui.statusInset

private val RowMinHeight = 64.dp
private const val ValueMaxShare = 0.45f
private val RowTitle = FrameType.Body.copy(fontWeight = FontWeight.W500)
private val IconTile = 40.dp
private val TileIcon = 22.dp
private val ChevronSize = 24.dp

/** The divider inset of a [SettingsLink], which starts under its text. */
internal val LinkDividerInset = FrameSpacing.S16 + IconTile + FrameSpacing.S12

// How far a page steps down at a time while it looks for the row a search result named, and how often at most.
private const val FindStepShare = 0.7f
private const val FindSteps = 12

/**
 * One page opened from the main Settings list, with its title in the top bar and a back arrow.
 *
 * Opened from a search result, it brings the row of that setting into view. A section below the screen is not
 * composed, so its rows cannot answer yet: the page steps down until the row has said it is there, and the row then
 * centres and marks itself (see [settingAnchor]). A row that never answers leaves the page at its top.
 */
@Composable
internal fun SettingsPage(title: String, content: LazyListScope.() -> Unit) {
    val list = rememberLazyListState()
    val focus = rememberUiModel().settingFocus
    LaunchedEffect(focus.target) {
        val target = focus.target ?: return@LaunchedEffect
        if (!focus.fresh) return@LaunchedEffect
        suspend fun settle() = repeat(2) { withFrameNanos { } }
        settle()
        var steps = 0
        while (focus.target == target && !focus.reached && list.canScrollForward && steps++ < FindSteps) {
            list.scrollBy(list.layoutInfo.viewportSize.height * FindStepShare)
            settle()
        }
        if (focus.target == target && !focus.reached) {
            list.scrollToItem(0)
            focus.clear(target)
        }
    }
    Box(Modifier.fillMaxSize().frameCanvas()) {
        GlassSource(Modifier.fillMaxSize()) {
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = FrameSpacing.S16,
                    end = FrameSpacing.S16,
                    top = statusInset() + FrameSizes.TopBarHeight,
                    bottom = navigationInset() + FrameSpacing.S32,
                ),
                verticalArrangement = Arrangement.spacedBy(FrameSpacing.S8),
                content = content,
            )
        }
        TopGlassBar(
            title = title,
            scrolled = { list.glassScrolled() },
            navigation = { BackButton() },
        )
    }
}

/** A section that is a setting of the index itself, such as the list of hidden titles: its label is the setting's name. */
@Composable
internal fun SettingsSection(setting: Setting, content: @Composable ColumnScope.() -> Unit) {
    SettingsSection(stringResource(setting.title), Modifier.settingAnchor(setting), content)
}

/** A small label over one grouped dark card, as in image 05. */
@Composable
internal fun SettingsSection(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier.padding(top = FrameSpacing.S16),
        verticalArrangement = Arrangement.spacedBy(FrameSpacing.S8),
    ) {
        SectionLabel(title)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(FrameShapes.Card)
                .background(FrameColors.Card),
            content = content,
        )
    }
}

@Composable
internal fun SectionLabel(title: String) {
    Text(
        text = bidiIsolate(title),
        style = FrameType.Label,
        color = FrameColors.SecondaryText,
        modifier = Modifier.padding(horizontal = FrameSpacing.S8),
    )
}

@Composable
internal fun SettingsDivider(start: Dp = FrameSpacing.S24) {
    HorizontalDivider(Modifier.padding(start = start), 0.5.dp, FrameColors.Divider)
}

/** The hint of a setting as its row shows it, or null for a setting that has none. */
@Composable
internal fun Setting.hintText(): String? = hint?.let { stringResource(it) }

/*
 * The rows of a settings page take a [Setting] of the index, and from it their title and their hint, so a row
 * cannot be on a page without being found by search. A page passes [description] only where the line under the
 * title depends on the state, such as a result or a reason. The rows further down that take a title as text are
 * for data, such as a folder or a hidden title, and SettingsIndexTest counts where a page uses one.
 */

/** [SettingsLink] for a setting of the index. */
@Composable
internal fun SettingsLink(
    setting: Setting,
    icon: ImageVector,
    hue: TileHue,
    onClick: () -> Unit,
    value: String? = null,
    description: String = setting.hintText().orEmpty(),
) {
    SettingsLink(icon, hue, stringResource(setting.title), description, onClick, value, Modifier.settingAnchor(setting))
}

/** [SettingRow] for a setting of the index. */
@Composable
internal fun SettingRow(
    setting: Setting,
    modifier: Modifier = Modifier,
    description: String? = setting.hintText(),
    value: String? = null,
    onClick: (() -> Unit)? = null,
    notes: List<String> = emptyList(),
    trailing: (@Composable () -> Unit)? = null,
) {
    SettingRow(stringResource(setting.title), modifier.settingAnchor(setting), description, value, onClick, notes, trailing)
}

/** [ToggleRow] for a setting of the index. */
@Composable
internal fun ToggleRow(
    setting: Setting,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    description: String? = setting.hintText(),
) {
    ToggleRow(stringResource(setting.title), checked, onChange, description, Modifier.settingAnchor(setting))
}

/** [ChoiceRow] for a setting of the index. */
@Composable
internal fun <T> ChoiceRow(
    setting: Setting,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    description: String? = setting.hintText(),
    shown: String? = null,
) {
    ChoiceRow(stringResource(setting.title), options, selected, onSelect, description, shown, Modifier.settingAnchor(setting))
}

/** [SettingsSwitchLink] for a setting of the index. */
@Composable
internal fun SettingsSwitchLink(
    setting: Setting,
    icon: ImageVector,
    hue: TileHue,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    description: String = setting.hintText().orEmpty(),
    trailing: (@Composable () -> Unit)? = null,
) {
    SettingsSwitchLink(
        icon, hue, stringResource(setting.title), description, checked, onChange, enabled, modifier.settingAnchor(setting), trailing,
    )
}

/** A row of the main list: a coloured icon tile, title, short description, the value if there is one, and a chevron. */
@Composable
internal fun SettingsLink(
    icon: ImageVector,
    hue: TileHue,
    title: String,
    description: String,
    onClick: () -> Unit,
    value: String? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = RowMinHeight)
            .padding(start = FrameSpacing.S16, end = FrameSpacing.S8, top = FrameSpacing.S12, bottom = FrameSpacing.S12),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FrameSpacing.S12),
    ) {
        ColorIconTile(icon, hue, size = IconTile, glyph = TileIcon)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = bidiIsolate(title),
                style = RowTitle,
                color = FrameColors.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(description, style = FrameType.Label, color = FrameColors.SecondaryText)
        }
        if (value != null) {
            Text(
                text = bidiIsolate(value),
                style = FrameType.Label,
                color = FrameColors.Accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            modifier = Modifier.size(ChevronSize),
            tint = FrameColors.SecondaryText,
        )
    }
}

/** Title and description on the start side, the value on the end side. [notes] say what the current state means. */
@Composable
internal fun SettingRow(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    value: String? = null,
    onClick: (() -> Unit)? = null,
    notes: List<String> = emptyList(),
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = RowMinHeight)
            .padding(horizontal = FrameSpacing.S24, vertical = FrameSpacing.S12),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FrameSpacing.S12),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = bidiIsolate(title),
                style = RowTitle,
                color = FrameColors.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (description != null) {
                Text(description, style = FrameType.Label, color = FrameColors.SecondaryText)
            }
            notes.forEach { note ->
                Text(
                    text = note,
                    style = FrameType.Label,
                    color = FrameColors.White,
                    modifier = Modifier.padding(top = FrameSpacing.S4),
                )
            }
        }
        if (value != null) {
            Text(
                text = bidiIsolate(value),
                style = FrameType.Body,
                color = FrameColors.Accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(ValueMaxShare, fill = false),
            )
        }
        trailing?.invoke()
    }
}

@Composable
internal fun ToggleRow(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    description: String? = null,
    modifier: Modifier = Modifier,
) {
    SettingRow(
        title = title,
        modifier = modifier,
        description = description,
        onClick = { onChange(!checked) },
        trailing = { Switch(checked = checked, onCheckedChange = onChange) },
    )
}

/** A value picked from a short glass menu that opens on the row. */
@Composable
internal fun <T> ChoiceRow(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    description: String? = null,
    shown: String? = null,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        SettingRow(
            title = title,
            description = description,
            value = shown ?: options.firstOrNull { it.first == selected }?.second,
            onClick = { open = true },
        )
        GlassMenu(expanded = open, onDismiss = { open = false }) {
            options.forEach { (option, label) ->
                GlassRow(
                    text = label,
                    selected = option == selected,
                    onClick = {
                        open = false
                        if (option != selected) onSelect(option)
                    },
                )
            }
        }
    }
}

/**
 * A row with the icon tile of [SettingsLink] and a switch at its end, for a list of things that are on or off.
 * With [enabled] off the switch stays where it is, and [description] should say why.
 */
@Composable
internal fun SettingsSwitchLink(
    icon: ImageVector,
    hue: TileHue,
    title: String,
    description: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    // A control at the end, such as a drag handle, sits outside the switch, so touching it never flips it.
    Row(modifier.fillMaxWidth().heightIn(min = RowMinHeight), verticalAlignment = Alignment.CenterVertically) {
        SwitchRowBody(icon, hue, title, description, checked, onChange, enabled, endPadding = if (trailing == null) FrameSpacing.S16 else FrameSpacing.S4)
        trailing?.invoke()
    }
}

@Composable
private fun RowScope.SwitchRowBody(
    icon: ImageVector,
    hue: TileHue,
    title: String,
    description: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean,
    endPadding: Dp,
) {
    Row(
        modifier = Modifier
            .weight(1f)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = RowMinHeight)
            .padding(start = FrameSpacing.S16, end = endPadding, top = FrameSpacing.S12, bottom = FrameSpacing.S12),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FrameSpacing.S12),
    ) {
        ColorIconTile(icon, hue, size = IconTile, glyph = TileIcon)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = bidiIsolate(title),
                style = RowTitle,
                color = FrameColors.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(description, style = FrameType.Label, color = FrameColors.SecondaryText)
        }
        // The row is the switch: one target, read out as one.
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}
