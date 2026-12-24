package com.frameglass.playerui

/**
 * «الساعة الحالية بجانب توقيت الحلقة» (owner request of 2026-12-24): the phone's time of day beside the player's time
 * readout, as pure rules. The clock changes once a minute, so nothing here works by the second.
 */
internal object PlayerClock {
    const val MINUTE_MS = 60_000L

    /**
     * How long to wait at [nowMs], the phone's wall clock, until it shows the next minute. Never 0: on the very
     * boundary the minute on screen is already right, and the wait is for the one after it. A wait that ends a
     * little early asks again and gets the few milliseconds that are left.
     */
    fun millisToNextMinute(nowMs: Long): Long = MINUTE_MS - Math.floorMod(nowMs, MINUTE_MS)

    /**
     * Whether the clock keeps time now. Only while the owner can see it: the setting is on, the controls show and
     * the player is the screen in front. With the controls hidden, in the pop-up or behind another app nothing
     * waits and nothing listens.
     */
    fun runs(settingOn: Boolean, controlsShown: Boolean, resumed: Boolean): Boolean = settingOn && controlsShown && resumed

    /** What the phone's 12 or 24 hour setting asks of the locale: hours and minutes, with AM and PM only on 12. */
    fun skeleton(is24Hour: Boolean): String = if (is24Hour) "Hm" else "hm"
}

/**
 * Where the clock sits. Its place is beside the readout, on the readout's own line. That line also holds the
 * owner's buttons on a wide window, and the clock must never cost the row a button, squeeze the readout or touch
 * ⋮ More: when the line has no room for it, the clock moves up to the end of the title line, above the seek bar,
 * where only the title gives way.
 */
internal object ClockRoom {
    /**
     * True when the clock fits beside the readout. [lineWidth] is the whole line, [readoutWidth] and [clockWidth]
     * the two pills and [gap] the space between them. [buttons] is how many of the owner's buttons want the same
     * line, 0 when they have a line of their own; each is [buttonSize] wide, ⋮ More too, and [padding] is what the
     * row's ends take. All widths in the same unit.
     */
    fun besideReadout(
        lineWidth: Float,
        readoutWidth: Float,
        clockWidth: Float,
        gap: Float,
        buttons: Int = 0,
        buttonSize: Float = 0f,
        padding: Float = 0f,
    ): Boolean {
        val withClock = lineWidth - readoutWidth - gap - clockWidth
        if (withClock < 0f) return false
        if (buttons <= 0) return true
        // A row that already hands buttons to More for want of room must not hand over one more for the clock.
        val before = ButtonRow.capacity(lineWidth - readoutWidth, buttonSize, padding).coerceAtMost(buttons)
        val after = ButtonRow.capacity(withClock, buttonSize, padding).coerceAtMost(buttons)
        return after >= before
    }
}
