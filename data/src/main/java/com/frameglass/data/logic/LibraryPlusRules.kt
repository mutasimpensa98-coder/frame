package com.frameglass.data.logic

import com.frameglass.data.api.FilterFacets
import com.frameglass.data.api.LengthBand
import com.frameglass.data.api.TitleFilters
import com.frameglass.data.api.WatchFilter
import java.util.concurrent.TimeUnit

/**
 * What the filters of Library look at for one title, taken from the in-memory snapshot, so a filter never runs a
 * query per title. Pure, so the rules are tested without a phone.
 */
internal data class FilterFacts(
    val genres: List<String>,
    val year: Int?,
    /** True for a series or an anime, whose length is that of one episode. */
    val episodic: Boolean,
    /** A film's own length, or the usual length of one episode. 0 when unknown. */
    val lengthMs: Long,
    val hasSubtitles: Boolean,
    /** The card rating, TMDB by default and IMDb where it is all there is. */
    val rating: Double?,
    val myRating: Int?,
    val watched: Boolean,
    val started: Boolean,
)

/** Owner request of 2026-11-29: the filter sheet of Library. */
internal object TitleFilterRules {
    private val SHORT_MS = TimeUnit.MINUTES.toMillis(30)

    /** A film over two hours is long. */
    private val LONG_FILM_MS = TimeUnit.MINUTES.toMillis(120)

    /** An episode over an hour is long: a drama hour runs 40 to 60 minutes, and a sitcom or anime under 30. */
    private val LONG_EPISODE_MS = TimeUnit.MINUTES.toMillis(60)

    /** The band of a length, or null when the length is not known, which no length filter lets through. */
    fun band(lengthMs: Long, episodic: Boolean): LengthBand? = when {
        lengthMs <= 0 -> null
        lengthMs < SHORT_MS -> LengthBand.SHORT
        lengthMs > (if (episodic) LONG_EPISODE_MS else LONG_FILM_MS) -> LengthBand.LONG
        else -> LengthBand.MEDIUM
    }

    /** 1990 for any year of the 1990s. */
    fun decadeOf(year: Int): Int = Math.floorDiv(year, 10) * 10

    /** The middle of the known lengths, so one long special does not make a whole series long. */
    fun usualLength(lengths: List<Long>): Long {
        val known = lengths.filter { it > 0 }.sorted()
        return if (known.isEmpty()) 0 else known[known.size / 2]
    }

    fun matches(facts: FilterFacts, f: TitleFilters): Boolean {
        if (f.genres.isNotEmpty() && facts.genres.none { it in f.genres }) return false
        if (f.decade != null && (facts.year == null || decadeOf(facts.year) != f.decade)) return false
        if (f.length != null && band(facts.lengthMs, facts.episodic) != f.length) return false
        if (f.subtitles && !facts.hasSubtitles) return false
        if (f.minRating != null && (facts.rating ?: -1.0) < f.minRating) return false
        if (f.minMyRating != null && (facts.myRating ?: 0) < f.minMyRating) return false
        return when (f.watch) {
            null -> true
            WatchFilter.WATCHED -> facts.watched
            WatchFilter.IN_PROGRESS -> facts.started && !facts.watched
            WatchFilter.UNWATCHED -> !facts.started
        }
    }

    /** Genres by how many titles have them, most first, and decades newest first. */
    fun facets(items: List<FilterFacts>): FilterFacets {
        val genres = items.flatMap { it.genres.distinct() }.groupingBy { it }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key }
        val decades = items.mapNotNull { it.year?.let(::decadeOf) }.distinct().sortedDescending()
        return FilterFacets(genres, decades)
    }
}

/** The facts of [this] for the filters. */
internal fun TitleInfo.filterFacts(): FilterFacts = FilterFacts(
    genres = genres,
    year = title.year,
    episodic = !isMovie && !isClip,
    lengthMs = if (isMovie || isClip) durationMs else TitleFilterRules.usualLength(playables.map { it.durationMs }),
    hasSubtitles = playables.any { p -> p.files.any { it.hasSidecarSub || it.hasEmbeddedSub } },
    rating = rating?.value,
    myRating = myRating,
    watched = watched,
    started = started,
)
