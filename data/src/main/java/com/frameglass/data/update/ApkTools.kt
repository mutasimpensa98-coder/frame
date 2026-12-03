package com.frameglass.data.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import com.frameglass.data.logic.ApkFacts
import com.frameglass.data.logic.InstalledApp
import com.frameglass.data.logic.UpdateRules
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** What the update needs from Android. An interface, so the manager is tested without a phone. */
internal interface ApkTools {
    /** The installed build, or null when Android cannot say. */
    fun installed(): InstalledApp?

    /** "1.0.122", as the build names itself. */
    fun installedName(): String

    /** What a downloaded file is, or null when Android cannot read it as an APK. */
    fun inspect(file: File): ApkFacts?

    /** "Install unknown apps" is on for Frame. */
    fun canInstall(): Boolean

    /**
     * Hands [file] to Android's package installer as an update of this app. Its answer reaches
     * [UpdateInstallReceiver]. False when the session could not be written; nothing was installed then.
     */
    fun install(file: File): Boolean
}

internal class AndroidApkTools(private val context: Context) : ApkTools {
    private val pm get() = context.packageManager

    override fun installed(): InstalledApp? = try {
        val info = packageInfo()
        InstalledApp(info.packageName, info.longVersionCode, signersOf(info))
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    override fun installedName(): String = try {
        packageInfo().versionName.orEmpty()
    } catch (_: PackageManager.NameNotFoundException) {
        ""
    }

    override fun inspect(file: File): ApkFacts? {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(file.path, PackageManager.PackageInfoFlags.of(SIGNERS.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(file.path, SIGNERS)
        } ?: return null
        return ApkFacts(info.packageName, info.longVersionCode, signersOf(info))
    }

    override fun canInstall(): Boolean = pm.canRequestPackageInstalls()

    override fun install(file: File): Boolean {
        val installer = pm.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(file.length())
            setInstallReason(PackageManager.INSTALL_REASON_USER)
        }
        var id = -1
        return try {
            // A session left by an earlier try holds a whole copy of the APK until Android clears it.
            installer.mySessions.forEach { abandon(installer, it.sessionId) }
            id = installer.createSession(params)
            installer.openSession(id).use { session ->
                file.inputStream().use { input ->
                    session.openWrite(SESSION_ENTRY, 0, file.length()).use { output ->
                        input.copyTo(output)
                        session.fsync(output)
                    }
                }
                // Explicit, to a receiver that is not exported, so only the installer's answer arrives. Mutable,
                // because the installer adds the status and its own screen to it.
                val answer = Intent(context, UpdateInstallReceiver::class.java)
                    .setAction(UpdateInstallReceiver.ACTION)
                    .setPackage(context.packageName)
                val pending = PendingIntent.getBroadcast(
                    context,
                    id,
                    answer,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
                )
                session.commit(pending.intentSender)
            }
            true
        } catch (_: IOException) {
            abandon(installer, id)
            false
        } catch (_: SecurityException) {
            abandon(installer, id)
            false
        } catch (_: IllegalStateException) {
            abandon(installer, id)
            false
        }
    }

    private fun abandon(installer: PackageInstaller, id: Int) {
        if (id >= 0) runCatching { installer.abandonSession(id) }
    }

    private fun packageInfo(): PackageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(SIGNERS.toLong()))
    } else {
        @Suppress("DEPRECATION")
        pm.getPackageInfo(context.packageName, SIGNERS)
    }

    private companion object {
        const val SIGNERS = PackageManager.GET_SIGNING_CERTIFICATES
        const val SESSION_ENTRY = "frame.apk"

        /**
         * The certificates that sign the package now. With one signer that is the last of its history, which lists
         * a rotated key after the ones before it. An APK whose signers Android cannot read gives none, and fails.
         */
        fun signersOf(info: PackageInfo): Set<String> {
            val signing = info.signingInfo ?: return emptySet()
            val current = if (signing.hasMultipleSigners()) {
                signing.apkContentsSigners?.toList().orEmpty()
            } else {
                listOfNotNull(signing.signingCertificateHistory?.lastOrNull())
            }
            val sha = MessageDigest.getInstance("SHA-256")
            return current.map { UpdateRules.hex(sha.digest(it.toByteArray())) }.toSet()
        }
    }
}
