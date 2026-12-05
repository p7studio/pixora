package com.example.telemetry

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.MainActivity
import com.example.R
import com.example.data.local.RoomSessionStore
import com.example.data.remote.AppReleaseInfo
import com.example.data.remote.UpdateChecker

object UpdateNotifier {
    private const val CHANNEL_ID = "pixora_app_updates"
    private const val NOTIFICATION_ID = 4099

    fun releaseStamp(release: AppReleaseInfo): String {
        return "${release.latestVersionCode}|${release.latestVersionName}|${release.forceUpdate}|${release.databaseStopped}|${release.minSupportedVersionCode}|${release.updatedAtMs}"
    }

    @SuppressLint("MissingPermission")
    suspend fun maybeNotifyUpdate(
        context: Context,
        sessionStore: RoomSessionStore,
        release: AppReleaseInfo?,
    ) {
        if (release == null) return
        if (!UpdateChecker.isUpdateAvailable(BuildConfig.VERSION_CODE, release)) return

        val stamp = releaseStamp(release)
        val lastStamp = runCatching { sessionStore.getLastNotifiedReleaseStamp() }.getOrNull()
        if (lastStamp == stamp) return

        // App must continue working normally even when notification permission is denied.
        if (!PermissionChecker.hasNotificationPermission(context)) {
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        ensureChannel(context)

        val mandatory = UpdateChecker.isMandatoryUpdate(BuildConfig.VERSION_CODE, release)
        val title = when {
            mandatory -> "Pixora Update Required"
            release.latestVersionName.isNotBlank() -> "Pixora ${release.latestVersionName} Available"
            else -> "Pixora Update Available"
        }
        val body = UpdateChecker.effectiveUpdateMessage(release)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(if (mandatory) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(!mandatory)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            sessionStore.setLastNotifiedReleaseStamp(stamp)
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) != null) return
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.update_notification_channel_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = context.getString(R.string.update_notification_channel_desc)
            }
            nm.createNotificationChannel(channel)
        }
    }
}
