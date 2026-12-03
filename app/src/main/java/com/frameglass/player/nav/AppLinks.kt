package com.frameglass.player.nav

import android.content.Context
import android.content.Intent
import com.frameglass.player.MainActivity

/**
 * Pages other parts of the app open in MainActivity by an explicit intent. The player lives in :player and cannot see
 * these screens, so it asks the Application for the intent through PlayerHost.
 */
internal object AppLinks {
    const val ACTION_SUBTITLE_KEYS = "com.frameglass.player.action.SUBTITLE_KEYS"
    const val ACTION_DELETE_FILE = "com.frameglass.player.action.DELETE_FILE"
    private const val EXTRA_FILE_ROW = "fileRowId"
    private const val EXTRA_NAME = "name"
    private const val EXTRA_PASS = "pass"

    /**
     * Known to this run of the app alone. MainActivity is the launcher activity, so any app can send it an intent,
     * and a delete intent without this value is a plain launch.
     */
    private val deletePass: String = java.util.UUID.randomUUID().toString()

    /**
     * Clear-top brings back the MainActivity below the player. When the player is its task's root, the player closes
     * itself after starting this, and saves its position as on any close.
     */
    fun subtitleKeys(context: Context): Intent = Intent(context, MainActivity::class.java)
        .setAction(ACTION_SUBTITLE_KEYS)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    /**
     * «بعد انتهاء الفيديو»: the player asks to delete the file it just finished. This only opens the app's own delete
     * confirmation for that one file; the player closes itself after starting it, as for the keys page.
     */
    fun deleteFile(context: Context, fileRowId: Long, name: String): Intent = Intent(context, MainActivity::class.java)
        .setAction(ACTION_DELETE_FILE)
        .putExtra(EXTRA_FILE_ROW, fileRowId)
        .putExtra(EXTRA_NAME, name)
        .putExtra(EXTRA_PASS, deletePass)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    /** The file a delete intent names, or null for any other intent. */
    fun deleteOf(intent: Intent?): DeleteLink? {
        if (intent?.action != ACTION_DELETE_FILE) return null
        if (intent.getStringExtra(EXTRA_PASS) != deletePass) return null
        val id = intent.getLongExtra(EXTRA_FILE_ROW, -1L).takeIf { it >= 0 } ?: return null
        return DeleteLink(id, intent.getStringExtra(EXTRA_NAME).orEmpty())
    }

    /** Never over onboarding or the first-run tour, and never a second copy of the page already on top. */
    fun shouldOpen(stack: List<Route>, route: Route): Boolean {
        val top = stack.lastOrNull()
        return top != Route.Onboarding && top != Route.Tour(setup = true) && top != route
    }

    /** The page an intent action asks for, or null for a plain launch. */
    fun routeOf(action: String?): Route? = when (action) {
        ACTION_SUBTITLE_KEYS -> Route.Settings(SettingsTopic.ONLINE)
        else -> null
    }
}

/** One library file the player offered for delete, with a name for the confirmation. */
internal data class DeleteLink(val fileRowId: Long, val name: String)
