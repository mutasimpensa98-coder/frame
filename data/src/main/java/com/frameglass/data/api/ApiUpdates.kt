package com.frameglass.data.api

import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/*
 * Updates (owner request of 2026-11-29): «التحديث التلقائي بإذن المستخدم فور توفر تحديث جديد، وقسم في الإعدادات
 * (حول) ليعرف المستخدم التحديثات أو توفرها». Frame reads its own releases on GitHub, at most once a day when the app
 * opens and whenever the owner taps "Check now". Nothing downloads or installs until the owner taps "Update". The APK
 * is then checked before Android is asked to install it: it must be Frame, newer than the installed build and signed
 * with the same key, so it goes over the installed app and keeps its data.
 *
 * It reaches the screens through [FrameServices.updates], as in ApiExtras.kt, so FrameServices and its fakes stay as
 * they are.
 */

/** A version of Frame published on GitHub. */
data class UpdateRelease(
    val versionCode: Int,
    /** "1.0.130", for display. */
    val versionName: String,
    /** When it was published, or null when GitHub did not say. */
    val publishedAtMs: Long?,
    /** The size of its APK, or 0 when unknown. */
    val sizeBytes: Long,
    /** The release notes in Markdown, often in Arabic. */
    val notes: String,
    /** False for a release with no APK: it can be read about, not installed. */
    val installable: Boolean,
)

/** How the last check ended. */
enum class CheckResult { NEVER, UP_TO_DATE, AVAILABLE, OFFLINE, RATE_LIMITED, FAILED }

/** Why an update stopped. Every one leaves the installed app as it was. */
enum class UpdateError {
    /** The download failed or was cut. */
    DOWNLOAD,

    /** The release has no APK. */
    NO_APK,

    /** The file is not an APK Android can read. */
    NOT_AN_APK,

    /** The file is another app. */
    OTHER_APP,

    /** The file is not newer than the installed build. */
    NOT_NEWER,

    /** The file is signed with another key, so Android could only install it over a removed app. */
    OTHER_SIGNER,

    /** The file is not the size GitHub reported. */
    INCOMPLETE,

    /** Android refused or cancelled the install. */
    INSTALL,
}

/** Where an update stands. */
sealed interface UpdateStep {
    data object Idle : UpdateStep
    data object Checking : UpdateStep

    /** [total] is 0 when the size is unknown. */
    data class Downloading(val bytes: Long, val total: Long) : UpdateStep
    data object Verifying : UpdateStep

    /** Android's install screen is up, or the install runs. The app closes when it is done. */
    data object Installing : UpdateStep

    /** "Install unknown apps" is off for Frame. AppUpdates.permissionIntent opens its switch. */
    data object NeedsPermission : UpdateStep
    data class Failed(val error: UpdateError) : UpdateStep
}

data class UpdateState(
    /** False on a build that cannot update itself, such as the test build. The About section then hides. */
    val supported: Boolean = false,
    val installedCode: Int = 0,
    val installedName: String = "",
    val lastCheckAt: Long? = null,
    val lastResult: CheckResult = CheckResult.NEVER,
    /** The newest release when it is newer than the installed build, or null. */
    val available: UpdateRelease? = null,
    /** The release of the installed build, for its notes, once read. */
    val installedRelease: UpdateRelease? = null,
    /** The version the owner chose to skip. A newer one is offered again. */
    val skippedCode: Int? = null,
    val step: UpdateStep = UpdateStep.Idle,
    /**
     * Set once per new version: the notice that it is out. It clears when the owner answers it with
     * AppUpdates.later, skip or update, and the same version does not ask again.
     */
    val prompt: UpdateRelease? = null,
) {
    /** The available version is the one the owner skipped. */
    val skipped: Boolean get() = available != null && available.versionCode == skippedCode

    /** The mark on Settings › About: a newer version the owner did not skip. */
    val badge: Boolean get() = available != null && !skipped

    /**
     * A check or a download is under way. Installing is not counted: Android's screen may have been left without an
     * answer, and "Update" then asks again.
     */
    val busy: Boolean
        get() = step is UpdateStep.Checking || step is UpdateStep.Downloading || step is UpdateStep.Verifying
}

interface AppUpdates {
    val state: StateFlow<UpdateState>

    /** Called each time the app opens. Checks when the automatic check is on and the last one is a day old. */
    fun checkIfDue()

    /** "Check now": checks at once, whatever the automatic switch says. */
    fun checkNow()

    /**
     * "Update": downloads the available version, checks it and asks Android to install it. Asks for "Install unknown
     * apps" first when it is off. Answers the notice too.
     */
    fun update()

    /** Stops a download. Nothing of it stays. */
    fun cancel()

    /** "Later": closes the notice. The version stays offered on Settings › About. */
    fun later()

    /** "Skip this version": no notice and no mark for it. A newer version is offered again. */
    fun skip()

    /** Clears a failure once its message was read. */
    fun dismissError()

    /** Frame's own "Install unknown apps" screen in the system settings. */
    fun permissionIntent(): Intent

    /** The owner came back to the app: an update waiting for the permission goes on once it is given. */
    fun onReturned()

    /**
     * Android's own install screen, waiting for a screen of the app to open it, which can start an activity where a
     * background receiver may not. Call [installPromptShown] once it is started.
     */
    val installPrompt: StateFlow<Intent?>

    fun installPromptShown()

    /** For a build without updates, and for fakes. */
    object None : AppUpdates {
        private val idle = MutableStateFlow(UpdateState())
        override val state: StateFlow<UpdateState> = idle.asStateFlow()
        override fun checkIfDue() = Unit
        override fun checkNow() = Unit
        override fun update() = Unit
        override fun cancel() = Unit
        override fun later() = Unit
        override fun skip() = Unit
        override fun dismissError() = Unit
        override fun permissionIntent(): Intent = Intent()
        override fun onReturned() = Unit
        override val installPrompt: StateFlow<Intent?> = MutableStateFlow<Intent?>(null).asStateFlow()
        override fun installPromptShown() = Unit
    }
}

/** Implemented by the object behind [FrameServices]. */
interface UpdatesOwner {
    val updates: AppUpdates
}

val FrameServices.updates: AppUpdates get() = (this as? UpdatesOwner)?.updates ?: AppUpdates.None
