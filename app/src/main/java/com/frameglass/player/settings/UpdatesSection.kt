package com.frameglass.player.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.frameglass.data.api.AppUpdates
import com.frameglass.data.api.CheckResult
import com.frameglass.data.api.UpdateError
import com.frameglass.data.api.UpdateRelease
import com.frameglass.data.api.UpdateState
import com.frameglass.data.api.UpdateStep
import com.frameglass.data.api.frameServices
import com.frameglass.data.api.updates
import com.frameglass.glass.ActivityLine
import com.frameglass.glass.FrameColors
import com.frameglass.glass.FrameSpacing
import com.frameglass.glass.FrameType
import com.frameglass.glass.GlassSheet
import com.frameglass.glass.OutlinePill
import com.frameglass.glass.ProgressLine
import com.frameglass.glass.WhitePill
import com.frameglass.glass.bidiIsolate
import com.frameglass.glass.rememberGlassSheetState
import com.frameglass.net.RELEASES_PAGE
import com.frameglass.player.R
import com.frameglass.player.ui.dateLabel
import com.frameglass.player.ui.fileSizeLabel
import com.frameglass.player.ui.rememberUiModel
import java.text.DateFormat
import java.util.Date

/*
 * Updates (owner request of 2026-11-29): the section of Settings › About, and the notice that a new version is out.
 * Both drive the same AppUpdates, so an update started in one shows its progress in the other.
 */

/** Long notes scroll inside the notice, so its buttons stay in reach. */
private val NoticeNotesMaxHeight = 280.dp
private val BulletGap = 6.dp

@Composable
private fun rememberUpdates(): AppUpdates = LocalContext.current.frameServices.updates

/** The Updates card of Settings › About. Hidden on a build that cannot update itself. */
@Composable
internal fun UpdatesCard() {
    val updates = rememberUpdates()
    val state by updates.state.collectAsStateWithLifecycle()
    val model = rememberUiModel()
    val settings by model.settings.collectAsStateWithLifecycle()
    if (!state.supported) return
    val context = LocalContext.current

    AboutCard {
        Text(
            text = stringResource(Setting.UPDATES.title),
            style = FrameType.Title,
            color = FrameColors.White,
            modifier = Modifier.settingAnchor(Setting.UPDATES),
        )
        Text(
            text = stringResource(R.string.app_updates_installed, bidiIsolate(state.installedName)),
            style = FrameType.Body,
            color = FrameColors.White,
        )
        CheckLine(state)
        state.available?.let { release ->
            Offer(release)
            if (state.skipped) {
                Text(stringResource(R.string.app_updates_skipped), style = FrameType.Label, color = FrameColors.SecondaryText)
            }
        }
        StepArea(state, updates)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(FrameSpacing.S8)) {
            OutlinePill(
                text = stringResource(R.string.app_updates_check_now),
                onClick = updates::checkNow,
                enabled = !state.busy,
                modifier = Modifier.weight(1f),
            )
            if (state.available?.installable == true) {
                WhitePill(
                    text = stringResource(R.string.app_updates_update),
                    onClick = updates::update,
                    enabled = !state.busy,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        AutoCheckRow(
            checked = settings?.updateAutoCheck ?: true,
            onChange = { value -> model.updateSettings { it.copy(updateAutoCheck = value) } },
        )
        state.available?.let { NotesSection(it) }
        state.installedRelease?.let { NotesSection(it) }
        Text(
            text = stringResource(R.string.app_updates_all_versions),
            style = FrameType.Body,
            color = FrameColors.Accent,
            modifier = Modifier
                .clickable(role = Role.Button) { context.openPage(RELEASES_PAGE) }
                .padding(vertical = FrameSpacing.S4),
        )
    }
}

/**
 * The notice, once per new version. It is composed at the root for the life of the activity: it also opens Android's
 * install screen when the installer asks for it, and goes on with an update once the owner comes back from the
 * "Install unknown apps" switch.
 */
@Composable
internal fun UpdateSheet() {
    val updates = rememberUpdates()
    val state by updates.state.collectAsStateWithLifecycle()
    val confirm by updates.installPrompt.collectAsStateWithLifecycle()
    val settings by rememberUiModel().settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val sheet = rememberGlassSheetState()
    var shown by remember { mutableStateOf<UpdateRelease?>(null) }

    LaunchedEffect(confirm) {
        val screen = confirm ?: return@LaunchedEffect
        updates.installPromptShown()
        try {
            context.startActivity(screen)
        } catch (_: ActivityNotFoundException) {
            updates.dismissError()
        }
    }
    LifecycleResumeEffect(updates) {
        updates.onReturned()
        onPauseOrDispose { }
    }
    // Not over the first-run tour and setup steps.
    val prompt = state.prompt?.takeIf { settings?.onboardingDone == true }
    LaunchedEffect(prompt) {
        if (prompt != null && shown == null) {
            shown = prompt
            sheet.open()
        }
    }
    // Closed by a drag, the scrim or Back: that answers "Later".
    LaunchedEffect(sheet.isOpen) {
        if (!sheet.isOpen && shown != null) {
            if (updates.state.value.prompt != null) updates.later()
            shown = null
        }
    }

    val release = shown ?: state.available
    GlassSheet(sheet, title = stringResource(R.string.app_updates_notice_title)) {
        if (release == null) return@GlassSheet
        Column(
            modifier = Modifier.padding(horizontal = FrameSpacing.S12),
            verticalArrangement = Arrangement.spacedBy(FrameSpacing.S12),
        ) {
            Offer(release)
            if (release.notes.isNotBlank()) {
                Column(Modifier.heightIn(max = NoticeNotesMaxHeight).verticalScroll(rememberScrollState())) {
                    ReleaseNotes(release.notes)
                }
            }
            StepArea(state, updates)
            if (release.installable) {
                WhitePill(
                    text = stringResource(R.string.app_updates_update),
                    onClick = updates::update,
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(FrameSpacing.S8)) {
                OutlinePill(
                    text = stringResource(R.string.app_updates_later),
                    onClick = {
                        updates.later()
                        sheet.close()
                    },
                    modifier = Modifier.weight(1f),
                )
                OutlinePill(
                    text = stringResource(R.string.app_updates_skip),
                    onClick = {
                        updates.cancel()
                        updates.skip()
                        sheet.close()
                    },
                    enabled = !state.busy || state.step is UpdateStep.Downloading,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** "Version 1.0.130 is available", then its date and size. */
@Composable
private fun Offer(release: UpdateRelease) {
    Column(verticalArrangement = Arrangement.spacedBy(FrameSpacing.S4)) {
        Text(
            text = stringResource(R.string.app_updates_available, bidiIsolate(release.versionName)),
            style = FrameType.Body.copy(fontWeight = FontWeight.W600),
            color = FrameColors.White,
        )
        val date = release.publishedAtMs?.let { dateLabel(it) }
        val size = release.sizeBytes.takeIf { it > 0 }?.let { fileSizeLabel(it) }
        val facts = when {
            date != null && size != null -> stringResource(R.string.app_updates_facts, date, bidiIsolate(size))
            date != null -> date
            size != null -> bidiIsolate(size)
            else -> null
        }
        if (facts != null) Text(facts, style = FrameType.Label, color = FrameColors.SecondaryText)
    }
}

/** When the last check ran and what it found. */
@Composable
private fun CheckLine(state: UpdateState) {
    val at = state.lastCheckAt
    val result = when (state.lastResult) {
        CheckResult.NEVER -> null
        CheckResult.UP_TO_DATE -> stringResource(R.string.app_updates_latest)
        // The offer itself is shown below.
        CheckResult.AVAILABLE -> null
        CheckResult.OFFLINE -> stringResource(R.string.app_updates_offline)
        CheckResult.RATE_LIMITED -> stringResource(R.string.app_updates_rate_limited)
        CheckResult.FAILED -> stringResource(R.string.app_updates_failed)
    }
    val time = if (at == null) stringResource(R.string.app_updates_never) else stringResource(R.string.app_updates_checked, dateTimeLabel(at))
    Text(time, style = FrameType.Label, color = FrameColors.SecondaryText)
    if (result != null) Text(result, style = FrameType.Label, color = FrameColors.White)
}

/** What the update is doing now, with the control that belongs to that step. */
@Composable
private fun StepArea(state: UpdateState, updates: AppUpdates) {
    val context = LocalContext.current
    when (val step = state.step) {
        UpdateStep.Idle -> Unit
        UpdateStep.Checking -> Working(stringResource(R.string.app_updates_checking))
        UpdateStep.Verifying -> Working(stringResource(R.string.app_updates_verifying))
        is UpdateStep.Downloading -> Column(verticalArrangement = Arrangement.spacedBy(FrameSpacing.S8)) {
            val done = bidiIsolate(fileSizeLabel(step.bytes))
            val text = if (step.total > 0) {
                ProgressLine(step.bytes.toFloat() / step.total, Modifier.fillMaxWidth(), FrameColors.Elevated)
                stringResource(R.string.app_updates_downloading, done, bidiIsolate(fileSizeLabel(step.total)))
            } else {
                ActivityLine(Modifier.fillMaxWidth())
                stringResource(R.string.app_updates_downloading_plain, done)
            }
            Text(text, style = FrameType.Label, color = FrameColors.SecondaryText)
            OutlinePill(stringResource(R.string.app_updates_cancel), onClick = updates::cancel)
        }
        UpdateStep.Installing -> Column(verticalArrangement = Arrangement.spacedBy(FrameSpacing.S8)) {
            Text(stringResource(R.string.app_updates_installing), style = FrameType.Label, color = FrameColors.White)
            OutlinePill(stringResource(R.string.app_updates_install), onClick = updates::update)
        }
        UpdateStep.NeedsPermission -> Column(verticalArrangement = Arrangement.spacedBy(FrameSpacing.S8)) {
            Text(stringResource(R.string.app_updates_permission), style = FrameType.Label, color = FrameColors.White)
            WhitePill(
                text = stringResource(R.string.app_updates_permission_open),
                onClick = {
                    try {
                        context.startActivity(updates.permissionIntent())
                    } catch (_: ActivityNotFoundException) {
                        Toast.makeText(context, R.string.app_updates_no_browser, Toast.LENGTH_SHORT).show()
                    }
                },
            )
        }
        is UpdateStep.Failed -> Column(verticalArrangement = Arrangement.spacedBy(FrameSpacing.S8)) {
            Text(stringResource(errorText(step.error)), style = FrameType.Label, color = FrameColors.Error)
            OutlinePill(stringResource(R.string.app_updates_ok), onClick = updates::dismissError)
        }
    }
}

@Composable
private fun Working(text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(FrameSpacing.S8)) {
        ActivityLine(Modifier.fillMaxWidth())
        Text(text, style = FrameType.Label, color = FrameColors.SecondaryText)
    }
}

/** The switch of the automatic check, with what it sends and when it runs. */
@Composable
private fun AutoCheckRow(checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .settingAnchor(Setting.UPDATE_AUTO)
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = FrameSpacing.S4),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FrameSpacing.S12),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(Setting.UPDATE_AUTO.title), style = FrameType.Body, color = FrameColors.White)
            Text(Setting.UPDATE_AUTO.hintText().orEmpty(), style = FrameType.Label, color = FrameColors.SecondaryText)
        }
        // The row is the switch: one target, read out as one.
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** "New in 1.0.130" over that release's notes. */
@Composable
private fun NotesSection(release: UpdateRelease) {
    if (release.notes.isBlank()) return
    Column(verticalArrangement = Arrangement.spacedBy(FrameSpacing.S8)) {
        Text(
            text = stringResource(R.string.app_updates_whats_new, bidiIsolate(release.versionName)),
            style = FrameType.Label,
            color = FrameColors.SecondaryText,
        )
        ReleaseNotes(release.notes)
    }
}

/**
 * Release notes as plain text: headings, bullets and bold. They run in their own direction whatever the app's
 * language is, so Arabic notes read right to left in the English app too.
 */
@Composable
internal fun ReleaseNotes(notes: String) {
    val blocks = remember(notes) { NotesMarkdown.parse(notes) }
    val rtl = remember(notes) { NotesMarkdown.isRtl(notes) }
    CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(FrameSpacing.S8)) {
            blocks.forEach { block ->
                val text = remember(block, rtl) { annotated(block.spans, rtl) }
                when (block) {
                    is NoteBlock.Heading -> Text(
                        text = text,
                        style = (if (block.level <= 2) FrameType.Title else FrameType.Body).copy(fontWeight = FontWeight.W600),
                        color = FrameColors.White,
                        modifier = Modifier.padding(top = FrameSpacing.S4),
                    )
                    is NoteBlock.Bullet -> Row(horizontalArrangement = Arrangement.spacedBy(BulletGap)) {
                        Text(block.marker ?: "•", style = FrameType.Body, color = FrameColors.SecondaryText)
                        Text(text, style = FrameType.Body, color = FrameColors.White, modifier = Modifier.weight(1f))
                    }
                    is NoteBlock.Paragraph -> Text(text, style = FrameType.Body, color = FrameColors.White)
                }
            }
        }
    }
}

private fun annotated(spans: List<NoteSpan>, rtl: Boolean): AnnotatedString = buildAnnotatedString {
    for (span in spans) {
        val words = if (rtl) NotesMarkdown.isolateLatin(span.text) else span.text
        if (span.bold) withStyle(SpanStyle(fontWeight = FontWeight.W700)) { append(words) } else append(words)
    }
}

private fun errorText(error: UpdateError): Int = when (error) {
    UpdateError.DOWNLOAD -> R.string.app_update_error_download
    UpdateError.NO_APK -> R.string.app_update_error_no_apk
    UpdateError.NOT_AN_APK -> R.string.app_update_error_not_apk
    UpdateError.OTHER_APP -> R.string.app_update_error_other_app
    UpdateError.NOT_NEWER -> R.string.app_update_error_not_newer
    UpdateError.OTHER_SIGNER -> R.string.app_update_error_other_signer
    UpdateError.INCOMPLETE -> R.string.app_update_error_incomplete
    UpdateError.INSTALL -> R.string.app_update_error_install
}

@Composable
private fun dateTimeLabel(epochMs: Long): String {
    val locale = LocalLocale.current.platformLocale
    return remember(epochMs, locale) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale).format(Date(epochMs))
    }
}

/** Opens a page in the browser. The app itself loads nothing from it. */
private fun Context.openPage(url: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, R.string.app_updates_no_browser, Toast.LENGTH_SHORT).show()
    }
}
