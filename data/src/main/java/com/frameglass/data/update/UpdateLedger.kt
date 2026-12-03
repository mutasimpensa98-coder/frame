package com.frameglass.data.update

import com.frameglass.data.api.CheckResult
import com.frameglass.net.AppRelease
import java.io.File
import java.io.IOException
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** A release as the ledger keeps it, so Settings › About can show it with no network. */
@Serializable
internal data class StoredRelease(
    val code: Int,
    val tag: String,
    val apkUrl: String? = null,
    val apkBytes: Long = 0,
    val publishedAt: String? = null,
    val notes: String = "",
) {
    fun toRelease() = AppRelease(code, tag, apkUrl, apkBytes, publishedAt, notes)

    companion object {
        fun of(r: AppRelease) = StoredRelease(r.versionCode, r.tag, r.apkUrl, r.apkBytes, r.publishedAt, r.notes)
    }
}

/**
 * What the update check remembers between starts. It is state, not a setting: it lives in no-backup storage and
 * never enters a backup. [checkedAt] is the last attempt, shown on About; [dueFrom] is the last attempt that reached
 * GitHub, which the once-a-day rule counts from, so a start with no connection tries again on the next one.
 */
@Serializable
internal data class UpdateLedger(
    val checkedAt: Long? = null,
    val dueFrom: Long? = null,
    val result: String = CheckResult.NEVER.name,
    val latest: StoredRelease? = null,
    val installed: StoredRelease? = null,
    val skipped: Int? = null,
    val prompted: Int? = null,
) {
    val lastResult: CheckResult get() = CheckResult.entries.firstOrNull { it.name == result } ?: CheckResult.NEVER
}

internal object LedgerCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    fun encode(ledger: UpdateLedger): String = json.encodeToString(UpdateLedger.serializer(), ledger)

    /** A missing or damaged file is a fresh ledger: the next start simply checks again. */
    fun decode(text: String?): UpdateLedger = try {
        if (text.isNullOrBlank()) UpdateLedger() else json.decodeFromString(UpdateLedger.serializer(), text)
    } catch (_: SerializationException) {
        UpdateLedger()
    } catch (_: IllegalArgumentException) {
        UpdateLedger()
    }
}

/** The ledger on disk, written whole through a temporary file so a power cut leaves the old one. */
internal class LedgerFile(private val file: File) {
    fun read(): UpdateLedger = LedgerCodec.decode(if (file.isFile) runCatching { file.readText() }.getOrNull() else null)

    fun write(ledger: UpdateLedger) {
        try {
            file.parentFile?.mkdirs()
            val temp = File(file.path + ".tmp")
            temp.writeText(LedgerCodec.encode(ledger))
            if (!temp.renameTo(file)) {
                file.delete()
                temp.renameTo(file)
            }
        } catch (_: IOException) {
            // Only the memory of the last check is lost: the next start checks again.
        }
    }
}
