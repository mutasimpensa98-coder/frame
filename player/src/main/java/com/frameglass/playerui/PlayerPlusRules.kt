package com.frameglass.playerui

import com.frameglass.data.api.AfterVideoEnds
import com.frameglass.data.api.PlaybackItem
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * «رفع الصوت فوق 100%»: the volume swipe runs from 0 to 1 over the system volume, then on into a boost up to 2,
 * which reads as 200 %. At the top of the system volume the swipe meets a short flat stretch, so a swipe that only
 * meant to reach full volume does not slide into the boost by accident.
 */
internal object VolumeBoost {
    /** 200 %. */
    const val MAX = 2f

    /** How far past full volume the finger travels before the boost starts, on the 0 to 2 scale. */
    const val DETENT = 0.08f

    /** At 200 % the boost adds this much gain: twice as loud to the ear, as +10 dB is heard. */
    const val MAX_GAIN_MB = 1000

    /** The level shown and used for a finger position [raw], from 0 to 2 + [DETENT]. */
    fun levelOf(raw: Float): Float = when {
        raw <= 1f -> raw.coerceAtLeast(0f)
        raw <= 1f + DETENT -> 1f
        // The top is exact, so the indicator reads 200 % and not 199 %.
        raw >= MAX_RAW -> MAX
        else -> (raw - DETENT).coerceAtMost(MAX)
    }

    /** Where the finger starts for a level, so a new swipe picks up where the last one left off. */
    fun rawOf(level: Float): Float = if (level <= 1f) level.coerceAtLeast(0f) else level.coerceAtMost(MAX) + DETENT

    /** The highest finger position. */
    const val MAX_RAW = MAX + DETENT

    /** The boost part of a level: 1 is none, 2 is the most. */
    fun boostOf(level: Float): Float = level.coerceIn(1f, MAX)

    /** The gain for [boost], in millibels: 0 at 1, [MAX_GAIN_MB] at 2, even steps for the ear between. */
    fun gainMb(boost: Float): Int {
        val clamped = boost.coerceIn(1f, MAX)
        return (MAX_GAIN_MB * ln(clamped) / ln(MAX)).roundToInt()
    }

    /** The boost to start a new video with. */
    fun forNewVideo(current: Float, keep: Boolean): Float = if (keep) current.coerceIn(1f, MAX) else 1f

    /**
     * The boost that may stand at this system volume (review of 2026-12-03). It exists only on top of full volume:
     * once the volume is lower, by the hardware keys or any other way, a gain left on would make every step of the
     * system volume louder than it says, with nothing on screen to show why.
     */
    fun atVolume(boost: Float, systemAtMax: Boolean): Float = if (systemAtMax) boost.coerceIn(1f, MAX) else 1f

    /**
     * The boost after the sound moved to another output: headphones or a Bluetooth speaker plugged in or taken
     * away. It goes back to 100 % whatever "keep the boost" says, because +10 dB chosen for the phone's speaker is
     * not something to wake up to in the ears. [before] is null until the outputs were read once, which is no change.
     */
    fun afterRouteChange(boost: Float, before: Set<Int>?, now: Set<Int>): Float =
        if (before != null && before != now) 1f else boost

    /**
     * Where the finger starts a volume swipe. Below full volume there is no boost to pick up, so the swipe starts
     * at the volume itself and its first movement up can only make the sound louder.
     */
    fun swipeStart(systemLevel: Float, boost: Float): Float = if (systemLevel >= 1f) rawOf(boost) else systemLevel.coerceAtLeast(0f)

    /** 100 to 200, as the indicator shows it. */
    fun percent(level: Float): Int = (level * 100f).roundToInt()
}

/** What the end of a video brings, after the sleep timer and the A-B loop had their say. */
internal enum class EndStep {
    /** The rules the player always had: EpisodeEnd.atEnd. */
    USUAL,

    /** «شغّل التالي»: the next one starts at once, with no card. */
    PLAY_NEXT,

    /** «اقترح حذف الملف»: the card that asks whether to delete the file. */
    OFFER_DELETE,

    /** Repeat one (owner request of 2026-11-29): the same video again from its start. */
    REPEAT,
}

/**
 * «بعد انتهاء الفيديو» (owner request of 2026-11-29) as pure rules. A video counts as finished when playback reaches
 * its end, or runs into its credits, the same F-S3 moment that marks it watched. The offer to delete only ever
 * opens the app's own delete confirmation, so nothing goes without the owner's red confirm.
 */
/** The equaliser's list of presets, as the sheet shows it. */
internal object EqualiserRules {
    // The name Android's equaliser gives its preset with every band at nought. It is not translated.
    private const val DEVICE_FLAT = "Flat"

    /**
     * The device's presets below the sheet's own "Flat" row. The device has a preset of the same name and the same
     * sound, and listing it gave two rows called Flat (seen on the owner's phone on 2026-12-03).
     */
    fun listed(presets: List<String>): List<String> = presets.filterNot { it.trim().equals(DEVICE_FLAT, ignoreCase = true) }
}

internal object AfterEndRules {
    /**
     * Whether this item may be offered for delete at all: a library file, not one opened from another app, and never
     * one from the private folder, whose files are deleted only from inside the unlocked folder.
     */
    fun canOfferDelete(item: PlaybackItem?): Boolean =
        item != null && !item.isPrivate && item.fileRowId != null && item.uri.startsWith("/")

    /**
     * The step at the true end. The sleep timer set to the end of the episode wins over every choice, as it always
     * did, and then repeat one, which the owner turned on for this very video. The offer needs the full window on
     * screen: behind the screen or in the pop-up nobody could answer it, so the usual end follows. While a queue
     * plays ([inQueue]) the offer never opens: a list is played to be played again, and a card after every video of
     * it would stand in its way. [hasNext] is then the queue's next video.
     */
    fun atEnd(
        choice: AfterVideoEnds,
        sleepsAtEnd: Boolean,
        hasNext: Boolean,
        fullWindow: Boolean,
        canDelete: Boolean,
        answered: Boolean,
        repeatOne: Boolean = false,
        inQueue: Boolean = false,
    ): EndStep = when {
        sleepsAtEnd -> EndStep.USUAL
        repeatOne -> EndStep.REPEAT
        choice == AfterVideoEnds.OFFER_DELETE && !inQueue && fullWindow && canDelete && !answered -> EndStep.OFFER_DELETE
        choice == AfterVideoEnds.PLAY_NEXT && hasNext -> EndStep.PLAY_NEXT
        else -> EndStep.USUAL
    }

    /**
     * Whether the offer opens as playback runs into the credits. It takes the corner the next-episode card uses, and
     * the card comes after "Keep", with its countdown as before. A sleep timer for the end of the episode or a loop,
     * the A-B one or repeat one, means the owner is not done with it, so nothing opens then. Nor while a queue plays.
     */
    fun atCredits(
        choice: AfterVideoEnds,
        sleepsAtEnd: Boolean,
        looping: Boolean,
        fullWindow: Boolean,
        canDelete: Boolean,
        answered: Boolean,
        inQueue: Boolean = false,
    ): Boolean =
        choice == AfterVideoEnds.OFFER_DELETE && !inQueue && !sleepsAtEnd && !looping && fullWindow && canDelete && !answered
}

/** The delete offer once it is on screen (review and owner decision of 2026-12-03). */
internal object DeleteOffer {
    /**
     * True when a seek to [positionMs] takes the offer back. It was raised when playback reached [raisedAtMs], the
     * start of the credits or the end of the video: gone back before that point, the owner is watching again, and
     * a card left up would hide the next-episode card, the Next button and Skip intro. It is not an answer, so the
     * offer may come again when playback gets there again.
     */
    fun withdrawnBySeek(raisedAtMs: Long?, positionMs: Long): Boolean = raisedAtMs != null && positionMs < raisedAtMs

    /**
     * How long the offer waits for an answer (owner decision of 2026-12-03). It must not halt playback: with no
     * answer in this time it goes, as "Keep" does, and the end carries on exactly as with the setting on "Nothing".
     */
    const val SHOWN_MS = 8_000L

    /** What is left of the wait at [nowMs], when it runs out at [untilMs]. Both on the same clock. */
    fun millisLeft(nowMs: Long, untilMs: Long): Long = (untilMs - nowMs).coerceIn(0L, SHOWN_MS)

    /** The length of the card's shrinking bar: 1 when the offer comes, 0 when it goes. */
    fun fractionLeft(nowMs: Long, untilMs: Long): Float = millisLeft(nowMs, untilMs) / SHOWN_MS.toFloat()
}

/**
 * The player's lower row on a narrow window (review of 2026-12-03). ⋮ More is the only way to Info, Set intro and
 * Mark watched, so it always keeps its full size, and the owner's buttons take the room that is left, in the
 * owner's order. The ones that do not fit are not squeezed: they leave the row and become rows of More, so nothing
 * the player can do is ever out of reach.
 */
internal object ButtonRow {
    /** The buttons the row shows, and those More lists because the row had no room for them. */
    data class Split<T>(val shown: List<T>, val overflow: List<T>)

    /**
     * How many of the owner's buttons fit in [width] beside More. Every button, More among them, is [buttonSize]
     * wide, and [padding] is what the row's own ends take together. All in the same unit.
     */
    fun capacity(width: Float, buttonSize: Float, padding: Float): Int {
        if (buttonSize <= 0f) return 0
        val afterMore = width - padding - buttonSize
        return if (afterMore <= 0f) 0 else (afterMore / buttonSize).toInt()
    }

    /** The first buttons of [buttons] that fit, in order, and the rest for More. */
    fun <T> split(buttons: List<T>, width: Float, buttonSize: Float, padding: Float): Split<T> {
        val room = capacity(width, buttonSize, padding).coerceAtMost(buttons.size)
        return Split(buttons.take(room), buttons.drop(room))
    }

    /**
     * The buttons More lists as rows of their own, in the owner's order: those that are off, as before, and those
     * that are on and found no room in the row ([overflow]). A button that always was a row of More is left out,
     * because More lists it anyway.
     */
    fun <T> moreRows(order: List<T>, on: Collection<T>, overflow: Collection<T>, alwaysInMore: (T) -> Boolean): List<T> =
        order.filter { (it !in on || it in overflow) && !alwaysInMore(it) }
}

/**
 * «وضوح الأزرار فوق فيديو HDR»: on Android 15 and later the HDR headroom of the video is held low while controls or
 * a sheet are over it, so white text and icons are not dimmed beside bright highlights, as the Android Developers
 * blog of September 2025 advises (about 2x for a mixed scene). With the video alone there is no limit.
 */
internal object HdrHeadroom {
    /** About 2x of SDR white, the blog's figure for a mixed scene. */
    const val WITH_CONTROLS = 2f

    /** 0 asks for no limit. */
    const val NO_LIMIT = 0f

    /** The headroom to ask for, or null to leave the surface as it is, which an SDR video always does. */
    fun choose(isHdr: Boolean, overlayShown: Boolean): Float? = when {
        !isHdr -> null
        overlayShown -> WITH_CONTROLS
        else -> NO_LIMIT
    }
}

/**
 * The previous button of a queue (owner request of 2026-11-29). Well into a video it goes back to the video's own
 * start, as every player does, and only near the start does it leave for the video before.
 */
internal object QueueSteps {
    /** Past this, "previous" restarts the video that plays. */
    const val RESTART_AFTER_MS = 5_000L

    /** True when "previous" should restart the current video: it is well under way, or nothing comes before it. */
    fun restarts(positionMs: Long, hasPrevious: Boolean): Boolean = !hasPrevious || positionMs > RESTART_AFTER_MS
}
