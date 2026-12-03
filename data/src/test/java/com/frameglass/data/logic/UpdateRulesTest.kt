package com.frameglass.data.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateRulesTest {
    private val day = UpdateRules.CHECK_EVERY_MS
    private val key = "ab".repeat(32)
    private val other = "cd".repeat(32)
    private val frame = InstalledApp(UpdateRules.FRAME_PACKAGE, 122, setOf(key))
    private val good = ApkFacts(UpdateRules.FRAME_PACKAGE, 130, setOf(key))

    @Test
    fun onlyAHigherCodeIsNewer() {
        assertTrue(UpdateRules.isNewer(123, 122))
        assertFalse(UpdateRules.isNewer(122, 122))
        assertFalse(UpdateRules.isNewer(100, 122))
    }

    @Test
    fun theAutomaticCheckRunsAtMostOnceADay() {
        val now = 1_800_000_000_000L
        assertTrue(UpdateRules.isDue(true, null, now))
        assertFalse(UpdateRules.isDue(true, now - day + 1, now))
        assertTrue(UpdateRules.isDue(true, now - day, now))
        assertFalse(UpdateRules.isDue(false, null, now))
        assertFalse(UpdateRules.isDue(false, now - 10 * day, now))
    }

    @Test
    fun aClockMovedBackDoesNotStopTheCheck() {
        val now = 1_800_000_000_000L
        assertTrue(UpdateRules.isDue(true, now + day, now))
    }

    @Test
    fun theNoticeShowsOncePerVersion() {
        assertTrue(UpdateRules.shouldPrompt(130, 122, skippedCode = null, promptedCode = null))
        assertFalse(UpdateRules.shouldPrompt(130, 122, skippedCode = null, promptedCode = 130))
        assertTrue(UpdateRules.shouldPrompt(131, 122, skippedCode = null, promptedCode = 130))
        assertFalse(UpdateRules.shouldPrompt(null, 122, null, null))
        assertFalse(UpdateRules.shouldPrompt(122, 122, null, null))
    }

    @Test
    fun aSkippedVersionAsksNoMoreButTheNextOneDoes() {
        assertFalse(UpdateRules.shouldPrompt(130, 122, skippedCode = 130, promptedCode = null))
        assertTrue(UpdateRules.shouldPrompt(131, 122, skippedCode = 130, promptedCode = 130))
    }

    @Test
    fun aGoodApkPasses() {
        assertEquals(ApkVerdict.OK, UpdateRules.verify(good, frame, expectedBytes = 7, actualBytes = 7))
        assertEquals(ApkVerdict.OK, UpdateRules.verify(good, frame, expectedBytes = 0, actualBytes = 7))
        val upper = good.copy(signers = setOf(key.uppercase()))
        assertEquals(ApkVerdict.OK, UpdateRules.verify(upper, frame, 0, 7))
    }

    @Test
    fun everyFailedCheckRefusesTheFile() {
        assertEquals(ApkVerdict.INCOMPLETE, UpdateRules.verify(good, frame, expectedBytes = 8, actualBytes = 7))
        assertEquals(ApkVerdict.UNREADABLE, UpdateRules.verify(null, frame, 0, 7))
        assertEquals(ApkVerdict.UNREADABLE, UpdateRules.verify(good.copy(packageName = null), frame, 0, 7))
        assertEquals(ApkVerdict.OTHER_APP, UpdateRules.verify(good.copy(packageName = "com.example.other"), frame, 0, 7))
        assertEquals(ApkVerdict.OTHER_APP, UpdateRules.verify(good.copy(packageName = "com.frameglass.player.qa"), frame, 0, 7))
        assertEquals(ApkVerdict.NOT_NEWER, UpdateRules.verify(good.copy(versionCode = 122), frame, 0, 7))
        assertEquals(ApkVerdict.NOT_NEWER, UpdateRules.verify(good.copy(versionCode = 90), frame, 0, 7))
        assertEquals(ApkVerdict.OTHER_SIGNER, UpdateRules.verify(good.copy(signers = setOf(other)), frame, 0, 7))
        assertEquals(ApkVerdict.OTHER_SIGNER, UpdateRules.verify(good.copy(signers = emptySet()), frame, 0, 7))
        assertEquals(ApkVerdict.OTHER_SIGNER, UpdateRules.verify(good.copy(signers = setOf(key, other)), frame, 0, 7))
    }

    @Test
    fun anInstalledAppWithNoReadableSignerUpdatesNothing() {
        assertEquals(ApkVerdict.OTHER_SIGNER, UpdateRules.verify(good, frame.copy(signers = emptySet()), 0, 7))
    }

    @Test
    fun theTestBuildNeverUpdatesItself() {
        val qa = frame.copy(packageName = "com.frameglass.player.qa")
        assertEquals(ApkVerdict.OTHER_APP, UpdateRules.verify(good.copy(packageName = qa.packageName), qa, 0, 7))
    }

    @Test
    fun cleaningKeepsOnlyTheApkOnOffer() {
        val names = listOf("Frame-122.apk", "Frame-130.apk", "Frame-131.apk.part", "Frame-129.apk")
        assertEquals(listOf("Frame-122.apk", "Frame-131.apk.part", "Frame-129.apk"), UpdateRules.stale(names, 130))
        assertEquals(names, UpdateRules.stale(names, null))
    }

    @Test
    fun theNameAndDateOfARelease() {
        assertEquals("1.0.130", UpdateRules.versionName("v1.0.130", 130))
        assertEquals("130", UpdateRules.versionName("latest", 130))
        assertEquals(1_796_120_100_000L, UpdateRules.publishedAt("2026-12-01T10:15:00Z"))
        assertNull(UpdateRules.publishedAt("yesterday"))
        assertNull(UpdateRules.publishedAt(null))
    }

    @Test
    fun aDigestIsWrittenAsLowerHex() {
        assertEquals("00ff10", UpdateRules.hex(byteArrayOf(0, -1, 16)))
    }
}
