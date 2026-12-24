package com.frameglass.playerui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * The phone's time of day as the phone is set to show it, 12 or 24 hour, in the app's language: its digits and its
 * AM and PM. The formatter is made for each call, once a minute at most, so it always has the time zone of now.
 */
internal fun clockText(context: Context, locale: Locale, nowMs: Long): String {
    val pattern = DateFormat.getBestDateTimePattern(locale, PlayerClock.skeleton(DateFormat.is24HourFormat(context)))
    return SimpleDateFormat(pattern, locale).format(Date(nowMs))
}

/**
 * The text of the clock beside the time readout (owner request of 2026-12-24). While [running] it is read now, then
 * at each change of the minute, and again when the phone says its clock or its time zone was set. While not, nothing
 * waits and nothing listens, and the last text stays for the moment the controls take to fade.
 */
@Composable
internal fun rememberClockText(running: Boolean): String {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    if (running) ClockTicks { now = it }
    return remember(now, locale) { clockText(context, locale, now) }
}

@Composable
private fun ClockTicks(onTime: (Long) -> Unit) {
    val context = LocalContext.current
    // Counts what the phone reported, so the wait for the minute starts again from the clock as it is now.
    var changes by remember { mutableIntStateOf(0) }
    LaunchedEffect(changes) {
        while (true) {
            val now = System.currentTimeMillis()
            onTime(now)
            delay(PlayerClock.millisToNextMinute(now))
        }
    }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                // Android drops this process's remembered zone on the same event, but may do so after this call:
                // dropping it here as well makes the first reading after the change the right one.
                if (intent.action == Intent.ACTION_TIMEZONE_CHANGED) TimeZone.setDefault(null)
                changes++
            }
        }
        val filter = IntentFilter().apply {
            // The clock was set, by hand or by the network, or the 12 and 24 hour setting moved.
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        // Only the system may send these two, so the receiver needs no guard of its own on Android 11 and 12.
        val registered = runCatching { PlayerCompat.registerOwnReceiver(context, receiver, filter) }.isSuccess
        onDispose {
            if (registered) runCatching { context.unregisterReceiver(receiver) }
        }
    }
}
