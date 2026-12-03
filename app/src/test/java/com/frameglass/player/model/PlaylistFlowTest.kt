package com.frameglass.player.model

import com.frameglass.data.api.FrameServices
import com.frameglass.data.api.LibraryRepository
import com.frameglass.data.api.MediaManager
import com.frameglass.data.api.OnlineSubtitles
import com.frameglass.data.api.PlaybackRepository
import com.frameglass.data.api.PlaylistAdded
import com.frameglass.data.api.PlaylistCard
import com.frameglass.data.api.PlaylistSource
import com.frameglass.data.api.PlaylistView
import com.frameglass.data.api.Playlists
import com.frameglass.data.api.PlaylistsOwner
import com.frameglass.data.api.PrivateVault
import com.frameglass.data.api.QueueItem
import com.frameglass.data.api.SettingsRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakePlaylists : Playlists {
    val created = ArrayList<String>()
    val added = ArrayList<Pair<Long, List<PlaylistSource>>>()
    var result = PlaylistAdded(added = 2, already = 0)
    var fails = false

    /** While set, add() waits here, so a test can look at the flow in between. */
    var gate: CompletableDeferred<Unit>? = null

    override val all: Flow<List<PlaylistCard>> = emptyFlow()
    override fun playlist(id: Long): Flow<PlaylistView?> = emptyFlow()
    override suspend fun create(name: String): Long? {
        created += name
        return 40L + created.size
    }

    override suspend fun rename(id: Long, name: String) = Unit
    override suspend fun delete(id: Long) = Unit
    override suspend fun add(id: Long, sources: List<PlaylistSource>): PlaylistAdded {
        gate?.await()
        if (fails) error("disk full")
        added += id to sources
        return result
    }

    override suspend fun remove(id: Long, itemId: Long) = Unit
    override suspend fun arrange(id: Long, itemIds: List<Long>) = Unit
    override suspend fun queue(sources: List<PlaylistSource>): List<QueueItem> = emptyList()
}

private class ServicesWithPlaylists(override val playlists: Playlists) : FrameServices, PlaylistsOwner {
    override val library: LibraryRepository get() = error("not used")
    override val playback: PlaybackRepository get() = error("not used")
    override val settings: SettingsRepository get() = error("not used")
    override val media: MediaManager get() = error("not used")
    override val vault: PrivateVault get() = error("not used")
    override val subtitles: OnlineSubtitles get() = error("not used")
}

/** "Add to playlist" with no screen: nothing is added until a list is picked, and the sheet always learns how it ended. */
class PlaylistFlowTest {
    private val playlists = FakePlaylists()
    private val flow = PlaylistFlow(ServicesWithPlaylists(playlists), CoroutineScope(Dispatchers.Unconfined))
    private val picks = listOf(PlaylistSource.Title(3), PlaylistSource.File(9))

    @Test
    fun askingOnlyOpensTheSheet() {
        flow.ask(picks)
        assertEquals(picks, flow.asking)
        assertNull(flow.outcome)
        assertTrue(playlists.added.isEmpty())
        assertTrue(playlists.created.isEmpty())
    }

    @Test
    fun aPickedListGetsThePicksAndThePicksAreLetGo() {
        var cleared = false
        flow.ask(picks) { cleared = true }
        flow.addTo(7, "Evening")
        assertEquals(listOf(7L to picks), playlists.added)
        assertEquals(PlaylistOutcome.Added(7, "Evening", added = 2, already = 0), flow.outcome)
        assertNull(flow.asking)
        assertFalse(flow.adding)
        assertTrue(cleared)
    }

    @Test
    fun aNewListIsMadeUnderItsCleanNameThenFilled() {
        flow.ask(picks)
        flow.addToNew("  Friday   night ")
        assertEquals(listOf("Friday night"), playlists.created)
        assertEquals(listOf(41L to picks), playlists.added)
        assertEquals(PlaylistOutcome.Added(41, "Friday night", added = 2, already = 0), flow.outcome)
    }

    @Test
    fun aBlankNameMakesNothing() {
        flow.ask(picks)
        flow.addToNew("   ")
        assertTrue(playlists.created.isEmpty())
        assertEquals(picks, flow.asking)
    }

    @Test
    fun videosAlreadyInTheListAreCountedApart() {
        playlists.result = PlaylistAdded(added = 1, already = 4)
        flow.ask(picks)
        flow.addTo(7, "Evening")
        assertEquals(PlaylistOutcome.Added(7, "Evening", added = 1, already = 4), flow.outcome)
    }

    @Test
    fun picksWithNothingOnStorageSaySoAndKeepTheSelection() {
        var cleared = false
        flow.ask(emptyList()) { cleared = true }
        assertEquals(PlaylistOutcome.Nothing, flow.outcome)
        assertNull(flow.asking)
        // Picks that resolve to no video, as a folder emptied meanwhile, end the same way.
        playlists.result = PlaylistAdded(0, 0)
        flow.ask(picks) { cleared = true }
        flow.addTo(7, "Evening")
        assertEquals(PlaylistOutcome.Nothing, flow.outcome)
        assertFalse(cleared)
    }

    @Test
    fun aFailedAddSaysSoAndKeepsTheSelection() {
        var cleared = false
        playlists.fails = true
        flow.ask(picks) { cleared = true }
        flow.addTo(7, "Evening")
        assertEquals(PlaylistOutcome.Failed, flow.outcome)
        assertFalse(flow.adding)
        assertFalse(cleared)
    }

    @Test
    fun closingTheSheetAddsNothing() {
        var cleared = false
        flow.ask(picks) { cleared = true }
        flow.dismiss()
        assertNull(flow.asking)
        assertNull(flow.outcome)
        // A late tap on a list that is no longer on screen adds nothing either.
        flow.addTo(7, "Evening")
        assertTrue(playlists.added.isEmpty())
        assertFalse(cleared)
    }

    @Test
    fun anAddBeingWrittenGoesOnWhenTheSheetCloses() {
        playlists.gate = CompletableDeferred()
        flow.ask(picks)
        flow.addTo(7, "Evening")
        assertTrue(flow.adding)
        // A second tap while it runs adds nothing twice, and a new ask waits its turn.
        flow.addTo(8, "Other")
        flow.ask(listOf(PlaylistSource.Title(1)))
        flow.dismiss()
        assertTrue(flow.adding)
        playlists.gate!!.complete(Unit)
        assertFalse(flow.adding)
        assertEquals(listOf(7L to picks), playlists.added)
        assertEquals(PlaylistOutcome.Added(7, "Evening", added = 2, already = 0), flow.outcome)
    }
}
