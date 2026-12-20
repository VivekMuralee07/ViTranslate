package com.vitranslate.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

object UpdateNotifications {
    private const val CHANNEL = "updates"
    private const val ID = 4201

    private fun ensureChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "App updates", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    fun readyToInstall(context: Context, version: String, tap: PendingIntent) =
        post(context, "ViTranslate $version is ready", "Tap to install the update", tap)

    fun failed(context: Context, reason: String) =
        post(context, "ViTranslate update failed", reason, null)

    private fun post(context: Context, title: String, text: String, tap: PendingIntent?) {
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            android.os.Build.VERSION.SDK_INT >= 33
        ) return
        ensureChannel(context)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .apply { tap?.let(::setContentIntent) }
            .build()
        NotificationManagerCompat.from(context).notify(ID, n)
    }
}
