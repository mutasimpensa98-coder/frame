package com.frameglass.data.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import com.frameglass.data.DataServices

/**
 * The package installer's answer to an update session. Not exported, and reached only through the explicit pending
 * intent ApkTools.install hands the installer. The install screen it may carry is not started from here: a receiver
 * may not start an activity while the app is in the background, so a screen of the app opens it.
 */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val updates = DataServices.of(context).updateManager
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val screen = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_INTENT)
            }
            updates.onConfirmNeeded(screen)
        } else {
            updates.onInstallStatus(status)
        }
    }

    internal companion object {
        const val ACTION = "com.frameglass.data.update.INSTALL_STATUS"
    }
}
