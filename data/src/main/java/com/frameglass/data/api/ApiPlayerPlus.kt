package com.frameglass.data.api

/*
 * Player plus (owner requests of 2026-11-29): which optional buttons the player shows and in what order, what
 * happens after a video ends, and the audio extras (volume boost, even loudness, equaliser). Every field is new
 * with a default, so an install and a backup from before them need no migration.
 *
 * The buttons are one string in AppSettings, as the bar sections are: every button in the owner's order, with a
 * minus before the ones that are off, as "audio,subtitles,-speed,fit,episodes,-screenshot". With nothing stored the
 * player shows the default row. A button the string does not name, such as one a later build adds, takes its
 * default state, so a new button that is on by default appears without the owner having to look for it.
 */

/**
 * The optional buttons of the player's lower row. Play and pause, the seek bar, back, lock and ⋮ More are fixed and
 * are not here. [id] is what is stored and never changes. [defaultOn] is the row before this setting existed.
 * [alwaysInMore] buttons were rows of More before they could be buttons, so More keeps them whatever the switch says;
 * the others appear in More only while their button is off, so nothing the player can do is ever out of reach.
 */
enum class PlayerButton(val id: String, val defaultOn: Boolean, val alwaysInMore: Boolean) {
    SUBTITLES("subtitles", defaultOn = true, alwaysInMore = false),
    AUDIO("audio", defaultOn = true, alwaysInMore = false),
    SPEED("speed", defaultOn = true, alwaysInMore = false),
    FIT("fit", defaultOn = true, alwaysInMore = false),
    EPISODES("episodes", defaultOn = true, alwaysInMore = false),
    SCREENSHOT("screenshot", defaultOn = false, alwaysInMore = true),
    SLEEP("sleep", defaultOn = false, alwaysInMore = true),
    AB_LOOP("abloop", defaultOn = false, alwaysInMore = true),
    ROTATE("rotate", defaultOn = false, alwaysInMore = true),

    // Playlists (owner request of 2026-11-29). Off by default, so each is a row of More until the owner turns it on.
    /** Repeat off, all or one. */
    REPEAT("repeat", defaultOn = false, alwaysInMore = false),

    /** Shuffle the queue. It shows only while a queue plays. */
    SHUFFLE("shuffle", defaultOn = false, alwaysInMore = false),

    /** The "Up next" sheet. It shows only while a queue plays. */
    QUEUE("queue", defaultOn = false, alwaysInMore = false),
    ;

    companion object {
        fun of(id: String?): PlayerButton? = entries.firstOrNull { it.id == id }
    }
}

/** The rules of the player's buttons. Pure, so they are tested without a phone. */
object PlayerButtons {
    /** Every button, in the order of the default row. */
    val DefaultOrder: List<PlayerButton> = PlayerButton.entries

    /** The row before this setting existed. */
    val Default: List<PlayerButton> = DefaultOrder.filter { it.defaultOn }

    private const val SEPARATOR = ","
    private const val OFF = "-"

    private class Layout(val order: List<PlayerButton>, val on: Set<PlayerButton>) {
        val visible: List<PlayerButton> get() = order.filter { it in on }
    }

    /** What a stored value says, or null when it names no button this build knows. */
    private fun layout(stored: String?): Layout? {
        if (stored == null) return null
        val order = ArrayList<PlayerButton>()
        val on = HashSet<PlayerButton>()
        for (part in stored.split(SEPARATOR)) {
            val token = part.trim()
            val button = PlayerButton.of(token.removePrefix(OFF)) ?: continue
            if (button in order) continue
            order += button
            if (!token.startsWith(OFF)) on += button
        }
        if (order.isEmpty()) return null
        // A button the value does not name takes its default state.
        for (button in DefaultOrder) if (button !in order && button.defaultOn) on += button
        return Layout(complete(order), on)
    }

    /**
     * [order] with every button in it once. A button it does not name goes right after the nearest one the default
     * order has before it, or first when there is none.
     */
    fun complete(order: List<PlayerButton>): List<PlayerButton> {
        val out = order.distinct().toMutableList()
        for (button in DefaultOrder) {
            if (button in out) continue
            val before = DefaultOrder.subList(0, DefaultOrder.indexOf(button)).lastOrNull { it in out }
            out.add(if (before == null) 0 else out.indexOf(before) + 1, button)
        }
        return out
    }

    /** The buttons a stored value turns on, in the owner's order. Nothing stored, or a damaged value, is the default. */
    fun parse(stored: String?): List<PlayerButton> = layout(stored)?.visible ?: Default

    /** Every button in the owner's order, the ones that are off among them. */
    fun order(stored: String?): List<PlayerButton> = layout(stored)?.order ?: DefaultOrder

    /** What is written for the buttons [on], in [order]. */
    fun encode(order: List<PlayerButton>, on: Collection<PlayerButton>): String =
        complete(order).joinToString(SEPARATOR) { if (it in on) it.id else OFF + it.id }

    /** A stored or restored value as this build writes it, or null when it holds no usable choice. */
    fun normalise(stored: String?): String? = layout(stored)?.let { encode(it.order, it.on) }

    /** [enabled] after one switch moved, in [order]. Every button may go, because More holds them all then. */
    fun toggle(
        enabled: Collection<PlayerButton>,
        button: PlayerButton,
        on: Boolean,
        order: List<PlayerButton> = DefaultOrder,
    ): List<PlayerButton> {
        val next = if (on) enabled + button else enabled - button
        return complete(order).filter { it in next }
    }

    /** [order] after the button at [from] moved to [to]. Anything out of range changes nothing. */
    fun moved(order: List<PlayerButton>, from: Int, to: Int): List<PlayerButton> = ListMoves.moved(order, from, to)

    /** The buttons More lists as rows of their own, in the owner's order: those that are off and were never rows. */
    fun inMore(stored: String?): List<PlayerButton> {
        val on = parse(stored)
        return order(stored).filter { it !in on && !it.alwaysInMore }
    }
}

/** A move of one item in a list, shared by every reorderable list of settings. */
object ListMoves {
    fun <T> moved(order: List<T>, from: Int, to: Int): List<T> {
        if (from !in order.indices || to !in order.indices || from == to) return order
        return order.toMutableList().apply { add(to, removeAt(from)) }
    }
}

/** What the player does when a video plays to its end (owner request of 2026-11-29). */
enum class AfterVideoEnds {
    /** What the player always did: the next-episode card when there is a next one, otherwise it closes. */
    NOTHING,

    /** The next one starts at once at the end, with no card. The credits card stays as it was. */
    PLAY_NEXT,

    /** A card asks whether to delete the file that was just finished. Only the owner's red confirm deletes. */
    OFFER_DELETE,
    ;

    companion object {
        /** A stored or restored name. Anything unknown is the default. */
        fun parse(name: String?): AfterVideoEnds? = entries.firstOrNull { it.name == name }
    }
}

/**
 * The equaliser's setting. A preset is kept by its name, because a device numbers its presets its own way and a
 * restored backup may land on another phone. Custom bands are kept as levels in millibels, lowest band first; they
 * apply only on a device with that many bands, and each is held inside the device's range.
 */
data class EqualiserChoice(val preset: String? = null, val bands: List<Int>? = null) {
    val isCustom: Boolean get() = bands != null

    companion object {
        private const val PRESET = "preset:"
        private const val BANDS = "bands:"
        private const val SEPARATOR = ","

        /** The stored text, or null for nothing usable, which is the device's flat bands. */
        fun parse(text: String?): EqualiserChoice? {
            if (text == null) return null
            return when {
                text.startsWith(PRESET) -> text.removePrefix(PRESET).takeIf { it.isNotBlank() }?.let { EqualiserChoice(preset = it) }
                text.startsWith(BANDS) -> {
                    val levels = text.removePrefix(BANDS).split(SEPARATOR).map { it.trim().toIntOrNull() }
                    if (levels.isEmpty() || levels.any { it == null }) null else EqualiserChoice(bands = levels.filterNotNull())
                }
                else -> null
            }
        }

        fun encode(choice: EqualiserChoice): String? = when {
            choice.bands != null -> choice.bands.takeIf { it.isNotEmpty() }?.joinToString(SEPARATOR, prefix = BANDS)
            choice.preset != null -> choice.preset.takeIf { it.isNotBlank() }?.let { PRESET + it }
            else -> null
        }

        /** A stored or restored value as this build writes it, or null. */
        fun normalise(text: String?): String? = parse(text)?.let(::encode)

        /**
         * The levels to set on a device with [bandCount] bands between [minMb] and [maxMb], or null when the stored
         * bands were made on a device with another number of bands.
         */
        fun levelsFor(choice: EqualiserChoice, bandCount: Int, minMb: Int, maxMb: Int): List<Int>? {
            val bands = choice.bands ?: return null
            if (bands.size != bandCount || minMb > maxMb) return null
            return bands.map { it.coerceIn(minMb, maxMb) }
        }
    }
}

/** The player's buttons now, in order. */
fun AppSettings.playerButtonRow(): List<PlayerButton> = PlayerButtons.parse(playerButtons)

/** Every button in the owner's order, the ones that are off among them, as the Player buttons page lists them. */
fun AppSettings.playerButtonOrder(): List<PlayerButton> = PlayerButtons.order(playerButtons)

/** Remembers which buttons are on, in the order the owner set. */
fun AppSettings.withPlayerButtons(on: Collection<PlayerButton>): AppSettings =
    copy(playerButtons = PlayerButtons.normalise(PlayerButtons.encode(playerButtonOrder(), on)))

/** Remembers the owner's order of the buttons and keeps which are on. */
fun AppSettings.withPlayerButtonOrder(order: List<PlayerButton>): AppSettings =
    copy(playerButtons = PlayerButtons.normalise(PlayerButtons.encode(order, playerButtonRow())))

/** The equaliser's setting, or null for the device's flat bands. */
fun AppSettings.equaliserChoice(): EqualiserChoice? = EqualiserChoice.parse(equaliser)

fun AppSettings.withEqualiser(choice: EqualiserChoice?): AppSettings =
    copy(equaliser = choice?.let(EqualiserChoice::encode))
