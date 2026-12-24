package com.frameglass.player.settings

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.frameglass.glass.FrameColors
import com.frameglass.player.ui.rememberUiModel

// Room kept above and below the row a result opened, so it does not sit under a bar or at the very edge.
private val AnchorRoom = 160.dp
private const val MarkWash = 0.2f
private const val MarkInMillis = 220
private const val MarkOutMillis = 520
private const val MarkBlinks = 2

// A result that opened a page whose row never showed, such as one behind the private folder's lock, is forgotten
// after this long, so the row does not light up at some later visit.
private const val FreshMillis = 4_000L

/**
 * The setting a search result just opened (owner request of 2026-12-24). It lives with the app, beside the other
 * flows of UiModel, because the page that reads it is not the page that set it. It is not saved: after a rotation
 * or a return to the page, nothing scrolls or lights up a second time.
 */
@Stable
internal class SettingFocus {
    var target by mutableStateOf<Setting?>(null)
        private set

    /** True once the row of [target] is composed and has taken over. A page stops looking for it then. */
    var reached by mutableStateOf(false)
        private set

    private var aimedAt = 0L

    val fresh: Boolean get() = SystemClock.uptimeMillis() - aimedAt < FreshMillis

    fun aim(setting: Setting) {
        reached = false
        aimedAt = SystemClock.uptimeMillis()
        target = setting
    }

    fun reach(setting: Setting) {
        if (target == setting) reached = true
    }

    /** Done with [setting]. A newer aim at another setting is left alone. */
    fun clear(setting: Setting) {
        if (target != setting) return
        target = null
        reached = false
    }
}

/**
 * Marks a row, or a whole section, as the place of [setting] on its page. It does nothing until a search result
 * aims at that setting. Then it scrolls the page so the row has room around it, and washes the row twice with the
 * accent, which is enough to catch the eye and gone before it can be taken for a selection.
 */
@Composable
internal fun Modifier.settingAnchor(setting: Setting): Modifier {
    val focus = rememberUiModel().settingFocus
    if (focus.target != setting) return this
    val requester = remember { BringIntoViewRequester() }
    val mark = remember { Animatable(0f) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val room = with(LocalDensity.current) { AnchorRoom.toPx() }
    val accent = FrameColors.Accent
    LaunchedEffect(setting) {
        try {
            if (!focus.fresh) return@LaunchedEffect
            focus.reach(setting)
            // One frame, so the row has its size and its place before the page is asked to move.
            withFrameNanos { }
            requester.bringIntoView(Rect(0f, -room, size.width.toFloat(), size.height + room))
            repeat(MarkBlinks) {
                mark.animateTo(1f, tween(MarkInMillis))
                mark.animateTo(0f, tween(MarkOutMillis))
            }
        } finally {
            focus.clear(setting)
        }
    }
    return this
        .onSizeChanged { size = it }
        .bringIntoViewRequester(requester)
        .drawWithContent {
            drawContent()
            if (mark.value > 0f) drawRect(accent, alpha = MarkWash * mark.value)
        }
}
