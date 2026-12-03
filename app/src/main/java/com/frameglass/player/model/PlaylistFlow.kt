package com.frameglass.player.model

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.frameglass.data.api.FrameServices
import com.frameglass.data.api.PlaylistRules
import com.frameglass.data.api.PlaylistSource
import com.frameglass.data.api.playlists
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** How an add ended, for the sheet's last message. */
internal sealed interface PlaylistOutcome {
    /** [added] videos joined the list, and [already] of those asked for were in it before. */
    data class Added(val playlistId: Long, val name: String, val added: Int, val already: Int) : PlaylistOutcome

    /** What was picked holds no video on storage, so there was nothing to add. */
    data object Nothing : PlaylistOutcome

    data object Failed : PlaylistOutcome
}

/**
 * "Add to playlist" (owner request of 2026-11-29), from the long-press menus and the selection bar alike. It lives
 * with the whole app, as a move to the private folder does, so the add finishes and says how it ended even when the
 * screen it was asked on has gone. Nothing is added until the owner picks a list or names a new one.
 */
@Stable
internal class PlaylistFlow(private val services: FrameServices, private val scope: CoroutineScope) {
    private val playlists get() = services.playlists
    private var onAdded: (() -> Unit)? = null

    /** What waits for the owner to pick a list, or null. */
    var asking by mutableStateOf<List<PlaylistSource>?>(null)
        private set

    /** An add is being written. */
    var adding by mutableStateOf(false)
        private set
    var outcome by mutableStateOf<PlaylistOutcome?>(null)
        private set

    /** Opens the sheet for [sources]. [onAdded] runs once they are in a list, as leaving selection mode does. */
    fun ask(sources: List<PlaylistSource>, onAdded: () -> Unit = {}) {
        if (adding) return
        if (sources.isEmpty()) {
            // The sheet says so instead of staying shut, and the picks stay for another try.
            asking = null
            outcome = PlaylistOutcome.Nothing
            return
        }
        outcome = null
        this.onAdded = onAdded
        asking = sources
    }

    /** The owner picked a list the phone already has. */
    fun addTo(id: Long, name: String) = add { id to name }

    /** The owner named a new list: it is made, then filled. A blank name makes nothing. */
    fun addToNew(name: String) {
        val clean = PlaylistRules.name(name) ?: return
        add { playlists.create(clean)?.let { it to clean } }
    }

    private fun add(target: suspend () -> Pair<Long, String>?) {
        val sources = asking ?: return
        if (adding) return
        adding = true
        scope.launch {
            val result = runCatching {
                val (id, name) = target() ?: return@runCatching PlaylistOutcome.Failed
                val done = playlists.add(id, sources)
                when {
                    done.added == 0 && done.already == 0 -> PlaylistOutcome.Nothing
                    else -> PlaylistOutcome.Added(id, name, done.added, done.already)
                }
            }.getOrDefault(PlaylistOutcome.Failed)
            adding = false
            asking = null
            outcome = result
            val then = onAdded
            onAdded = null
            if (result is PlaylistOutcome.Added) then?.invoke()
        }
    }

    /** Closes the sheet. An add already being written goes on, and its message comes when it is done. */
    fun dismiss() {
        outcome = null
        if (adding) return
        asking = null
        onAdded = null
    }
}
