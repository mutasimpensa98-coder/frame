package com.frameglass.data.update

import android.content.Intent
import android.content.pm.PackageInstaller
import com.frameglass.data.api.AppUpdates
import com.frameglass.data.api.CheckResult
import com.frameglass.data.api.UpdateError
import com.frameglass.data.api.UpdateRelease
import com.frameglass.data.api.UpdateState
import com.frameglass.data.api.UpdateStep
import com.frameglass.data.logic.ApkVerdict
import com.frameglass.data.logic.Clock
import com.frameglass.data.logic.InstalledApp
import com.frameglass.data.logic.UpdateRules
import com.frameglass.net.AppRelease
import com.frameglass.net.NetResult
import com.frameglass.net.UpdateClient
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The UI moves in steps this large while a download runs, so the screen is not redrawn for every buffer. */
private const val PROGRESS_STEP_BYTES = 256L * 1024

/**
 * The update check and the update itself (owner request of 2026-11-29). One piece of work runs at a time: a check
 * or an update, which downloads, checks and installs. Everything it remembers is in [LedgerFile]. A failure never
 * touches the installed app.
 */
internal class UpdateManager(
    private val scope: CoroutineScope,
    client: () -> UpdateClient,
    private val autoCheck: suspend () -> Boolean,
    private val clock: Clock,
    private val apks: ApkTools,
    private val ledgerFile: LedgerFile,
    /** The app's cache folder for downloaded APKs. Nothing else is kept there. */
    private val dir: File,
    /** False on a build with another application id, which must never update itself from Frame's releases. */
    private val supported: Boolean,
    private val permission: () -> Intent,
) : AppUpdates {
    private val client by lazy(client)
    private val guard = Any()
    private val flow = MutableStateFlow(UpdateState())
    private val confirm = MutableStateFlow<Intent?>(null)

    override val state: StateFlow<UpdateState> = flow.asStateFlow()
    override val installPrompt: StateFlow<Intent?> = confirm.asStateFlow()

    // Read and written under [guard] only.
    private var ledger = UpdateLedger()
    private var installed: InstalledApp? = null
    private var installedName = ""
    private var step: UpdateStep = UpdateStep.Idle
    private var work: Job? = null

    private val installedCode: Int get() = installed?.versionCode?.toInt() ?: 0
    private val active: Boolean get() = supported && installed != null

    private val loaded = scope.async {
        val stored = ledgerFile.read()
        val app = apks.installed()
        val name = apks.installedName()
        synchronized(guard) {
            ledger = stored
            installed = app
            installedName = name
            publish()
        }
        clean()
    }

    override fun checkIfDue() {
        scope.launch {
            loaded.await()
            val auto = autoCheck()
            val due = synchronized(guard) { active && UpdateRules.isDue(auto, ledger.dueFrom, clock.now()) }
            if (due) start { check() }
        }
    }

    override fun checkNow() = start { check() }

    override fun update() {
        answerPrompt()
        start { proceed() }
    }

    override fun cancel() {
        synchronized(guard) { work }?.cancel()
    }

    override fun later() = answerPrompt()

    override fun skip() {
        scope.launch {
            loaded.await()
            synchronized(guard) {
                val code = available()?.code ?: return@launch
                save(ledger.copy(skipped = code, prompted = maxOf(code, ledger.prompted ?: 0)))
            }
        }
    }

    override fun dismissError() = synchronized(guard) {
        if (step is UpdateStep.Failed) moveTo(UpdateStep.Idle)
    }

    override fun permissionIntent(): Intent = permission()

    override fun onReturned() {
        val waiting = synchronized(guard) { step == UpdateStep.NeedsPermission }
        if (waiting && apks.canInstall()) start { proceed() }
    }

    override fun installPromptShown() {
        confirm.value = null
    }

    /** From [UpdateInstallReceiver]: Android needs the owner's yes on its own screen. */
    fun onConfirmNeeded(screen: Intent?) {
        if (screen == null) {
            synchronized(guard) { moveTo(UpdateStep.Failed(UpdateError.INSTALL)) }
        } else {
            confirm.value = screen
        }
    }

    /** From [UpdateInstallReceiver]. A success is rarely heard: Android stops the app to replace it. */
    fun onInstallStatus(status: Int) {
        confirm.value = null
        synchronized(guard) {
            when (status) {
                PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> moveTo(UpdateStep.Idle)
                else -> moveTo(UpdateStep.Failed(UpdateError.INSTALL))
            }
        }
    }

    /** Starts [block] unless other work runs. Nothing runs on a build that cannot update itself. */
    private fun start(block: suspend () -> Unit) {
        synchronized(guard) {
            // A cancelled download still cleans up after itself, so nothing starts until it has ended.
            if (work?.isCompleted == false) return
            work = scope.launch {
                loaded.await()
                if (synchronized(guard) { active }) block()
            }
        }
    }

    private suspend fun check() {
        moveToNow(UpdateStep.Checking)
        val reply = client.latest()
        val now = clock.now()
        synchronized(guard) {
            val next = when (reply) {
                is NetResult.Ok -> {
                    val newer = UpdateRules.isNewer(reply.value.versionCode, installedCode)
                    val result = if (newer) CheckResult.AVAILABLE else CheckResult.UP_TO_DATE
                    ledger.copy(checkedAt = now, dueFrom = now, result = result.name, latest = StoredRelease.of(reply.value))
                }
                is NetResult.Failure -> {
                    val result = resultOf(reply.reason)
                    // No connection reached GitHub, so the next start may try again.
                    val dueFrom = if (result == CheckResult.OFFLINE) ledger.dueFrom else now
                    ledger.copy(checkedAt = now, dueFrom = dueFrom, result = result.name)
                }
            }
            step = UpdateStep.Idle
            save(next)
        }
        if (reply is NetResult.Ok) readInstalledNotes()
        clean()
    }

    /** The notes of the installed build, read once per build. A failure leaves them for the next check. */
    private suspend fun readInstalledNotes() {
        val (code, name) = synchronized(guard) {
            if (ledger.installed?.code == installedCode || installedName.isBlank()) return
            installedCode to installedName
        }
        val reply = client.release("v$name") as? NetResult.Ok ?: return
        if (reply.value.versionCode != code) return
        synchronized(guard) { save(ledger.copy(installed = StoredRelease.of(reply.value))) }
    }

    /** Download when needed, check, then ask Android. */
    private suspend fun proceed() {
        val release = synchronized(guard) { available()?.toRelease() } ?: return
        if (release.apkUrl == null) return fail(UpdateError.NO_APK)
        if (!apks.canInstall()) return moveToNow(UpdateStep.NeedsPermission)
        val file = File(dir, UpdateRules.apkName(release.versionCode))
        if (!file.isFile && !download(release, file)) return
        // Cancel tapped as the last bytes came in: the file is whole and stays for the next try, and nothing installs.
        if (!currentCoroutineContext().isActive) return moveToNow(UpdateStep.Idle)
        moveToNow(UpdateStep.Verifying)
        val app = synchronized(guard) { installed } ?: return fail(UpdateError.INSTALL)
        val verdict = UpdateRules.verify(apks.inspect(file), app, release.apkBytes, file.length())
        if (verdict != ApkVerdict.OK) {
            file.delete()
            return fail(errorOf(verdict))
        }
        moveToNow(UpdateStep.Installing)
        if (!apks.install(file)) fail(UpdateError.INSTALL)
    }

    private suspend fun download(release: AppRelease, file: File): Boolean {
        val total = release.apkBytes
        var shown = 0L
        // The reports come on OkHttp's thread, which may still be draining bytes after the download was cancelled
        // or has ended. One that arrives then must not put "Downloading" back over what came after.
        var live = true
        moveToNow(UpdateStep.Downloading(0, total))
        val result = try {
            client.download(release, file) { bytes ->
                if (bytes - shown >= PROGRESS_STEP_BYTES || bytes == total) {
                    shown = bytes
                    synchronized(guard) { if (live) moveTo(UpdateStep.Downloading(bytes, total)) }
                }
            }
        } catch (stopped: CancellationException) {
            synchronized(guard) {
                live = false
                moveTo(UpdateStep.Idle)
            }
            file.delete()
            throw stopped
        }
        synchronized(guard) { live = false }
        if (result is NetResult.Failure) {
            file.delete()
            fail(UpdateError.DOWNLOAD)
            return false
        }
        return true
    }

    /** Every downloaded file but the APK of the version on offer, such as one for the build installed now. */
    private fun clean() {
        val keep = synchronized(guard) { available()?.code }
        val names = dir.list()?.toList().orEmpty()
        UpdateRules.stale(names, keep).forEach { File(dir, it).delete() }
    }

    private fun answerPrompt() {
        scope.launch {
            loaded.await()
            synchronized(guard) {
                val code = available()?.code ?: return@launch
                if ((ledger.prompted ?: 0) < code) save(ledger.copy(prompted = code))
            }
        }
    }

    private fun available(): StoredRelease? = ledger.latest?.takeIf { UpdateRules.isNewer(it.code, installedCode) }

    private fun fail(error: UpdateError) = moveToNow(UpdateStep.Failed(error))

    private fun moveToNow(next: UpdateStep) = synchronized(guard) { moveTo(next) }

    /** Under [guard]. */
    private fun moveTo(next: UpdateStep) {
        step = next
        publish()
    }

    /** Under [guard]. */
    private fun save(next: UpdateLedger) {
        ledger = next
        ledgerFile.write(next)
        publish()
    }

    /** Under [guard]. */
    private fun publish() {
        val code = installedCode
        val offer = available()?.let(::shown)
        val prompt = offer?.takeIf {
            step == UpdateStep.Idle && UpdateRules.shouldPrompt(it.versionCode, code, ledger.skipped, ledger.prompted)
        }
        // A result from before this build was installed says nothing about it.
        val result = if (ledger.lastResult == CheckResult.AVAILABLE && offer == null) CheckResult.UP_TO_DATE else ledger.lastResult
        flow.value = UpdateState(
            supported = active,
            installedCode = code,
            installedName = installedName,
            lastCheckAt = ledger.checkedAt,
            lastResult = result,
            available = offer,
            installedRelease = ledger.installed?.takeIf { it.code == code }?.let(::shown),
            skippedCode = ledger.skipped,
            step = step,
            prompt = prompt,
        )
    }

    private fun shown(r: StoredRelease) = UpdateRelease(
        versionCode = r.code,
        versionName = UpdateRules.versionName(r.tag, r.code),
        publishedAtMs = UpdateRules.publishedAt(r.publishedAt),
        sizeBytes = r.apkBytes,
        notes = r.notes,
        installable = r.apkUrl != null,
    )

    private fun resultOf(reason: NetResult.Reason): CheckResult = when (reason) {
        NetResult.Reason.NETWORK -> CheckResult.OFFLINE
        NetResult.Reason.RATE_LIMIT -> CheckResult.RATE_LIMITED
        else -> CheckResult.FAILED
    }

    private fun errorOf(verdict: ApkVerdict): UpdateError = when (verdict) {
        ApkVerdict.OK, ApkVerdict.INCOMPLETE -> UpdateError.INCOMPLETE
        ApkVerdict.UNREADABLE -> UpdateError.NOT_AN_APK
        ApkVerdict.OTHER_APP -> UpdateError.OTHER_APP
        ApkVerdict.NOT_NEWER -> UpdateError.NOT_NEWER
        ApkVerdict.OTHER_SIGNER -> UpdateError.OTHER_SIGNER
    }
}
