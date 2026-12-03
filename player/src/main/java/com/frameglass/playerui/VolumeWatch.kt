package com.frameglass.playerui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings

/**
 * Tells the session when the phone's volume may have changed, by whatever means: the hardware keys, the system's
 * own slider, another app. The player handles no volume key itself, so it has to watch the volume and not the keys
 * (review of 2026-12-03). Two sources feed one callback, because neither is promised on every phone: the system's
 * volume broadcast, which comes at once, and the volume settings, which the system writes a moment later. The
 * callback only makes the session read the volume again, so a second or a stray call changes nothing.
 */
internal class VolumeWatch(private val context: Context, private val onChange: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())

    private val settings = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) = onChange()
    }

    private val broadcast = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = onChange()
    }

    private var started = false

    fun start() {
        if (started) return
        started = true
        runCatching { context.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, settings) }
        runCatching { PlayerCompat.registerOwnReceiver(context, broadcast, IntentFilter(VOLUME_CHANGED)) }
    }

    fun stop() {
        if (!started) return
        started = false
        runCatching { context.contentResolver.unregisterContentObserver(settings) }
        runCatching { context.unregisterReceiver(broadcast) }
    }

    private companion object {
        /** AudioManager.VOLUME_CHANGED_ACTION, which the SDK does not name. Sent by the system for every stream. */
        const val VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
    }
}
