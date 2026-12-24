package com.frameglass.data.repo

import android.content.IntentSender
import android.net.Uri
import com.frameglass.data.api.PhoneTrash
import com.frameglass.data.api.TrashAction
import com.frameglass.data.api.TrashContents
import com.frameglass.data.api.TrashItem
import com.frameglass.data.api.TrashPlan
import com.frameglass.data.api.TrashResult
import com.frameglass.data.logic.ParsePaths
import com.frameglass.data.logic.TrashOutcome
import com.frameglass.data.logic.TrashRow
import com.frameglass.data.logic.TrashRules
import com.frameglass.data.scan.MediaStoreTrash
import com.frameglass.data.scan.Volumes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The Trash page's side of the Media Manager (owner request of 2026-12-24). It reads the phone's trash through
 * MediaStore, and restores or deletes for good only what a plan the owner saw names. The library database is only
 * read here, for the picture of a video Frame knew. A restore changes no row itself: it asks for a scan, and the
 * scan finds the file back at its row's own path and marks the row available again, or, when Android gave the file
 * another name, finds its row by the identity of its contents and moves the row to the new path. Either way the
 * row, and with it the progress, the match and the cover, is the one the video had.
 */
internal class PhoneTrashImpl(
    private val store: MediaStoreTrash,
    private val volumes: Volumes,
    private val snapshots: SnapshotSource,
    private val scope: CoroutineScope,
    /** Android's own confirmation, shown by the screen. False when nothing can show it or the owner said no. */
    private val askConsent: suspend (IntentSender?) -> Boolean,
    private val rescan: () -> Unit,
) : PhoneTrash {
    private val running = Mutex()
    private val state = MutableStateFlow<TrashContents?>(null)

    override val contents: Flow<TrashContents?> get() = state

    override fun refresh() {
        scope.launch { runCatching { reload() } }
    }

    private suspend fun reload() = withContext(Dispatchers.IO) {
        val rows = store.trashed()
        // The pictures are a nicety read from the library: without them the page still lists the trash.
        val frames = runCatching { frames(rows) }.getOrDefault(emptyMap())
        state.value = TrashRules.contents(rows, frames)
    }

    /** The picture Frame keeps for a trashed video it knew: the row whose path the video had before the delete. */
    private suspend fun frames(rows: List<TrashRow>): Map<String, String> {
        val videos = rows.filter { it.video }
        if (videos.isEmpty()) return emptyMap()
        val drives = volumes.mounted().mapNotNull { volume -> volume.mediaStoreName?.let { it to volume.uuid } }.toMap()
        val known = snapshots.fresh().files
            .filter { it.framePath != null }
            .associateBy { it.volumeUuid to it.relPath.lowercase() }
        return videos.mapNotNull { row ->
            val drive = drives[row.volume] ?: return@mapNotNull null
            val path = ParsePaths.join(TrashRules.folderOf(row.relativePath), TrashRules.cleanName(row.displayName))
            val frame = known[drive to path.lowercase()]?.framePath ?: return@mapNotNull null
            if (File(frame).isFile) row.key to frame else null
        }.toMap()
    }

    override suspend fun plan(action: TrashAction, items: List<TrashItem>): TrashPlan = withContext(Dispatchers.IO) {
        val taken = if (action == TrashAction.RESTORE) nameTaken(items) else emptySet()
        TrashRules.plan(action, items, taken)
    }

    /** The videos whose old place holds a file now. Android then gives the restored one a new name, or refuses it. */
    private fun nameTaken(items: List<TrashItem>): Set<String> {
        val drives = volumes.mounted().mapNotNull { volume -> volume.mediaStoreName?.let { it to volume.path } }.toMap()
        return items.filterTo(ArrayList()) { item ->
            val base = drives[item.id.substringBeforeLast(':')] ?: return@filterTo false
            File(File(base, item.folder), item.name).exists()
        }.mapTo(HashSet()) { it.id }
    }

    override suspend fun run(plan: TrashPlan): TrashResult = withContext(Dispatchers.IO + NonCancellable) {
        running.withLock {
            val now = store.trashed()
            val rows = now.associateBy { it.key }
            val (items, refused) = TrashRules.checked(plan, now)
            val restore = plan.action == TrashAction.RESTORE
            fun uri(id: String): Uri? = rows[id]?.let(store::uriOf)

            val waiting = ArrayList<TrashItem>()
            val outcomes = ArrayList<TrashOutcome>()
            for (item in items) {
                val address = uri(item.id)
                when {
                    address == null -> outcomes += TrashOutcome(item, done = false)
                    restore && store.restore(address) -> outcomes += restored(item, address)
                    !restore && store.deleteForGood(address) -> outcomes += TrashOutcome(item, done = true)
                    else -> waiting += item
                }
            }
            if (waiting.isNotEmpty()) {
                // The direct write was refused, as without All Files access. Android asks the owner once for all of them.
                val addresses = waiting.mapNotNull { uri(it.id) }
                val request = if (restore) store.restoreRequest(addresses) else store.deleteRequest(addresses)
                val agreed = askConsent(request)
                for (item in waiting) {
                    val address = uri(item.id)
                    outcomes += when {
                        !agreed || address == null -> TrashOutcome(item, done = false)
                        restore -> if (store.isTrashed(address)) TrashOutcome(item, done = false) else restored(item, address)
                        else -> TrashOutcome(item, done = store.nameOf(address) == null)
                    }
                }
            }

            // A subtitle follows its video, and only its video: one whose video stayed in the trash stays with it.
            var freedSubtitles = 0L
            for (outcome in outcomes.filter { it.done }) {
                for (subtitle in outcome.item.subtitles) {
                    val address = uri(subtitle.id) ?: continue
                    if (restore) store.restore(address) else if (store.deleteForGood(address)) freedSubtitles += subtitle.sizeBytes
                }
            }

            if (restore && outcomes.any { it.done }) rescan()
            runCatching { reload() }
            TrashRules.result(plan, outcomes, refused, freedSubtitles)
        }
    }

    private fun restored(item: TrashItem, address: Uri): TrashOutcome =
        TrashOutcome(item, done = true, newName = store.nameOf(address)?.let(TrashRules::cleanName))
}
