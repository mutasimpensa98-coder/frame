package com.frameglass.player.model

import com.frameglass.data.api.MediaManager
import com.frameglass.data.api.PhoneTrash
import com.frameglass.data.api.TrashAction
import com.frameglass.data.api.TrashContents
import com.frameglass.data.api.TrashItem
import com.frameglass.data.api.TrashPlan
import com.frameglass.data.api.TrashResult
import com.frameglass.data.api.TrashSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeTrash : PhoneTrash {
    val ran = ArrayList<TrashPlan>()
    var planFails = false
    var runFails = false

    /** The ids whose old name is taken, as the plan of a restore reports them. */
    var taken: Set<String> = emptySet()

    /** The names a run leaves in the trash. */
    var stuck: Set<String> = emptySet()

    /** While set, run() waits here, so a test can look at the stage in between. */
    var gate: CompletableDeferred<Unit>? = null

    override val contents: Flow<TrashContents?> = flowOf(TrashContents(emptyList()))
    override fun refresh() = Unit

    override suspend fun plan(action: TrashAction, items: List<TrashItem>): TrashPlan {
        if (planFails) throw IllegalStateException("no")
        return TrashPlan(
            action = action,
            items = items,
            fileCount = items.size,
            subtitleCount = 0,
            totalBytes = items.sumOf { it.totalBytes },
            sampleNames = items.map { it.name },
            nameTakenCount = if (action == TrashAction.RESTORE) items.count { it.id in taken } else 0,
        )
    }

    override suspend fun run(plan: TrashPlan): TrashResult {
        gate?.await()
        if (runFails) throw IllegalStateException("no")
        ran += plan
        val failed = plan.items.filter { it.name in stuck }.map { it.name }
        return TrashResult(plan.action, plan.fileCount - failed.size, emptyList(), failed, 0)
    }
}

private class TrashMedia(override val trash: PhoneTrash) : MediaManager by FakeMedia(), TrashSource

class TrashFlowTest {
    private val trash = FakeTrash()
    private val flow = TrashFlow(FakeServices(TrashMedia(trash)), CoroutineScope(Dispatchers.Unconfined))
    private val a = TrashItem("v:1", "a.mkv", "Movies", 100, null)
    private val b = TrashItem("v:2", "b.mkv", "Movies", 50, null)

    private fun finished() = flow.stage as TrashStage.Finished

    @Test
    fun aDeleteOnlyPlansAndWaitsForTheAnswer() {
        flow.delete(listOf(a, b))
        val ready = flow.stage as TrashStage.Ready
        assertEquals(TrashAction.DELETE, ready.plan.action)
        assertEquals(2, ready.plan.fileCount)
        assertEquals(150, ready.plan.totalBytes)
        assertTrue(trash.ran.isEmpty())
    }

    @Test
    fun confirmDeletesTheShownPlanAndEndsWithItsResult() {
        var cleared = false
        flow.delete(listOf(a, b), onDone = { cleared = true })
        val shown = (flow.stage as TrashStage.Ready).plan
        flow.confirm()
        assertEquals(listOf(shown), trash.ran)
        assertEquals(2, finished().result?.done)
        assertEquals(TrashAction.DELETE, finished().action)
        assertTrue(cleared)
    }

    @Test
    fun aDismissedDeleteTouchesNothing() {
        var cleared = false
        flow.delete(listOf(a), onDone = { cleared = true })
        flow.dismiss()
        assertNull(flow.stage)
        flow.confirm()
        assertTrue(trash.ran.isEmpty())
        assertFalse(cleared)
    }

    @Test
    fun confirmDoesNothingWithoutAPlanOnScreen() {
        flow.confirm()
        assertNull(flow.stage)
        assertTrue(trash.ran.isEmpty())
    }

    @Test
    fun anEmptyPickOpensNothing() {
        flow.delete(emptyList())
        flow.restore(emptyList())
        assertNull(flow.stage)
    }

    @Test
    fun aRestoreRunsAtOnce() {
        var cleared = false
        flow.restore(listOf(a), onDone = { cleared = true })
        assertEquals(TrashAction.RESTORE, trash.ran.single().action)
        assertEquals(1, finished().result?.done)
        assertTrue(cleared)
    }

    @Test
    fun aRestoreOntoATakenNameAsksFirst() {
        trash.taken = setOf(b.id)
        flow.restore(listOf(a, b))
        val ready = flow.stage as TrashStage.Ready
        assertEquals(1, ready.plan.nameTakenCount)
        assertTrue(trash.ran.isEmpty())
        flow.confirm()
        assertEquals(2, finished().result?.done)
    }

    @Test
    fun whatStayedInTheTrashIsNamedAndThePicksAreKeptWhenNothingWent() {
        trash.stuck = setOf("a.mkv")
        var cleared = false
        flow.restore(listOf(a), onDone = { cleared = true })
        assertEquals(listOf("a.mkv"), finished().result?.failed)
        assertEquals(0, finished().result?.done)
        assertFalse(cleared)
    }

    @Test
    fun aRunCannotBeDismissedOrStartedTwice() {
        val gate = CompletableDeferred<Unit>()
        trash.gate = gate
        flow.restore(listOf(a))
        assertTrue(flow.stage is TrashStage.Running)
        flow.dismiss()
        assertTrue(flow.stage is TrashStage.Running)
        flow.delete(listOf(b))
        assertTrue(flow.stage is TrashStage.Running)
        gate.complete(Unit)
        assertEquals(1, trash.ran.size)
        assertEquals(1, finished().result?.done)
    }

    @Test
    fun aPlanThatFailsEndsWithAMessageAndNoRun() {
        trash.planFails = true
        flow.delete(listOf(a))
        assertNull(finished().result)
        assertTrue(trash.ran.isEmpty())
    }

    @Test
    fun aRunThatFailsEndsWithAMessage() {
        trash.runFails = true
        flow.restore(listOf(a))
        assertNull(finished().result)
        assertEquals(TrashAction.RESTORE, finished().action)
    }

    @Test
    fun onlyADeleteOrATakenNameAsks() {
        fun plan(action: TrashAction, taken: Int) = TrashPlan(action, listOf(a), 1, 0, 100, listOf("a.mkv"), taken)
        assertTrue(TrashFlowRules.asks(plan(TrashAction.DELETE, 0)))
        assertTrue(TrashFlowRules.asks(plan(TrashAction.RESTORE, 1)))
        assertFalse(TrashFlowRules.asks(plan(TrashAction.RESTORE, 0)))
    }
}
