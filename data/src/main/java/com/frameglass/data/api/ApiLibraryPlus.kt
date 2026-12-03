package com.frameglass.data.api

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/*
 * Library plus (owner requests of 2026-11-29): the owner's own rating of a title, the rows of Home in the owner's
 * order with a switch each, rows saved from Library's filters, and richer filters in Library. The settings are
 * nullable fields of AppSettings where null is "never chosen", so an install and a backup from before them need no
 * migration. The rating is a nullable column of Title, added by the step from schema 6 to 7.
 */

/** The owner's own rating of a title: a whole number from [MIN] to [MAX], or none. */
object MyRating {
    const val MIN = 1
    const val MAX = 10

    /** [value] when it is a rating, otherwise null, so a stray number never reaches the database. */
    fun valid(value: Int?): Int? = value?.takeIf { it in MIN..MAX }
}

/** How long a title runs. The bounds differ for a film and for the episodes of a series; see TitleFilterRules. */
enum class LengthBand { SHORT, MEDIUM, LONG }

/** Where the owner is with a title. */
enum class WatchFilter { UNWATCHED, IN_PROGRESS, WATCHED }

/**
 * The filters of Library's filter sheet, on top of the chip in view. Every field left at its default lets every
 * title through, and the fields that are set must all match.
 */
data class TitleFilters(
    /** A title with any of these genres passes. */
    val genres: Set<String> = emptySet(),
    /** The first year of a decade, such as 1990 for the 1990s. */
    val decade: Int? = null,
    val length: LengthBand? = null,
    /** A sidecar or an embedded subtitle exists for at least one file. The database does not keep its language. */
    val subtitles: Boolean = false,
    /** The TMDB rating, or IMDb where it is all there is, at least this. */
    val minRating: Int? = null,
    /** The owner's own rating at least this. [MyRating.MIN] is "rated by me", whatever the rating. */
    val minMyRating: Int? = null,
    val watch: WatchFilter? = null,
) {
    /** How many kinds of filter are set, for the count on the filter button. Several genres count once. */
    val activeCount: Int
        get() = listOf(
            genres.isNotEmpty(), decade != null, length != null, subtitles, minRating != null, minMyRating != null,
            watch != null,
        ).count { it }

    val isEmpty: Boolean get() = activeCount == 0

    companion object {
        /** The steps the sheet offers for the TMDB or IMDb rating. */
        val RATING_STEPS = listOf(6, 7, 8)

        /** The steps the sheet offers for the owner's own rating. The first is "rated by me". */
        val MY_RATING_STEPS = listOf(MyRating.MIN, 5, 7, 9)
    }
}

/** What the filter sheet can offer for the chip in view: the genres and decades its titles have. */
data class FilterFacets(val genres: List<String> = emptyList(), val decades: List<Int> = emptyList())

/** A row of Home the owner saved from Library: a chip, a sort and filters, under the owner's own name. */
data class SavedRow(
    /** Never changes once made, and never holds a comma, so HomeRows can store it. */
    val id: String,
    val name: String,
    val filter: LibraryFilter,
    val sort: LibrarySort,
    val filters: TitleFilters = TitleFilters(),
)

/** The rows Home builds by itself. [id] is what is stored and never changes. */
enum class HomeRowSlot(val id: String) {
    CONTINUE("continue"),
    WATCHLIST("watchlist"),
    TOP_RATED("top_rated"),
    GENRE("genre"),
    COLLECTION("collection"),
    RECENT("recent"),
    VIDEOS("videos"),
    ;

    companion object {
        fun of(id: String?): HomeRowSlot? = entries.firstOrNull { it.id == id }
    }
}

/**
 * The rules of Home's rows. The choice is one string: every row in the owner's order, with a minus before the
 * ones that are off, as "continue,-genre,top_rated,saved:k3x". A saved row is named by its id. With nothing stored
 * Home picks its rows by itself, as F-U5 says; once the owner changes a row, every row that is on shows in the
 * owner's order when it has something to show, and the hero stays on top.
 */
object HomeRows {
    private const val SEPARATOR = ","
    private const val OFF = "-"
    private const val SAVED = "saved:"

    /** The rows Home builds, in the order of the automatic Home. */
    val DefaultOrder: List<String> = HomeRowSlot.entries.map { it.id }

    /**
     * Off when nothing is stored yet. The automatic Home shows Recently added only when it has no other row, so a
     * first change on the page must not bring it in beside the others.
     */
    val DefaultOff: Set<String> = setOf(HomeRowSlot.RECENT.id)

    fun savedKey(rowId: String): String = SAVED + rowId

    /** The SavedRow.id a key names, or null for a row Home builds. */
    fun savedIdOf(key: String): String? = key.takeIf { it.startsWith(SAVED) }?.removePrefix(SAVED)

    /** The owner's rows as stored: every row in order, and the ones that are off. */
    class Layout(val order: List<String>, val off: Set<String>) {
        val visible: List<String> get() = order.filter { it !in off }
        fun isOn(key: String): Boolean = key in order && key !in off
    }

    private fun known(saved: List<SavedRow>): Set<String> = DefaultOrder.toSet() + saved.map { savedKey(it.id) }

    /** What a stored value says, or null when nothing usable is stored. Unknown and removed rows are skipped. */
    fun layout(stored: String?, saved: List<SavedRow>): Layout? {
        if (stored == null) return null
        val known = known(saved)
        val order = ArrayList<String>()
        val off = HashSet<String>()
        for (part in stored.split(SEPARATOR)) {
            val token = part.trim()
            val isOff = token.startsWith(OFF)
            val key = token.removePrefix(OFF)
            if (key !in known || key in order) continue
            order += key
            if (isOff) off += key
        }
        if (order.isEmpty()) return null
        return Layout(complete(order, saved), off)
    }

    /**
     * [order] with every row in it once. A row Home builds that it does not name goes right after the nearest one
     * the default order has before it, or first. A saved row it does not name, as one just saved, goes last.
     */
    fun complete(order: List<String>, saved: List<SavedRow>): List<String> {
        val known = known(saved)
        val out = order.distinct().filter { it in known }.toMutableList()
        for (key in DefaultOrder) {
            if (key in out) continue
            val before = DefaultOrder.subList(0, DefaultOrder.indexOf(key)).lastOrNull { it in out }
            out.add(if (before == null) 0 else out.indexOf(before) + 1, key)
        }
        saved.map { savedKey(it.id) }.filter { it !in out }.forEach { out += it }
        return out
    }

    /** Every row in the owner's order, the ones that are off among them, as the Home rows page lists them. */
    fun order(stored: String?, saved: List<SavedRow>): List<String> =
        layout(stored, saved)?.order ?: complete(emptyList(), saved)

    /** The rows that are off. Nothing stored is [DefaultOff]. */
    fun off(stored: String?, saved: List<SavedRow>): Set<String> = layout(stored, saved)?.off ?: DefaultOff

    fun encode(order: List<String>, off: Collection<String>, saved: List<SavedRow>): String =
        complete(order, saved).joinToString(SEPARATOR) { if (it in off) OFF + it else it }

    /** A stored or restored value as this build writes it, or null when it holds no usable choice. */
    fun normalise(stored: String?, saved: List<SavedRow>): String? =
        layout(stored, saved)?.let { encode(it.order, it.off, saved) }

    /** [order] after the row at [from] moved to [to]. Anything out of range changes nothing. */
    fun moved(order: List<String>, from: Int, to: Int): List<String> {
        if (from !in order.indices || to !in order.indices || from == to) return order
        return order.toMutableList().apply { add(to, removeAt(from)) }
    }

    /** The key of a row of HomeFeed.rows. */
    fun keyOf(row: HomeRow): String = when (row.kind) {
        HomeRowKind.TOP_RATED -> HomeRowSlot.TOP_RATED.id
        HomeRowKind.GENRE -> HomeRowSlot.GENRE.id
        HomeRowKind.COLLECTION -> HomeRowSlot.COLLECTION.id
        HomeRowKind.VIDEOS -> HomeRowSlot.VIDEOS.id
        HomeRowKind.RECENT -> HomeRowSlot.RECENT.id
        HomeRowKind.WATCHLIST -> HomeRowSlot.WATCHLIST.id
        HomeRowKind.SAVED -> savedKey(row.label.orEmpty())
    }

    /**
     * Where Continue watching goes among [rows]: before the first row the owner put after it. HomeFeed keeps it
     * apart from the rows, because its cards are not titles. The automatic Home has it first.
     */
    fun continueIndex(settings: AppSettings, rows: List<HomeRow>): Int {
        val layout = settings.homeLayout() ?: return 0
        val at = layout.order.indexOf(HomeRowSlot.CONTINUE.id)
        val index = rows.indexOfFirst { layout.order.indexOf(keyOf(it)) > at }
        return if (index < 0) rows.size else index
    }
}

/** The owner's rows of Home, or null while Home picks them by itself. */
fun AppSettings.homeLayout(): HomeRows.Layout? = HomeRows.layout(homeRows, savedRows.orEmpty())

/** Every row in the owner's order, as the Home rows page lists them. */
fun AppSettings.homeOrder(): List<String> = HomeRows.order(homeRows, savedRows.orEmpty())

fun AppSettings.homeRowOn(key: String): Boolean = key !in HomeRows.off(homeRows, savedRows.orEmpty())

/** Remembers the owner's order of the rows, and keeps which are on. */
fun AppSettings.withHomeOrder(order: List<String>): AppSettings {
    val saved = savedRows.orEmpty()
    return copy(homeRows = HomeRows.normalise(HomeRows.encode(order, HomeRows.off(homeRows, saved), saved), saved))
}

/** Turns one row on or off, in the order the owner set. */
fun AppSettings.withHomeRow(key: String, on: Boolean): AppSettings {
    val saved = savedRows.orEmpty()
    val off = HomeRows.off(homeRows, saved).let { if (on) it - key else it + key }
    return copy(homeRows = HomeRows.normalise(HomeRows.encode(homeOrder(), off, saved), saved))
}

/** Back to the rows Home picks by itself. The saved rows stay, and show after the automatic ones. */
fun AppSettings.withAutomaticHome(): AppSettings = copy(homeRows = null)

fun AppSettings.savedRow(id: String): SavedRow? = savedRows?.firstOrNull { it.id == id }

/** Adds [row] at the end of Home, switched on. */
fun AppSettings.withSavedRow(row: SavedRow): AppSettings {
    val saved = savedRows.orEmpty().filter { it.id != row.id } + row
    return copy(savedRows = saved, homeRows = HomeRows.normalise(homeRows, saved))
}

/** Deletes a saved row, and its place in the order with it. */
fun AppSettings.withoutSavedRow(id: String): AppSettings {
    val saved = savedRows.orEmpty().filter { it.id != id }
    return copy(savedRows = saved.ifEmpty { null }, homeRows = HomeRows.normalise(homeRows, saved))
}

/**
 * How saved rows are written in the settings file and the backup: JSON, read one row at a time, so a row a later
 * build wrote with a chip this build does not know is skipped and the others stay.
 */
object SavedRows {
    private val json = Json { ignoreUnknownKeys = true }

    /** A new SavedRow.id that no row of [taken] has: base 36 of [seed], with a counter after it when needed. */
    fun newId(taken: List<SavedRow>, seed: Long): String {
        val ids = taken.mapTo(HashSet()) { it.id }
        val base = seed.coerceAtLeast(0).toString(36)
        return generateSequence(0) { it + 1 }.map { if (it == 0) base else "$base-$it" }.first { it !in ids }
    }

    fun encode(rows: List<SavedRow>): String = buildJsonArray {
        for (row in rows) {
            add(
                buildJsonObject {
                    put("id", row.id)
                    put("name", row.name)
                    put("filter", row.filter.name)
                    put("sort", row.sort.name)
                    put("genres", JsonArray(row.filters.genres.sorted().map(::JsonPrimitive)))
                    put("decade", row.filters.decade)
                    put("length", row.filters.length?.name)
                    put("subtitles", row.filters.subtitles)
                    put("minRating", row.filters.minRating)
                    put("minMyRating", row.filters.minMyRating)
                    put("watch", row.filters.watch?.name)
                },
            )
        }
    }.toString()

    /** Null for nothing stored, a damaged value, or no row this build can show. */
    fun decode(text: String?): List<SavedRow>? {
        if (text.isNullOrBlank()) return null
        val items = runCatching { json.parseToJsonElement(text).jsonArray }.getOrNull() ?: return null
        val rows = items.mapNotNull { runCatching { row(it.jsonObject) }.getOrNull() }.distinctBy { it.id }
        return rows.ifEmpty { null }
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull

    private fun JsonObject.number(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

    private inline fun <reified T : Enum<T>> JsonObject.choice(key: String): T? =
        text(key)?.let { name -> enumValues<T>().firstOrNull { it.name == name } }

    private fun row(o: JsonObject): SavedRow? {
        val id = o.text("id")?.takeIf { it.isNotBlank() && ',' !in it && ' ' !in it } ?: return null
        val name = o.text("name")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val filter = o.choice<LibraryFilter>("filter")?.takeIf { it != LibraryFilter.FOLDERS } ?: return null
        val genres = (o["genres"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank) }.toSet()
        return SavedRow(
            id = id,
            name = name,
            filter = filter,
            sort = o.choice<LibrarySort>("sort") ?: LibrarySort.RECENT,
            filters = TitleFilters(
                genres = genres,
                decade = o.number("decade"),
                length = o.choice<LengthBand>("length"),
                subtitles = (o["subtitles"] as? JsonPrimitive)?.booleanOrNull == true,
                minRating = o.number("minRating"),
                minMyRating = MyRating.valid(o.number("minMyRating")),
                watch = o.choice<WatchFilter>("watch"),
            ),
        )
    }
}

/** Implemented by the object behind [LibraryRepository]. */
interface LibraryPlusSource {
    suspend fun setMyRating(titleId: Long, rating: Int?)
    fun refinedTitles(filter: LibraryFilter, sort: LibrarySort, filters: TitleFilters): Flow<List<TitleCard>>
    fun filterFacets(filter: LibraryFilter): Flow<FilterFacets>
}

/** Sets the owner's own rating, 1 to 10, or clears it with null. Anything else clears it too. */
suspend fun LibraryRepository.setMyRating(titleId: Long, rating: Int?) {
    (this as? LibraryPlusSource)?.setMyRating(titleId, MyRating.valid(rating))
}

/** Library's list with the filter sheet on top of the chip. With no filter set it is LibraryRepository.titles. */
fun LibraryRepository.refinedTitles(filter: LibraryFilter, sort: LibrarySort, filters: TitleFilters): Flow<List<TitleCard>> {
    val source = this as? LibraryPlusSource
    return if (source == null || filters.isEmpty) titles(filter, sort) else source.refinedTitles(filter, sort, filters)
}

/** The genres and decades the titles under [filter] have, for the filter sheet. */
fun LibraryRepository.filterFacets(filter: LibraryFilter): Flow<FilterFacets> =
    (this as? LibraryPlusSource)?.filterFacets(filter) ?: flowOf(FilterFacets())
