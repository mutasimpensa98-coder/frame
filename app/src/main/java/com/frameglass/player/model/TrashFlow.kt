package com.frameglass.player.model

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.frameglass.data.api.FrameServices
import com.frameglass.data.api.TrashAction
import com.frameglass.data.api.TrashItem
import com.frameglass.data.api.TrashPlan
import com.frameglass.data.api.TrashResult
import com.frameglass.data.api.trash
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Where one restore or one delete for good stands. */
internal sealed interface TrashStage {
    data class Planning(val action: TrashAction) : TrashStage

    /** The sheet shows what would happen and waits for an answer. Nothing has been touched. */
    data class Ready(val plan: TrashPlan) : TrashStage
    data class Running(val plan: TrashPlan) : TrashStage

    /** [result] is null when the run could not even start. */
    data class Finished(val action: TrashAction, val result: TrashResult?) : TrashStage
}

internal object TrashFlowRules {
    /**
     * A delete for good always waits for the owner's answer. A restore loses nothing, so it runs at once, unless a
     * file of the same name now stands where a video would go back: Android then renames or refuses, and the owner
     * is told before, not only after.
     */
    fun asks(plan: TrashPlan): Boolean = plan.action == TrashAction.DELETE || plan.nameTakenCount > 0
}

/**
 * Restore and delete for good, from the Trash page (owner request of 2026-12-24). One at a time. It lives with the
 * app, so leaving the page cannot lose a confirmation or the final message. A delete has one way through: [ask]
 * only plans and opens the confirmation, and only [confirm] on a plan that is on screen deletes.
 */
@Stable
internal class TrashFlow(private val services: FrameServices, private val scope: CoroutineScope) {
    private val trash get() = services.media.trash

    var stage by mutableStateOf<TrashStage?>(null)
        private set

    private var onDone: (() -> Unit)? = null
    private var planning: Job? = null

    fun restore(items: List<TrashItem>, onDone: (() -> Unit)? = null) = ask(TrashAction.RESTORE, items, onDone)

    fun delete(items: List<TrashItem>, onDone: (() -> Unit)? = null) = ask(TrashAction.DELETE, items, onDone)

    private fun ask(action: TrashAction, items: List<TrashItem>, onDone: (() -> Unit)?) {
        if (items.isEmpty() || stage is TrashStage.Running) return
        this.onDone = onDone
        planning?.cancel()
        stage = TrashStage.Planning(action)
        planning = scope.launch {
            val plan = try {
                trash.plan(action, items)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                stage = TrashStage.Finished(action, null)
                return@launch
            }
            if (TrashFlowRules.asks(plan)) stage = TrashStage.Ready(plan) else run(plan)
        }
    }

    /** The one step that deletes. It does nothing unless the owner is looking at a finished plan. */
    fun confirm() {
        val ready = stage as? TrashStage.Ready ?: return
        scope.launch { run(ready.plan) }
    }

    private suspend fun run(plan: TrashPlan) {
        stage = TrashStage.Running(plan)
        val result = try {
            trash.run(plan)
        } catch (_: Exception) {
            null
        }
        stage = TrashStage.Finished(plan.action, result)
        // Picks are kept when nothing went, so the owner can try again.
        if (result != null && result.done > 0) onDone?.invoke()
        onDone = null
    }

    /** Cancel, Back, the scrim or a drag. A run cannot be called back, so it stays and ends with its message. */
    fun dismiss() {
        if (stage is TrashStage.Running) return
        planning?.cancel()
        onDone = null
        stage = null
    }
}
