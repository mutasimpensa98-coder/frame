package com.frameglass.engine

import android.media.MediaFormat
import android.media.audiofx.AudioEffect
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import java.lang.ref.WeakReference

/** What the device's equaliser offers, and where its bands are now. Levels are in millibels. */
data class EqualiserInfo(
    val presets: List<String>,
    val minMb: Int,
    val maxMb: Int,
    /** The centre of each band in Hz, lowest first. */
    val centresHz: List<Int>,
    val levels: List<Int>,
    /** The preset in use, or null for bands set by hand or flat. */
    val preset: String?,
)

/** What the equaliser is asked to do: a preset by name, levels by hand, or flat when both are null. */
data class EqualiserRequest(val preset: String?, val bands: List<Int>?)

/**
 * The two effects that sit on the player's audio session: the volume boost (LoudnessEnhancer) and the equaliser.
 * Android ties both to a session id, so they are made again whenever the session changes, and released when
 * playback stops. Creating either can throw on a device whose audio stack lacks it, so every call is guarded:
 * the boost then does nothing, and [equaliserFailed] lets the screens hide the equaliser.
 *
 * In the chain they come after the app's own processing: the decoder (with its loudness control), then night
 * audio inside the app, then these on the session. The boost's own limiter keeps a boosted night mix from clipping.
 */
class AudioEffects {
    private var sessionId = C.AUDIO_SESSION_ID_UNSET
    private var enhancer: LoudnessEnhancer? = null
    private var equalizer: Equalizer? = null
    private var boostMb = 0
    private var equaliserWanted: EqualiserRequest? = null

    /** The device refused to make an equaliser, so the feature stays hidden for this run. */
    var equaliserFailed = false
        private set

    /** The equaliser as it stands after the last change, or null while it is off or missing. */
    var equaliser: EqualiserInfo? = null
        private set

    /** Called with each new session id. The effects follow it. */
    fun attach(id: Int) {
        if (id == sessionId) return
        releaseEffects()
        sessionId = id
        applyBoost()
        applyEqualiser()
    }

    /** Gain above the system volume, 0 for none. */
    fun setBoost(millibels: Int) {
        boostMb = millibels.coerceAtLeast(0)
        applyBoost()
    }

    /** Null turns the equaliser off and takes it out of the chain. */
    fun setEqualiser(request: EqualiserRequest?) {
        equaliserWanted = request
        applyEqualiser()
    }

    /** Playback stopped: the effects go, and come back with the next session. */
    fun release() {
        releaseEffects()
        sessionId = C.AUDIO_SESSION_ID_UNSET
    }

    private fun usable(): Boolean = sessionId != C.AUDIO_SESSION_ID_UNSET && sessionId != 0

    private fun applyBoost() {
        if (!usable()) return
        if (boostMb == 0) {
            // Left in place but off: making it again on the next boost would cost a moment of sound.
            enhancer?.let { runCatching { it.enabled = false } }
            return
        }
        val effect = enhancer ?: runCatching { LoudnessEnhancer(sessionId) }.getOrNull()?.also { enhancer = it } ?: return
        runCatching {
            effect.setTargetGain(boostMb)
            effect.enabled = true
        }
    }

    private fun applyEqualiser() {
        val wanted = equaliserWanted
        if (wanted == null || !usable() || equaliserFailed) {
            equalizer?.let { runCatching { it.release() } }
            equalizer = null
            equaliser = null
            return
        }
        val effect = equalizer ?: runCatching { Equalizer(0, sessionId) }.getOrNull()?.also { equalizer = it }
        if (effect == null) {
            equaliserFailed = true
            equaliser = null
            return
        }
        equaliser = runCatching { configure(effect, wanted) }.getOrElse {
            runCatching { effect.release() }
            equalizer = null
            equaliserFailed = true
            null
        }
    }

    private fun configure(effect: Equalizer, wanted: EqualiserRequest): EqualiserInfo {
        val bands = effect.numberOfBands.toInt()
        val range = effect.bandLevelRange
        val min = range[0].toInt()
        val max = range[1].toInt()
        val presets = (0 until effect.numberOfPresets).map { effect.getPresetName(it.toShort()) }
        val presetIndex = wanted.preset?.let(presets::indexOf)?.takeIf { it >= 0 }
        val levels = wanted.bands?.takeIf { it.size == bands }?.map { it.coerceIn(min, max) }
        when {
            levels != null -> levels.forEachIndexed { band, level -> effect.setBandLevel(band.toShort(), level.toShort()) }
            presetIndex != null -> effect.usePreset(presetIndex.toShort())
            else -> for (band in 0 until bands) effect.setBandLevel(band.toShort(), 0)
        }
        effect.enabled = true
        return EqualiserInfo(
            presets = presets,
            minMb = min,
            maxMb = max,
            centresHz = (0 until bands).map { effect.getCenterFreq(it.toShort()) / MILLI },
            levels = (0 until bands).map { effect.getBandLevel(it.toShort()).toInt() },
            preset = presets.getOrNull(presetIndex ?: -1).takeIf { levels == null },
        )
    }

    private fun releaseEffects() {
        enhancer?.let { runCatching { it.release() } }
        enhancer = null
        equalizer?.let { runCatching { it.release() } }
        equalizer = null
        equaliser = null
    }

    companion object {
        private const val MILLI = 1000

        /** True when the device lists an equaliser at all. A device can still refuse to make one, as [equaliserFailed] says. */
        fun equaliserListed(): Boolean = listed(AudioEffect.EFFECT_TYPE_EQUALIZER)

        fun boostListed(): Boolean = listed(AudioEffect.EFFECT_TYPE_LOUDNESS_ENHANCER)

        private fun listed(type: java.util.UUID): Boolean =
            runCatching { AudioEffect.queryEffects()?.any { it.type == type } == true }.getOrDefault(false)
    }
}

/**
 * «توحيد مستوى الصوت» on Android 15 and later. Media3 already gives every MediaCodec audio decoder the phone's own
 * LoudnessCodecController, which sets the loudness data of AAC and xHE-AAC tracks for the output in use. With this on,
 * the app asks those decoders for more: full compression of the dynamic range and full boost of quiet parts. Tracks
 * with no loudness data, and tracks the FFmpeg decoders play, are not changed; night audio is the tool for those.
 *
 * The phone's controller may write its own values again when the output changes, so the session calls [reapply]
 * after a route change. Turning this off affects decoders made from then on: the phone's own values for one already
 * playing cannot be read back, so the change is complete from the next video.
 */
@OptIn(UnstableApi::class)
class EvenLoudness {
    private val decoders = ArrayList<WeakReference<MediaCodecAdapter>>()

    @Volatile var enabled = false
        set(value) {
            field = value
            if (value) reapply()
        }

    /** Called on the playback thread for each new audio decoder. */
    fun track(adapter: MediaCodecAdapter) {
        synchronized(decoders) {
            decoders.removeAll { it.get() == null }
            decoders += WeakReference(adapter)
        }
        if (enabled) apply(adapter)
    }

    fun reapply() {
        if (!enabled) return
        val live = synchronized(decoders) {
            decoders.removeAll { it.get() == null }
            decoders.mapNotNull { it.get() }
        }
        live.forEach(::apply)
    }

    private fun apply(adapter: MediaCodecAdapter) {
        // A released decoder throws; it is dropped by the next pass.
        runCatching { adapter.setParameters(parameters()) }
    }

    private fun parameters(): Bundle = Bundle().apply {
        putInt(MediaFormat.KEY_AAC_DRC_EFFECT_TYPE, EFFECT_GENERAL_COMPRESSION)
        putInt(MediaFormat.KEY_AAC_DRC_BOOST_FACTOR, FULL)
        putInt(MediaFormat.KEY_AAC_DRC_ATTENUATION_FACTOR, FULL)
    }

    private companion object {
        /** MPEG-D DRC effect type 6, "general compression", as MediaFormat documents it. */
        const val EFFECT_GENERAL_COMPRESSION = 6
        const val FULL = 127
    }
}
