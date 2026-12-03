package com.frameglass.playerui

import android.os.Build
import android.view.SurfaceView
import androidx.annotation.RequiresApi

/**
 * Android 15 and later: the HDR headroom of the video surface (HdrHeadroom chooses the value). The video plays in a
 * SurfaceView, whose own limit needs no HDR colour mode on the window, as the Android Developers blog of September
 * 2025 says. Older phones change nothing. Null leaves an SDR video as it is, after undoing any limit an HDR video
 * before it left behind.
 */
internal object SurfaceHeadroom {
    private var limited = false

    fun set(surface: SurfaceView, headroom: Float?) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        val value = headroom ?: if (limited) HdrHeadroom.NO_LIMIT else return
        limited = value != HdrHeadroom.NO_LIMIT
        Api35.apply(surface, value)
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private object Api35 {
        // A surface that is going away can throw; the next change sets it again.
        fun apply(surface: SurfaceView, value: Float) {
            runCatching { surface.setDesiredHdrHeadroom(value) }
        }
    }
}
