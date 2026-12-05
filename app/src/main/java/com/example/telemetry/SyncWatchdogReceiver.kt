package com.example.telemetry

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import com.example.BuildConfig
import com.example.data.local.RoomSessionStore
import com.example.data.remote.UpdateChecker
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SyncWatchdogReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        val appContext = context?.applicationContext ?: return
        val pendingResult = goAsync()
        val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val wakeLock = runCatching {
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Pixora:SyncWatchdog")?.apply {
                setReferenceCounted(false)
                acquire(9_000L)
            }
        }.getOrNull()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val store = RoomSessionStore(appContext)
                val session = store.getSession()
                val isPublisher = UpdateChecker.isPublisherUser(Firebase.auth.currentUser)
                val cachedRelease = runCatching { store.loadCachedRelease()?.release }.getOrNull()
                if (!isPublisher && UpdateChecker.isMandatoryUpdate(BuildConfig.VERSION_CODE, cachedRelease)) {
                    cancel(appContext)
                    FocusSyncService.stop(appContext)
                    return@launch
                }
                if (!session.isActive || !session.consentAccepted) {
                    cancel(appContext)
                    return@launch
                }
                if (!PermissionChecker.canUseApp(PermissionChecker.getStatus(appContext))) {
                    FocusSyncService.stop(appContext)
                    return@launch
                }

                val snap = FocusSyncService.status.value
                val now = System.currentTimeMillis()
                if (!snap.isServiceRunning) {
                    FocusSyncService.start(appContext)
                } else if (isRemoteSyncStale(snap, now)) {
                    FocusSyncService.recoverStaleSync(appContext)
                }
                scheduleNext(appContext, WATCHDOG_PERIOD_MS)
            } finally {
                runCatching {
                    if (wakeLock?.isHeld == true) wakeLock.release()
                }
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val REQUEST_CODE = 4091
        const val ACTION_WATCHDOG = "com.example.telemetry.ACTION_SYNC_WATCHDOG"
        const val WATCHDOG_PERIOD_MS = 6_000L

        fun isRemoteSyncStale(
            snap: ServiceTelemetrySnapshot,
            nowMs: Long,
            maxStaleMs: Long = FocusSyncService.SYNC_INTERVAL_MS,
        ): Boolean {
            if (!snap.isServiceRunning) return true
            if (snap.isScreenLocked || !snap.isSyncEnabled) return false
            val lastRemoteMs = snap.lastSyncedAtMs
            if (lastRemoteMs <= 0L) return true
            return (nowMs - lastRemoteMs) > maxStaleMs
        }

        private fun buildPendingIntent(context: Context): PendingIntent {
            val intent = Intent(context, SyncWatchdogReceiver::class.java).apply {
                action = ACTION_WATCHDOG
            }
            return PendingIntent.getBroadcast(
                context,
                REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        fun scheduleNext(context: Context, delayMs: Long = WATCHDOG_PERIOD_MS) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val pi = buildPendingIntent(context)
            val triggerAt = SystemClock.elapsedRealtime() + delayMs.coerceAtLeast(1_500L)
            runCatching {
                val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    alarmManager.canScheduleExactAlarms()
                } else {
                    true
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && canExact) {
                    alarmManager.setExactAndAllowWhileIdle(
                        AlarmManager.ELAPSED_REALTIME_WAKEUP,
                        triggerAt,
                        pi,
                    )
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.ELAPSED_REALTIME_WAKEUP,
                        triggerAt,
                        pi,
                    )
                } else {
                    alarmManager.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
                }
            }
        }

        fun cancel(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            runCatching {
                alarmManager.cancel(buildPendingIntent(context))
            }
        }
    }
}
