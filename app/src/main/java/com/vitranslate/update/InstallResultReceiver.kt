package com.vitranslate.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import com.vitranslate.ViTranslateApp

/** Hears back from PackageInstaller: asks the user to confirm, or reports a failure. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val version = intent.getStringExtra(EXTRA_VERSION).orEmpty()
        val updates = (context.applicationContext as ViTranslateApp).container.updates
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_INTENT)
                } ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                updates.onAwaitingConfirmation(version)
                // Opens directly when the app is on screen; otherwise the notification does it.
                runCatching { context.startActivity(confirm) }
                UpdateNotifications.readyToInstall(
                    context, version,
                    PendingIntent.getActivity(context, 0, confirm, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
                )
            }
            PackageInstaller.STATUS_SUCCESS -> updates.onInstalled()
            else -> {
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                val reason = when (status) {
                    PackageInstaller.STATUS_FAILURE_ABORTED -> "Update cancelled"
                    PackageInstaller.STATUS_FAILURE_CONFLICT,
                    PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                        "This update is signed with a different key; uninstall this copy once and install the release APK"
                    PackageInstaller.STATUS_FAILURE_STORAGE -> "Not enough storage for the update"
                    else -> message ?: "Update failed"
                }
                updates.onFailed(reason)
                if (status != PackageInstaller.STATUS_FAILURE_ABORTED) UpdateNotifications.failed(context, reason)
            }
        }
    }

    companion object {
        const val ACTION = "com.vitranslate.INSTALL_RESULT"
        const val EXTRA_VERSION = "version"
    }
}
