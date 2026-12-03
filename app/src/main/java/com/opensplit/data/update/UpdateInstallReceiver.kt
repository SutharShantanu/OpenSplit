package com.opensplit.data.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import com.opensplit.OpenSplitApp

/** Result of an [AppUpdater.install] session: shows Android's confirm prompt or reports failure. */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val updater = (context.applicationContext as? OpenSplitApp)?.container?.appUpdater ?: return
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirm != null) {
                    runCatching { context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        .onFailure { updater.onInstallConfirmationOpenFailed() }
                } else {
                    updater.onInstallConfirmationOpenFailed()
                }
            }
            // On success the app process is replaced; nothing to do.
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_FAILURE_ABORTED -> updater.onInstallFailed("Installation was cancelled")
            else -> {
                val detail = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)?.takeIf { it.isNotBlank() }
                val fallback = when (status) {
                    PackageInstaller.STATUS_FAILURE_BLOCKED ->
                        "Install blocked by Play Protect or device security"
                    PackageInstaller.STATUS_FAILURE_CONFLICT ->
                        "Install conflicts with an existing app signature (INSTALL_FAILED_UPDATE_INCOMPATIBLE)"
                    PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                        "This APK is not compatible with this device"
                    PackageInstaller.STATUS_FAILURE_STORAGE ->
                        "Not enough storage space to install this update"
                    PackageInstaller.STATUS_FAILURE_INVALID ->
                        "Downloaded APK package appears invalid"
                    else -> "Install failed (code $status)"
                }
                updater.onInstallFailed(detail ?: fallback)
            }
        }
    }
}
