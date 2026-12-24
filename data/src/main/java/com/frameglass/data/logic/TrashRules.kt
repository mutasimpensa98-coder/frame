package com.frameglass.data.logic

import com.frameglass.data.api.TrashAction
import com.frameglass.data.api.TrashContents
import com.frameglass.data.api.TrashFile
import com.frameglass.data.api.TrashItem
import com.frameglass.data.api.TrashPlan
import com.frameglass.data.api.TrashResult
import java.util.concurrent.TimeUnit

/** One trashed row of MediaStore, as its columns say. Nothing here is read from a file path. */
internal data class TrashRow(
    /** MediaStore's name of the drive. */
    val volume: String,
    val id: Long,
    val video: Boolean,
    val displayName: String,
    val relativePath: String,
    val sizeBytes: Long,
    val expiresAtMs: Long?,
) {
    val key: String get() = TrashRules.keyOf(volume, id)
}

/** What happened to one planned video. [newName] is the name it has after a restore. */
internal data class TrashOutcome(val item: TrashItem, val done: Boolean, val newName: String? = null)

/**
 * The rules of the Trash page (owner request of 2026-12-24): how a trashed row reads, which subtitles belong to which
 * video, the order of the page, and what a restore or a delete for good may touch. No Android in it, so JVM tests
 * cover every decision that changes a file.
 */
internal object TrashRules {
    const val SAMPLE_NAMES = 5

    // Android marks a trashed file ".trashed-<the second it expires>-<its name>", and a half-written one ".pending-".
    private val MARK = Regex("""^\.(trashed|pending)-\d+-""")

    // A subtitle trashed with its video expires in the same moment. Anything further apart went in another delete.
    private val SAME_DELETE_MS = TimeUnit.MINUTES.toMillis(10)

    fun keyOf(volume: String, id: Long): String = "$volume:$id"

    /**
     * The name the file had. Android's mark is cut once, and only at the start: a name that merely holds the word
     * further in, or that never had the mark, as on a phone that keeps trashed files under their own names in a
     * folder of its own, is left as it is.
     */
    fun cleanName(displayName: String): String {
        val name = displayName.trim()
        return MARK.find(name)?.let { name.substring(it.range.last + 1) }?.ifEmpty { name } ?: name
    }

    /**
     * The folder a trashed file came from, from RELATIVE_PATH: no slash at either end, and without a folder a phone
     * may keep its trash in, whose name starts with ".trash".
     */
    fun folderOf(relativePath: String): String =
        relativePath.split('/').filter { it.isNotBlank() && !it.lowercase().startsWith(".trash") }.joinToString("/")

    /** The last folder of [folderOf], which is what a row has room for. Empty at the top of a drive. */
    fun folderName(folder: String): String = folder.substringAfterLast('/')

    private fun base(name: String): String = name.substringBeforeLast('.', name)

    private fun sameDelete(a: Long?, b: Long?): Boolean = a == null || b == null || kotlin.math.abs(a - b) <= SAME_DELETE_MS

    /** "Film.srt" and "Film.ar.srt" belong to "Film.mkv". "Film 2.srt" does not. */
    private fun reads(subtitle: String, video: String): Boolean {
        val wanted = base(video).lowercase()
        val name = base(subtitle).lowercase()
        return name == wanted || name.startsWith("$wanted.")
    }

    /**
     * The page: every trashed video, newest deleted first, each with the subtitles that went with it. A subtitle
     * goes to one video only, the one whose name fits it longest, and only if both were trashed in one delete and
     * from one folder. A trashed subtitle no trashed video reads is not Frame's to show, and is left out.
     * [frames] gives the picture Frame keeps for a video, by the key of its row here.
     */
    fun contents(rows: List<TrashRow>, frames: Map<String, String> = emptyMap()): TrashContents {
        val videos = rows.filter { it.video }
        val subtitles = rows.filter { !it.video && SidecarMatcher.isSubtitle(cleanName(it.displayName)) }
        val owned = HashMap<String, MutableList<TrashRow>>()
        for (subtitle in subtitles) {
            val name = cleanName(subtitle.displayName)
            val owner = videos
                .filter { it.volume == subtitle.volume && folderOf(it.relativePath) == folderOf(subtitle.relativePath) }
                .filter { sameDelete(it.expiresAtMs, subtitle.expiresAtMs) && reads(name, cleanName(it.displayName)) }
                .maxByOrNull { base(cleanName(it.displayName)).length }
                ?: continue
            owned.getOrPut(owner.key) { ArrayList() } += subtitle
        }
        val items = videos.map { video ->
            TrashItem(
                id = video.key,
                name = cleanName(video.displayName),
                folder = folderOf(video.relativePath),
                sizeBytes = video.sizeBytes,
                expiresAtMs = video.expiresAtMs,
                subtitles = owned[video.key].orEmpty()
                    .map { TrashFile(it.key, cleanName(it.displayName), it.sizeBytes) }
                    .sortedBy { it.name.lowercase() },
                framePath = frames[video.key],
            )
        }
        return TrashContents(items.sortedWith(ORDER))
    }

    /** Newest deleted first: the one Android keeps longest. A row with no date goes last, then by name. */
    private val ORDER: Comparator<TrashItem> =
        compareByDescending<TrashItem> { it.expiresAtMs ?: Long.MIN_VALUE }.thenBy { it.name.lowercase() }.thenBy { it.id }

    /**
     * What the owner is asked about. A video picked twice counts once. [nameTaken] are the ids whose old name is in
     * use in their folder now, which matters to a restore only.
     */
    fun plan(action: TrashAction, items: List<TrashItem>, nameTaken: Set<String> = emptySet()): TrashPlan {
        val chosen = items.distinctBy { it.id }
        return TrashPlan(
            action = action,
            items = chosen,
            fileCount = chosen.size,
            subtitleCount = chosen.sumOf { it.subtitles.size },
            totalBytes = chosen.sumOf { it.totalBytes },
            sampleNames = chosen.take(SAMPLE_NAMES).map { it.name },
            nameTakenCount = if (action == TrashAction.RESTORE) chosen.count { it.id in nameTaken } else 0,
        )
    }

    /**
     * The planned videos that may still be touched: each must be in the trash now, under the name and with the size
     * the owner saw. One that left the trash meanwhile, or whose id now names another file, is refused, and is
     * reported as not done. Of its subtitles only those still there in the same way go with it.
     */
    fun checked(plan: TrashPlan, now: List<TrashRow>): Pair<List<TrashItem>, List<TrashItem>> {
        val current = now.associateBy { it.key }
        fun same(id: String, name: String, size: Long): Boolean {
            val row = current[id] ?: return false
            return cleanName(row.displayName) == name && row.sizeBytes == size
        }
        val (ok, refused) = plan.items.partition { current[it.id]?.video == true && same(it.id, it.name, it.sizeBytes) }
        return ok.map { item -> item.copy(subtitles = item.subtitles.filter { same(it.id, it.name, it.sizeBytes) }) } to refused
    }

    /**
     * The message after the run. Only a delete for good frees space, and only by what really went: the video, and
     * [freedSubtitles] for the subtitles that went with them.
     */
    fun result(plan: TrashPlan, outcomes: List<TrashOutcome>, refused: List<TrashItem>, freedSubtitles: Long = 0): TrashResult {
        val done = outcomes.filter { it.done }
        return TrashResult(
            action = plan.action,
            done = done.size,
            renamed = done.mapNotNull { outcome -> outcome.newName?.takeIf { it != outcome.item.name }?.let { outcome.item.name to it } },
            failed = outcomes.filter { !it.done }.map { it.item.name } + refused.map { it.name },
            freedBytes = if (plan.action == TrashAction.DELETE) done.sumOf { it.item.sizeBytes } + freedSubtitles else 0,
        )
    }
}
