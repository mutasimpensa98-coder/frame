package com.frameglass.data.api

/*
 * Bar sections (owner requests of 2026-11-22 and 2026-11-29): which of the main pages have a place in the tab bar,
 * and in what order. The choice is one string in AppSettings: every section in the owner's order, with a minus
 * before the ones that are off, as "library,home,-folders,-search,settings". With nothing stored the bar shows the
 * default, so an install from before this setting opens on the default bar. A build from before the order reads
 * the same string: it skips the ids with a minus, which it does not know, and shows the rest in its own order.
 */

/** The pages that can sit in the tab bar, in the order of the default bar. [id] is what is stored and never changes. */
enum class BarSection(val id: String) {
    HOME("home"),
    FOLDERS("folders"),
    LIBRARY("library"),
    SEARCH("search"),
    SETTINGS("settings"),
    ;

    /** A page of videos. Settings is not one: the bar may lose it, and a gear button then stands in for it. */
    val isContent: Boolean get() = this != SETTINGS

    companion object {
        fun of(id: String?): BarSection? = entries.firstOrNull { it.id == id }
    }
}

/** The rules of the bar's sections. Pure, so they are tested without a phone. */
object BarSections {
    /** Search is a section the owner can turn on. It is off by default, because Library has a search of its own. */
    val Default: List<BarSection> = listOf(BarSection.HOME, BarSection.FOLDERS, BarSection.LIBRARY, BarSection.SETTINGS)

    /** Every section, in the order of the default bar. */
    val DefaultOrder: List<BarSection> = BarSection.entries

    private const val SEPARATOR = ","
    private const val OFF = "-"

    /** The owner's bar as stored: every section in the owner's order, and the ones that are on. */
    private class Layout(val order: List<BarSection>, val on: Set<BarSection>) {
        val visible: List<BarSection> get() = order.filter { it in on }
    }

    /** What a stored value says, or null when it names no content section that is on. */
    private fun layout(stored: String?): Layout? {
        if (stored == null) return null
        val order = ArrayList<BarSection>()
        val on = HashSet<BarSection>()
        for (part in stored.split(SEPARATOR)) {
            val token = part.trim()
            val off = token.startsWith(OFF)
            val section = BarSection.of(token.removePrefix(OFF)) ?: continue
            if (section in order) continue
            order += section
            if (!off) on += section
        }
        if (on.none { it.isContent }) return null
        return Layout(complete(order), on)
    }

    /**
     * [order] with every section in it once. A section it does not name, as in a value written before the order
     * was stored or by a build that knew fewer sections, goes right after the nearest one the default order has
     * before it, or first when there is none.
     */
    fun complete(order: List<BarSection>): List<BarSection> {
        val out = order.distinct().toMutableList()
        for (section in DefaultOrder) {
            if (section in out) continue
            val before = DefaultOrder.subList(0, DefaultOrder.indexOf(section)).lastOrNull { it in out }
            out.add(if (before == null) 0 else out.indexOf(before) + 1, section)
        }
        return out
    }

    /**
     * The sections a stored value turns on, in the owner's order. Nothing stored is the default, and so is a value
     * that would leave no content section, such as an empty or a damaged one. An id this build does not know is
     * skipped.
     */
    fun parse(stored: String?): List<BarSection> = layout(stored)?.visible ?: Default

    /** Every section in the owner's order, the ones that are off among them. */
    fun order(stored: String?): List<BarSection> = layout(stored)?.order ?: DefaultOrder

    /** What is written for the sections [on], in [order]. */
    fun encode(order: List<BarSection>, on: Collection<BarSection>): String =
        complete(order).joinToString(SEPARATOR) { if (it in on) it.id else OFF + it.id }

    /** A stored or restored value as this build writes it, or null when it holds no usable choice. */
    fun normalise(stored: String?): String? = layout(stored)?.let { encode(it.order, it.on) }

    /** False for the last content section still on: the bar never loses every page of videos. */
    fun canTurnOff(section: BarSection, enabled: Collection<BarSection>): Boolean =
        section in enabled && (!section.isContent || enabled.any { it.isContent && it != section })

    /** [enabled] after one switch moved, in [order]. A switch that may not move leaves it as it was. */
    fun toggle(
        enabled: Collection<BarSection>,
        section: BarSection,
        on: Boolean,
        order: List<BarSection> = DefaultOrder,
    ): List<BarSection> {
        val next = when {
            on -> enabled + section
            canTurnOff(section, enabled) -> enabled - section
            else -> enabled
        }
        return complete(order).filter { it in next }
    }

    /** [order] after the section at [from] moved to [to]. Anything out of range changes nothing. */
    fun moved(order: List<BarSection>, from: Int, to: Int): List<BarSection> {
        if (from !in order.indices || to !in order.indices || from == to) return order
        return order.toMutableList().apply { add(to, removeAt(from)) }
    }
}

/** The sections in the bar now, in order. */
fun AppSettings.visibleSections(): List<BarSection> = BarSections.parse(barSections)

/** Every section in the owner's order, the ones that are off among them, as the Bar sections page lists them. */
fun AppSettings.barOrder(): List<BarSection> = BarSections.order(barSections)

/** Remembers the owner's choice of sections, in the order the owner set. */
fun AppSettings.withSections(sections: Collection<BarSection>): AppSettings =
    copy(barSections = BarSections.normalise(BarSections.encode(barOrder(), sections)))

/** Remembers the owner's order of the sections, those that are off among them, and keeps which are on. */
fun AppSettings.withOrder(order: List<BarSection>): AppSettings =
    copy(barSections = BarSections.normalise(BarSections.encode(order, visibleSections())))
