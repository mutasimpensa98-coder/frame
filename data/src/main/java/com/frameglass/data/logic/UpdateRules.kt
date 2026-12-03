package com.frameglass.data.logic

import java.time.Instant
import java.time.format.DateTimeParseException

/*
 * The rules of the update check (owner request of 2026-11-29). Pure, so they are tested without a phone or a network.
 */

/** What Android reads from a downloaded APK. [signers] are the SHA-256 of its signing certificates, in hex. */
internal data class ApkFacts(val packageName: String?, val versionCode: Long, val signers: Set<String>)

/** The same facts of the app installed now. */
internal data class InstalledApp(val packageName: String, val versionCode: Long, val signers: Set<String>)

/** Whether a downloaded APK may be handed to Android. Anything but OK deletes the file. */
internal enum class ApkVerdict { OK, INCOMPLETE, UNREADABLE, OTHER_APP, NOT_NEWER, OTHER_SIGNER }

internal object UpdateRules {
    /** The only app an update may be. The test build has another id and never updates itself. */
    const val FRAME_PACKAGE = "com.frameglass.player"

    /** The automatic check runs at most once in this long. */
    const val CHECK_EVERY_MS = 24L * 60 * 60 * 1000

    private const val APK_PREFIX = "Frame-"
    private const val APK_SUFFIX = ".apk"
    private val VERSION_NAME = Regex("""\d+\.\d+\.\d+""")

    fun isNewer(versionCode: Int, installedCode: Int): Boolean = versionCode > installedCode

    /**
     * The automatic check is due: it is on, and the last check is a day old or never ran. A last check in the future
     * means the clock moved back, and it is due too, so a wrong date cannot stop checks for good.
     */
    fun isDue(autoCheck: Boolean, lastCheckAt: Long?, now: Long): Boolean {
        if (!autoCheck) return false
        if (lastCheckAt == null || lastCheckAt > now) return true
        return now - lastCheckAt >= CHECK_EVERY_MS
    }

    /**
     * The notice shows once per version: for a version newer than the installed build, that the owner did not skip,
     * and newer than the last version it was shown for.
     */
    fun shouldPrompt(availableCode: Int?, installedCode: Int, skippedCode: Int?, promptedCode: Int?): Boolean {
        if (availableCode == null || !isNewer(availableCode, installedCode)) return false
        if (availableCode == skippedCode) return false
        return promptedCode == null || availableCode > promptedCode
    }

    /**
     * The last gate before Android sees the file. [expectedBytes] is GitHub's size, or 0 when it gave none. Every
     * check fails closed: an APK whose signers cannot be read is not installed.
     */
    fun verify(apk: ApkFacts?, installed: InstalledApp, expectedBytes: Long, actualBytes: Long): ApkVerdict = when {
        expectedBytes > 0 && actualBytes != expectedBytes -> ApkVerdict.INCOMPLETE
        apk == null || apk.packageName.isNullOrEmpty() -> ApkVerdict.UNREADABLE
        apk.packageName != FRAME_PACKAGE || installed.packageName != FRAME_PACKAGE -> ApkVerdict.OTHER_APP
        apk.versionCode <= installed.versionCode -> ApkVerdict.NOT_NEWER
        apk.signers.isEmpty() || installed.signers.isEmpty() -> ApkVerdict.OTHER_SIGNER
        apk.signers.map { it.lowercase() }.toSet() != installed.signers.map { it.lowercase() }.toSet() ->
            ApkVerdict.OTHER_SIGNER
        else -> ApkVerdict.OK
    }

    /** The file one version downloads to, in the app's cache. */
    fun apkName(versionCode: Int): String = "$APK_PREFIX$versionCode$APK_SUFFIX"

    /**
     * Downloaded files to delete: anything that is not the APK of [keepCode], such as the APK of the build installed
     * now, of a version since replaced, or a part left by a download that was cut.
     */
    fun stale(names: List<String>, keepCode: Int?): List<String> {
        val keep = keepCode?.let(::apkName)
        return names.filter { it != keep }
    }

    /** "1.0.130" from the tag v1.0.130, or the code alone when the tag holds no such version. */
    fun versionName(tag: String, versionCode: Int): String = VERSION_NAME.find(tag)?.value ?: versionCode.toString()

    /** GitHub's ISO 8601 time as epoch milliseconds, or null when it is missing or unreadable. */
    fun publishedAt(iso: String?): Long? = try {
        iso?.let { Instant.parse(it).toEpochMilli() }
    } catch (_: DateTimeParseException) {
        null
    }

    /** Hex of a SHA-256 digest, for comparing signers. */
    fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
}
