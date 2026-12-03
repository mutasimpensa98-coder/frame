package com.frameglass.data.update

import android.content.pm.PackageInstaller
import com.frameglass.data.api.CheckResult
import com.frameglass.data.api.UpdateError
import com.frameglass.data.api.UpdateStep
import com.frameglass.data.logic.ApkFacts
import com.frameglass.data.logic.InstalledApp
import com.frameglass.data.logic.UpdateRules
import com.frameglass.net.AppRelease
import com.frameglass.net.NetResult
import com.frameglass.net.UpdateClient
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val KEY = "ab".repeat(32)
private val OTHER_KEY = "cd".repeat(32)
private const val PAYLOAD = "payload"

private fun release(code: Int, apk: Boolean = true) = AppRelease(
    versionCode = code,
    tag = "v1.0.$code",
    apkUrl = if (apk) "https://github.com/x/Frame.1.0.$code.apk" else null,
    apkBytes = PAYLOAD.length.toLong(),
    publishedAt = "2026-11-29T10:15:00Z",
    notes = "- **شيء** جديد",
)

private class FakeUpdates : UpdateClient {
    var latest: NetResult<AppRelease> = NetResult.Ok(release(130))
    val tags = mutableMapOf<String, NetResult<AppRelease>>()
    val latestCalls = CopyOnWriteArrayList<Unit>()
    val tagCalls = CopyOnWriteArrayList<String>()
    val downloads = CopyOnWriteArrayList<Int>()
    var downloadResult: NetResult<Unit> = NetResult.Ok(Unit)

    /** Set to hold a download open until it completes. */
    var gate: CompletableDeferred<Unit>? = null
    val started = CompletableDeferred<Unit>()

    override suspend fun latest(): NetResult<AppRelease> = latest.also { latestCalls += Unit }

    override suspend fun release(tag: String): NetResult<AppRelease> {
        tagCalls += tag
        return tags[tag] ?: NetResult.Failure(NetResult.Reason.NOT_FOUND)
    }

    override suspend fun download(release: AppRelease, target: File, progress: (Long) -> Unit): NetResult<Unit> {
        downloads += release.versionCode
        started.complete(Unit)
        gate?.await()
        if (downloadResult is NetResult.Ok) {
            target.parentFile?.mkdirs()
            target.writeText(PAYLOAD)
            progress(PAYLOAD.length.toLong())
        }
        return downloadResult
    }
}

private class FakeApks : ApkTools {
    var app: InstalledApp? = InstalledApp(UpdateRules.FRAME_PACKAGE, 122, setOf(KEY))
    var facts: (File) -> ApkFacts? = { ApkFacts(UpdateRules.FRAME_PACKAGE, 130, setOf(KEY)) }
    var allowed = true
    var installWorks = true
    val installs = CopyOnWriteArrayList<File>()

    override fun installed(): InstalledApp? = app
    override fun installedName(): String = app?.let { "1.0.${it.versionCode}" }.orEmpty()
    override fun inspect(file: File): ApkFacts? = facts(file)
    override fun canInstall(): Boolean = allowed
    override fun install(file: File): Boolean {
        installs += file
        return installWorks
    }
}

class UpdateManagerTest {
    private val root = File(System.getProperty("java.io.tmpdir"), "fg-updates-${System.nanoTime()}")
    private val dir = File(root, "cache")
    private val ledger = LedgerFile(File(root, "updates.json"))
    private val client = FakeUpdates()
    private val apks = FakeApks()
    private var now = 1_800_000_000_000L
    private var auto = true
    private val job = SupervisorJob()
    private val scope = CoroutineScope(job + Dispatchers.Default)

    private fun manager(supported: Boolean = true) = UpdateManager(
        scope = scope,
        client = { client },
        autoCheck = { auto },
        clock = { now },
        apks = apks,
        ledgerFile = ledger,
        dir = dir,
        supported = supported,
        permission = { error("not opened in a test") },
    )

    /** Waits until every piece of work the manager started has ended. */
    private fun settle() = runBlocking {
        while (job.children.any { !it.isCompleted }) job.children.toList().forEach { it.join() }
    }

    private fun UpdateManager.ready() = also { settle() }

    @After
    fun clean() {
        job.cancel()
        root.deleteRecursively()
    }

    @Test
    fun aFreshStartKnowsOnlyTheInstalledBuild() {
        val state = manager().ready().state.value
        assertTrue(state.supported)
        assertEquals(122, state.installedCode)
        assertEquals("1.0.122", state.installedName)
        assertEquals(CheckResult.NEVER, state.lastResult)
        assertNull(state.available)
        assertTrue(client.latestCalls.isEmpty())
    }

    @Test
    fun theAutomaticCheckRunsOnceADay() {
        val updates = manager().ready()
        updates.checkIfDue()
        settle()
        updates.checkIfDue()
        settle()
        assertEquals(1, client.latestCalls.size)
        now += UpdateRules.CHECK_EVERY_MS
        updates.checkIfDue()
        settle()
        assertEquals(2, client.latestCalls.size)
    }

    @Test
    fun aNewVersionIsOfferedAndAskedAboutOnce() {
        val updates = manager().ready()
        updates.checkIfDue()
        settle()
        val state = updates.state.value
        assertEquals(CheckResult.AVAILABLE, state.lastResult)
        assertEquals(now, state.lastCheckAt)
        assertEquals("1.0.130", state.available!!.versionName)
        assertTrue(state.available!!.installable)
        assertEquals(130, state.prompt!!.versionCode)
        assertTrue(state.badge)

        updates.later()
        settle()
        assertNull(updates.state.value.prompt)
        assertTrue(updates.state.value.badge)
        // A new start reads the same answer.
        assertNull(manager().ready().state.value.prompt)
    }

    @Test
    fun theSameVersionIsUpToDate() {
        client.latest = NetResult.Ok(release(122))
        val updates = manager().ready()
        updates.checkNow()
        settle()
        assertEquals(CheckResult.UP_TO_DATE, updates.state.value.lastResult)
        assertNull(updates.state.value.available)
        assertNull(updates.state.value.prompt)
    }

    @Test
    fun withTheSwitchOffOnlyCheckNowAsks() {
        auto = false
        val updates = manager().ready()
        updates.checkIfDue()
        settle()
        assertTrue(client.latestCalls.isEmpty())
        updates.checkNow()
        settle()
        assertEquals(1, client.latestCalls.size)
    }

    @Test
    fun noConnectionTriesAgainOnTheNextStart() {
        client.latest = NetResult.Failure(NetResult.Reason.NETWORK)
        val updates = manager().ready()
        updates.checkIfDue()
        settle()
        assertEquals(CheckResult.OFFLINE, updates.state.value.lastResult)
        updates.checkIfDue()
        settle()
        assertEquals(2, client.latestCalls.size)
    }

    @Test
    fun aRateLimitWaitsForTheNextDay() {
        client.latest = NetResult.Failure(NetResult.Reason.RATE_LIMIT)
        val updates = manager().ready()
        updates.checkIfDue()
        settle()
        assertEquals(CheckResult.RATE_LIMITED, updates.state.value.lastResult)
        updates.checkIfDue()
        settle()
        assertEquals(1, client.latestCalls.size)
    }

    @Test
    fun aSkippedVersionLosesItsMarkUntilANewerOne() {
        val updates = manager().ready()
        updates.checkNow()
        settle()
        updates.skip()
        settle()
        assertTrue(updates.state.value.skipped)
        assertFalse(updates.state.value.badge)
        assertNull(updates.state.value.prompt)

        client.latest = NetResult.Ok(release(131))
        updates.checkNow()
        settle()
        assertEquals(131, updates.state.value.prompt!!.versionCode)
        assertTrue(updates.state.value.badge)
    }

    @Test
    fun nothingDownloadsBeforeUpdateIsTapped() {
        val updates = manager().ready()
        updates.checkIfDue()
        settle()
        assertTrue(client.downloads.isEmpty())
        assertTrue(apks.installs.isEmpty())
    }

    @Test
    fun updateDownloadsChecksAndHandsTheFileToAndroid() {
        val updates = manager().ready()
        updates.checkNow()
        settle()
        updates.update()
        settle()
        assertEquals(listOf(130), client.downloads)
        assertEquals(File(dir, "Frame-130.apk"), apks.installs.single())
        assertEquals(UpdateStep.Installing, updates.state.value.step)
        assertNull(updates.state.value.prompt)
    }

    @Test
    fun withoutTheInstallPermissionItAsksFirstAndGoesOnAfter() {
        apks.allowed = false
        val updates = manager().ready()
        updates.checkNow()
        settle()
        updates.update()
        settle()
        assertEquals(UpdateStep.NeedsPermission, updates.state.value.step)
        assertTrue(client.downloads.isEmpty())

        updates.onReturned()
        settle()
        assertEquals(UpdateStep.NeedsPermission, updates.state.value.step)

        apks.allowed = true
        updates.onReturned()
        settle()
        assertEquals(1, apks.installs.size)
    }

    @Test
    fun anApkSignedWithAnotherKeyIsDeletedAndNeverInstalled() {
        apks.facts = { ApkFacts(UpdateRules.FRAME_PACKAGE, 130, setOf(OTHER_KEY)) }
        val updates = manager().ready()
        updates.checkNow()
        settle()
        updates.update()
        settle()
        assertEquals(UpdateStep.Failed(UpdateError.OTHER_SIGNER), updates.state.value.step)
        assertFalse(File(dir, "Frame-130.apk").exists())
        assertTrue(apks.installs.isEmpty())
    }

    @Test
    fun anotherAppAnUnreadableFileAndAnOlderBuildAreRefused() {
        val cases = listOf(
            { _: File -> ApkFacts("com.example.other", 130, setOf(KEY)) } to UpdateError.OTHER_APP,
            { _: File -> null } to UpdateError.NOT_AN_APK,
            { _: File -> ApkFacts(UpdateRules.FRAME_PACKAGE, 121, setOf(KEY)) } to UpdateError.NOT_NEWER,
        )
        val updates = manager().ready()
        updates.checkNow()
        settle()
        for ((facts, error) in cases) {
            apks.facts = facts
            updates.update()
            settle()
            assertEquals(UpdateStep.Failed(error), updates.state.value.step)
            assertFalse(File(dir, "Frame-130.apk").exists())
            updates.dismissError()
            assertEquals(UpdateStep.Idle, updates.state.value.step)
        }
        assertTrue(apks.installs.isEmpty())
    }

    @Test
    fun aFailedDownloadLeavesNothing() {
        client.downloadResult = NetResult.Failure(NetResult.Reason.NETWORK)
        val updates = manager().ready()
        updates.checkNow()
        settle()
        updates.update()
        settle()
        assertEquals(UpdateStep.Failed(UpdateError.DOWNLOAD), updates.state.value.step)
        assertFalse(File(dir, "Frame-130.apk").exists())
    }

    @Test
    fun aCancelledDownloadLeavesNothing() {
        client.gate = CompletableDeferred()
        val updates = manager().ready()
        updates.checkNow()
        settle()
        updates.update()
        runBlocking { client.started.await() }
        updates.cancel()
        settle()
        assertEquals(UpdateStep.Idle, updates.state.value.step)
        assertFalse(File(dir, "Frame-130.apk").exists())
        assertTrue(apks.installs.isEmpty())
    }

    @Test
    fun aReleaseWithNoApkCannotBeInstalled() {
        client.latest = NetResult.Ok(release(130, apk = false))
        val updates = manager().ready()
        updates.checkNow()
        settle()
        assertFalse(updates.state.value.available!!.installable)
        updates.update()
        settle()
        assertEquals(UpdateStep.Failed(UpdateError.NO_APK), updates.state.value.step)
    }

    @Test
    fun androidsAnswerMovesTheStep() {
        val updates = manager().ready()
        updates.checkNow()
        settle()
        updates.update()
        settle()
        // An Intent cannot be built off the phone, so only Android's answer without its screen is tried here.
        updates.onConfirmNeeded(null)
        assertEquals(UpdateStep.Failed(UpdateError.INSTALL), updates.state.value.step)
        assertNull(updates.installPrompt.value)

        updates.onInstallStatus(PackageInstaller.STATUS_FAILURE_ABORTED)
        assertEquals(UpdateStep.Idle, updates.state.value.step)
        updates.onInstallStatus(PackageInstaller.STATUS_FAILURE_CONFLICT)
        assertEquals(UpdateStep.Failed(UpdateError.INSTALL), updates.state.value.step)
    }

    @Test
    fun theInstalledNotesAreReadOncePerBuild() {
        client.tags["v1.0.122"] = NetResult.Ok(release(122))
        val updates = manager().ready()
        updates.checkNow()
        settle()
        assertEquals(122, updates.state.value.installedRelease!!.versionCode)
        now += UpdateRules.CHECK_EVERY_MS
        updates.checkNow()
        settle()
        assertEquals(listOf("v1.0.122"), client.tagCalls)
    }

    @Test
    fun afterTheUpdateTheOldOfferIsGone() {
        manager().ready().apply { checkNow() }
        settle()
        apks.app = apks.app!!.copy(versionCode = 130)
        val state = manager().ready().state.value
        assertNull(state.available)
        assertEquals(CheckResult.UP_TO_DATE, state.lastResult)
    }

    @Test
    fun oldDownloadsAreCleanedOnStart() {
        dir.mkdirs()
        val old = File(dir, "Frame-121.apk").apply { writeText("x") }
        val part = File(dir, "Frame-125.apk.part").apply { writeText("x") }
        manager().ready()
        assertFalse(old.exists())
        assertFalse(part.exists())
    }

    @Test
    fun theTestBuildNeverChecks() {
        val updates = manager(supported = false).ready()
        updates.checkIfDue()
        updates.checkNow()
        updates.update()
        settle()
        assertFalse(updates.state.value.supported)
        assertTrue(client.latestCalls.isEmpty())
        assertTrue(client.downloads.isEmpty())
    }

    @Test
    fun theLedgerSurvivesARoundTripAndADamagedFile() {
        val full = UpdateLedger(1, 2, CheckResult.AVAILABLE.name, StoredRelease(130, "v1.0.130", "u", 7, "t", "n"), null, 129, 130)
        assertEquals(full, LedgerCodec.decode(LedgerCodec.encode(full)))
        assertEquals(UpdateLedger(), LedgerCodec.decode("{not json"))
        assertEquals(UpdateLedger(), LedgerCodec.decode(null))
        assertEquals(CheckResult.NEVER, UpdateLedger(result = "SOMETHING_NEW").lastResult)
        assertNotNull(LedgerCodec.decode("""{"skipped":3,"later":true}""").skipped)
    }
}
