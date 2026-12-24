package com.frameglass.data.scan

import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.util.Log
import com.frameglass.data.logic.TrashIndex
import com.frameglass.data.logic.TrashRow
import java.io.File
import java.util.concurrent.TimeUnit

/** Decides what the system trash can take, and sends it there. */
internal class MediaStoreTrash(private val context: Context) {
    private val resolver get() = context.contentResolver

    /** A file not here has no trash. */
    @Suppress("DEPRECATION")
    fun lookup(paths: Collection<String>): Map<String, Uri> {
        val found = ArrayList<Pair<String, Uri>>()
        for (chunk in paths.distinct().chunked(CHUNK)) {
            val marks = chunk.joinToString(",") { "?" }
            try {
                resolver.query(
                    MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL),
                    COLUMNS,
                    "${MediaStore.MediaColumns.DATA} IN ($marks)",
                    chunk.toTypedArray(),
                    null,
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val path = cursor.getString(PATH) ?: continue
                        val volume = cursor.getString(VOLUME) ?: continue
                        found += path to uriOf(volume, cursor.getLong(ID), cursor.getInt(TYPE))
                    }
                }
            } catch (e: RuntimeException) {
                Log.w(TAG, "MediaStore lookup failed: ${e.javaClass.simpleName}")
            }
        }
        return TrashIndex.byPath(found)
    }

    /** createTrashRequest accepts video URIs and refuses a video through the Files table. */
    private fun uriOf(volume: String, id: Long, type: Int): Uri =
        if (type == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO) {
            MediaStore.Video.Media.getContentUri(volume, id)
        } else {
            MediaStore.Files.getContentUri(volume, id)
        }

    /** All Files access allows this write. False sends the file to the system's own confirmation. */
    fun trash(uri: Uri): Boolean = try {
        val values = ContentValues(1).apply { put(MediaStore.MediaColumns.IS_TRASHED, 1) }
        resolver.update(uri, values, null, null) == 1
    } catch (e: SecurityException) {
        Log.w(TAG, "direct trash refused: ${e.javaClass.simpleName}")
        false
    } catch (e: IllegalArgumentException) {
        Log.w(TAG, "direct trash refused: ${e.javaClass.simpleName}")
        false
    }

    /** Null when Android will not even offer a confirmation for these items. */
    fun consentRequest(uris: List<Uri>): IntentSender? = try {
        MediaStore.createTrashRequest(resolver, uris, true).intentSender
    } catch (e: RuntimeException) {
        Log.w(TAG, "trash request refused: ${e.javaClass.simpleName}")
        null
    }

    // ---- The Trash page (owner request of 2026-12-24). ----

    /**
     * Everything in the phone's trash, drive by drive, so a drive whose trash cannot be read costs only its own
     * rows. With All Files access this includes what other apps trashed. Only MediaStore's columns are read: where
     * a phone keeps a trashed file on disk is its own business.
     */
    fun trashed(): List<TrashRow> {
        val volumes = try {
            MediaStore.getExternalVolumeNames(context)
        } catch (e: RuntimeException) {
            Log.w(TAG, "no MediaStore volumes: ${e.javaClass.simpleName}")
            return emptyList()
        }
        return volumes.flatMap(::trashedOn)
    }

    private fun trashedOn(volume: String): List<TrashRow> {
        val only = Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY) }
        val rows = ArrayList<TrashRow>()
        try {
            resolver.query(MediaStore.Files.getContentUri(volume), TRASH_COLUMNS, only, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val name = cursor.getString(T_NAME) ?: continue
                    rows += TrashRow(
                        volume = volume,
                        id = cursor.getLong(T_ID),
                        video = cursor.getInt(T_TYPE) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO,
                        displayName = name,
                        relativePath = cursor.getString(T_FOLDER).orEmpty(),
                        sizeBytes = cursor.getLong(T_SIZE),
                        // The column counts seconds. A row without it is still shown, with no day count.
                        expiresAtMs = if (cursor.isNull(T_EXPIRES)) null else TimeUnit.SECONDS.toMillis(cursor.getLong(T_EXPIRES)),
                    )
                }
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "trash of a volume not read: ${e.javaClass.simpleName}")
        }
        return rows
    }

    /** The address a trashed row is changed through: a video through the video table, as [uriOf] says. */
    fun uriOf(row: TrashRow): Uri =
        uriOf(row.volume, row.id, if (row.video) MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO else MediaStore.Files.FileColumns.MEDIA_TYPE_NONE)

    /**
     * Out of the trash, by the same direct write that sent it there. False sends it to the system's own
     * confirmation. Android may refuse when the old name is taken, and that reads as false too.
     */
    fun restore(uri: Uri): Boolean = try {
        val values = ContentValues(1).apply { put(MediaStore.MediaColumns.IS_TRASHED, 0) }
        resolver.update(uri, values, null, null) == 1
    } catch (e: RuntimeException) {
        Log.w(TAG, "direct restore refused: ${e.javaClass.simpleName}")
        false
    }

    /** The name a row has now, whether it is in the trash or out of it. Null when the row is gone. */
    fun nameOf(uri: Uri): String? = try {
        val any = Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE) }
        resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), any, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    } catch (e: RuntimeException) {
        Log.w(TAG, "name of a row not read: ${e.javaClass.simpleName}")
        null
    }

    /** Whether the row is still in the trash. A failed read counts as still there, so nothing is called done by mistake. */
    fun isTrashed(uri: Uri): Boolean = try {
        val any = Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE) }
        resolver.query(uri, arrayOf(MediaStore.MediaColumns.IS_TRASHED), any, null)?.use { cursor ->
            cursor.moveToFirst() && cursor.getInt(0) == 1
        } ?: false
    } catch (e: RuntimeException) {
        Log.w(TAG, "state of a row not read: ${e.javaClass.simpleName}")
        true
    }

    /** For good: the row and its file. False sends it to the system's own confirmation. */
    fun deleteForGood(uri: Uri): Boolean = try {
        val any = Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE) }
        resolver.delete(uri, any) == 1
    } catch (e: RuntimeException) {
        Log.w(TAG, "direct delete refused: ${e.javaClass.simpleName}")
        false
    }

    /** Android's confirmation for a restore. Null when it will not offer one for these items. */
    fun restoreRequest(uris: List<Uri>): IntentSender? = try {
        MediaStore.createTrashRequest(resolver, uris, false).intentSender
    } catch (e: RuntimeException) {
        Log.w(TAG, "restore request refused: ${e.javaClass.simpleName}")
        null
    }

    /** Android's confirmation for a delete for good. Null when it will not offer one for these items. */
    fun deleteRequest(uris: List<Uri>): IntentSender? = try {
        MediaStore.createDeleteRequest(resolver, uris).intentSender
    } catch (e: RuntimeException) {
        Log.w(TAG, "delete request refused: ${e.javaClass.simpleName}")
        null
    }

    private companion object {
        const val TAG = "FrameData"
        const val CHUNK = 200
        val TRASH_COLUMNS = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_EXPIRES,
        )
        const val T_ID = 0
        const val T_TYPE = 1
        const val T_NAME = 2
        const val T_FOLDER = 3
        const val T_SIZE = 4
        const val T_EXPIRES = 5
        val COLUMNS = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.VOLUME_NAME,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
            @Suppress("DEPRECATION") MediaStore.MediaColumns.DATA,
        )
        const val ID = 0
        const val VOLUME = 1
        const val TYPE = 2
        const val PATH = 3
    }
}

/** Phone storage as Android reports it. */
internal object DeviceStorage {
    private val root: File get() = Environment.getExternalStorageDirectory()

    fun totalBytes(): Long = runCatching { StatFs(root.path).totalBytes }.getOrDefault(0)

    fun freeBytes(): Long = runCatching { StatFs(root.path).availableBytes }.getOrDefault(0)

    fun freeBytes(folder: File): Long = runCatching { StatFs(folder.path).availableBytes }.getOrDefault(0)
}
