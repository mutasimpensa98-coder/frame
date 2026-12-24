package com.frameglass.player.settings

import android.content.res.Configuration
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameglass.data.api.AutoBackupState
import com.frameglass.data.api.VaultState
import com.frameglass.data.api.autoBackups
import com.frameglass.data.api.frameServices
import com.frameglass.data.api.updates
import com.frameglass.engine.AudioEffects
import com.frameglass.glass.FrameColors
import com.frameglass.glass.FrameShapes
import com.frameglass.glass.FrameSpacing
import com.frameglass.glass.FrameType
import com.frameglass.glass.bidiIsolate
import com.frameglass.player.R
import com.frameglass.player.nav.LocalNavigator
import com.frameglass.player.ui.CenteredMessage
import com.frameglass.player.ui.rememberUiModel
import java.util.Locale

private const val Arabic = "ar"
private const val English = "en"
private const val HintLines = 2

/** What this phone has of the things a setting can need. The Playback page asks here too, so the two cannot differ. */
internal object PhoneFacts {
    fun device(): Set<Needs> = buildSet {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) add(Needs.ANDROID_15)
        if (AudioEffects.boostListed()) add(Needs.VOLUME_BOOST)
        if (AudioEffects.equaliserListed()) add(Needs.EQUALISER)
    }
}

/** The phone's facts and the app's own, as they stand now: a build that updates itself, a backup folder, a private folder. */
@Composable
private fun rememberNeeds(): Set<Needs> {
    val services = LocalContext.current.frameServices
    val device = remember { PhoneFacts.device() }
    val update by services.updates.state.collectAsStateWithLifecycle()
    val backup by remember(services) { services.library.autoBackups.autoBackup }
        .collectAsStateWithLifecycle(null as AutoBackupState?)
    val vault by remember(services) { services.vault.state }.collectAsStateWithLifecycle(null as VaultState?)
    val selfUpdate = update.supported
    val backupFolder = backup?.folderName != null
    val privateFolder = vault?.configured == true
    return remember(device, selfUpdate, backupFolder, privateFolder) {
        buildSet {
            addAll(device)
            if (selfUpdate) add(Needs.SELF_UPDATE)
            if (backupFolder) add(Needs.BACKUP_FOLDER)
            if (privateFolder) add(Needs.PRIVATE_FOLDER)
        }
    }
}

/**
 * Every setting with its texts in the app's language and in the other one. The other language is read through a
 * second configuration of the same resources, so nothing is translated twice and nothing is stored.
 */
@Composable
private fun rememberSettingsIndex(): List<SettingText> {
    val context = LocalContext.current
    val has = rememberNeeds()
    val resources = context.resources
    val language = resources.configuration.locales[0].language
    return remember(resources, language, has) {
        val otherTag = if (language == Arabic) English else Arabic
        val otherConfiguration = Configuration(resources.configuration).apply { setLocale(Locale.forLanguageTag(otherTag)) }
        val other = context.createConfigurationContext(otherConfiguration).resources
        SettingsSearchRules.index({ resources.getString(it) }, { other.getString(it) }, has)
    }
}

/**
 * What the search of Settings shows under its field once a word is typed: the settings that hold the words, or a
 * short message. A tap opens the page of the setting and aims at its row; a result that is itself a link to a page
 * opens that page.
 */
@Composable
internal fun SettingsResults(query: String, top: Dp, bottom: Dp) {
    val index = rememberSettingsIndex()
    val found = remember(query, index) { SettingsSearchRules.find(query, index) }
    val navigator = LocalNavigator.current
    val focus = rememberUiModel().settingFocus
    val keyboard = LocalSoftwareKeyboardController.current

    if (found.isEmpty()) {
        CenteredMessage(
            title = stringResource(R.string.app_settings_search_nothing),
            body = stringResource(R.string.app_settings_search_nothing_hint),
        )
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = FrameSpacing.S16, end = FrameSpacing.S16, top = top, bottom = bottom),
        verticalArrangement = Arrangement.spacedBy(FrameSpacing.S8),
    ) {
        items(found, key = { it.setting.name }) { text ->
            ResultRow(
                text = text,
                onClick = {
                    keyboard?.hide()
                    val setting = text.setting
                    if (setting.opens == null) focus.aim(setting)
                    navigator.push(setting.target.route)
                },
            )
        }
    }
}

/** One result: the setting's name, its hint, and the page it is on. */
@Composable
private fun ResultRow(text: SettingText, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(FrameShapes.Card)
            .background(FrameColors.Card)
            .clickable(onClick = onClick)
            .padding(horizontal = FrameSpacing.S24, vertical = FrameSpacing.S12),
        verticalArrangement = Arrangement.spacedBy(FrameSpacing.S4),
    ) {
        Text(
            text = bidiIsolate(text.title),
            style = FrameType.Body.copy(fontWeight = FontWeight.W500),
            color = FrameColors.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (text.hint != null) {
            Text(
                text = text.hint,
                style = FrameType.Label,
                color = FrameColors.SecondaryText,
                maxLines = HintLines,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = stringResource(R.string.app_settings_search_in, bidiIsolate(text.page)),
            style = FrameType.Label,
            color = FrameColors.Accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
