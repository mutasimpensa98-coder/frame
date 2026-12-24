package com.frameglass.playerui

/**
 * «استكمال أي فيديو» (owner request of 2026-12-24): where a video starts when the player opens it. :data says where
 * it was left; this decides whether the player goes there.
 */
internal object ResumeStart {
    /**
     * The position to start at. [resumeMs] is where the video was left, or 0. A video not yet watched resumes
     * there however it was reached, as it always did. [rewatch] is a place inside a video already watched: it
     * resumes when the owner [picked] the video, from any screen, and starts from the beginning when the video only
     * came up as the next one, by auto-play, the Next button or a queue moving on, because a list played again
     * must not open each video where it was skipped last time. A rewatch left inside the credits, at
     * [creditsStartMs] or later, has nothing left to continue and starts over too.
     */
    fun startMs(resumeMs: Long, rewatch: Boolean, picked: Boolean, creditsStartMs: Long? = null): Long = when {
        resumeMs <= 0L -> 0L
        !rewatch -> resumeMs
        !picked -> 0L
        creditsStartMs != null && resumeMs >= creditsStartMs -> 0L
        else -> resumeMs
    }
}

/**
 * «ابدأ من الأول»: a video that resumed jumps into its middle, so for a few seconds a pill offers the way back to its
 * start. It is an offer and not a question: playback never waits for it.
 */
internal object RestartOffer {
    /** How long the pill stays once the video plays. */
    const val SHOWN_MS = 6_000L

    /** Whether a play that starts at [startMs] brings the offer: only one that did not start at the beginning. */
    fun offered(startMs: Long): Boolean = startMs > 0L

    /**
     * Whether the pill is drawn while the offer stands. A next-episode card or the delete offer holds the corner
     * whole, and the end of a video is no time to offer its start. While the screen is locked a stray touch must
     * not cost the place the video was left at. Skip intro and Skip recap do not hide it: the pill stacks above.
     */
    fun visible(offered: Boolean, nextCard: Boolean, deleteOffer: Boolean, locked: Boolean): Boolean =
        offered && !nextCard && !deleteOffer && !locked
}
