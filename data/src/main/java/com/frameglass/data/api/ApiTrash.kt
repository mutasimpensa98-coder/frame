package com.frameglass.data.api

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.util.concurrent.TimeUnit

/*
 * The Trash page (owner request of 2026-12-24). A delete from Frame sends files to the phone's trash through
 * MediaStore, and until this page nothing in Frame could show them or bring one back. It reaches the screens through
 * [MediaManager.trash], as in ApiExtras.kt, so MediaManager and its fakes stay as they are.
 */

/** A file of the phone's trash. [id] names it for this run of the app only. */
data class TrashFile(val id: String, val name: String, val sizeBytes: Long)

/**
 * A trashed video. [name] is the name it had before Android marked it, and [folder] the folder it came from, relative
 * to its drive and empty for the top of the drive. [subtitles] are the subtitle files that went to the trash with it,
 * and they come back, or go for good, with it. [framePath] is the picture Frame already keeps for it, if it knew the
 * video before it was deleted.
 */
data class TrashItem(
    val id: String,
    val name: String,
    val folder: String,
    val sizeBytes: Long,
    /** When Android removes it by itself, or null when the phone does not say. */
    val expiresAtMs: Long?,
    val subtitles: List<TrashFile> = emptyList(),
    val framePath: String? = null,
) {
    /** Everything this row holds on storage: the video and its subtitles. */
    val totalBytes: Long get() = sizeBytes + subtitles.sumOf { it.sizeBytes }

    /**
     * Whole days before Android removes it, counted up, so a video with an hour left still reads as one day. Zero
     * when its time has passed and the phone has not got to it yet. Null when the phone gave no date.
     */
    fun daysLeft(nowMs: Long): Int? {
        val left = (expiresAtMs ?: return null) - nowMs
        if (left <= 0) return 0
        val day = TimeUnit.DAYS.toMillis(1)
        return ((left + day - 1) / day).toInt()
    }
}

/** The trashed videos of every drive, newest deleted first. */
data class TrashContents(val items: List<TrashItem>) {
    /** What the trash holds on storage, which comes back only when it is emptied. */
    val totalBytes: Long get() = items.sumOf { it.totalBytes }
}

enum class TrashAction { RESTORE, DELETE }

/**
 * What a restore or a delete for good would do. The screen shows all of it and asks before a delete. It is frozen
 * when the owner sees it: only [items] are touched, and each only while it is still the file that was shown.
 */
data class TrashPlan(
    val action: TrashAction,
    val items: List<TrashItem>,
    val fileCount: Int,
    val subtitleCount: Int,
    /** Videos and subtitles together. */
    val totalBytes: Long,
    val sampleNames: List<String>,
    /** For a restore: how many have a file of the same name in their folder now, so Android renames or refuses them. */
    val nameTakenCount: Int = 0,
)

data class TrashResult(
    val action: TrashAction,
    /** Videos restored, or deleted for good. */
    val done: Int,
    /** For a restore: the videos Android brought back under another name, as "old name → new name" pairs. */
    val renamed: List<Pair<String, String>>,
    /** The names of the videos that stayed in the trash. */
    val failed: List<String>,
    /** What a delete for good gave back. A restore frees nothing. */
    val freedBytes: Long,
)

interface PhoneTrash {
    /** Null until the first read. A drive whose trash cannot be read adds nothing, and the others still show. */
    val contents: Flow<TrashContents?>

    /** Reads the trash again. The page asks when it opens and comes back; a delete and a restore ask by themselves. */
    fun refresh()

    suspend fun plan(action: TrashAction, items: List<TrashItem>): TrashPlan

    /** Runs only a plan the owner saw. A restored video is rescanned, and its row takes it back with its progress. */
    suspend fun run(plan: TrashPlan): TrashResult
}

/** Implemented by the object behind [MediaManager]. */
interface TrashSource {
    val trash: PhoneTrash
}

private object NoTrash : PhoneTrash {
    override val contents: Flow<TrashContents?> = flowOf(TrashContents(emptyList()))
    override fun refresh() = Unit
    override suspend fun plan(action: TrashAction, items: List<TrashItem>) = TrashPlan(action, emptyList(), 0, 0, 0, emptyList())
    override suspend fun run(plan: TrashPlan) = TrashResult(plan.action, 0, emptyList(), plan.items.map { it.name }, 0)
}

/** The phone's trash for videos. Empty for a fake that has none. */
val MediaManager.trash: PhoneTrash get() = (this as? TrashSource)?.trash ?: NoTrash
