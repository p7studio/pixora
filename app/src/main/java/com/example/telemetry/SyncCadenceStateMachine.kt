package com.example.telemetry

import com.example.crypto.LiveTelemetryPayload
import com.example.crypto.RecentAppUsage

/**
 * Deterministic state machine governing 6-second telemetry cadence, screen-off pause (without
 * exiting the room), automatic sync resume on phone unlock, battery/24h screentime stats,
 * and ordered recent-app duration logs.
 */
class SyncCadenceStateMachine(
    initialHistory: List<RecentAppUsage> = emptyList(),
) {
    var isRoomActive: Boolean = true
        private set
    var isScreenLocked: Boolean = false
        private set
    var isInCall: Boolean = false
        private set
    var callStartedAtMs: Long = 0L
        private set
    var isSyncEnabled: Boolean = true
        private set

    var currentPackage: String = ""
        private set
    var currentAppLabel: String = ""
        private set
    var appOpenedAtMs: Long = 0L
        private set

    var batteryPercent: Int = -1
        private set
    var isCharging: Boolean = false
        private set
    var screenTime24hMs: Long = 0L
        private set

    private var lastSampledAtMs: Long = 0L
    private var hasAuthoritative24hSnapshot: Boolean = false
    private val usageByPackage = LinkedHashMap<String, RecentAppUsage>()
    private var apps24hList: List<RecentAppUsage> = emptyList()

    init {
        initialHistory
            .filterNot { UsageTelemetryTracker.isExcludedSystemJunkPackage(it.packageName) }
            .sortedByDescending { it.lastUsedAtMs }
            .take(MAX_TRACKED_PACKAGES)
            .forEach { entry ->
                if (entry.packageName.isNotBlank()) {
                    usageByPackage[entry.packageName] = entry.copy(
                        totalDurationMs = entry.totalDurationMs.coerceAtLeast(0L),
                        lastUsedAtMs = entry.lastUsedAtMs.coerceAtLeast(0L),
                        sessionCount = entry.sessionCount.coerceAtLeast(1),
                    )
                }
            }
        screenTime24hMs = usageByPackage.values.sumOf { it.totalDurationMs.coerceAtLeast(0L) }
    }

    fun shouldRunPeriodicLoop(): Boolean {
        return isRoomActive && !isScreenLocked && isSyncEnabled
    }

    fun updateCallState(inCall: Boolean, nowMs: Long = System.currentTimeMillis()): Boolean {
        val changed = this.isInCall != inCall
        if (inCall) {
            if (!this.isInCall) {
                callStartedAtMs = nowMs
            }
        } else {
            callStartedAtMs = 0L
        }
        this.isInCall = inCall
        return changed
    }

    fun updateDeviceStats(
        batteryPercent: Int,
        isCharging: Boolean,
        snapshot24h: ScreenTime24hSnapshot? = null,
        isInCall: Boolean = this.isInCall,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        this.batteryPercent = batteryPercent
        this.isCharging = isCharging
        updateCallState(isInCall, nowMs)
        if (snapshot24h != null) {
            this.hasAuthoritative24hSnapshot = true
            this.screenTime24hMs = snapshot24h.totalScreenTimeMs
            this.apps24hList = snapshot24h.recentApps
                .filter { it.totalDurationMs > 0L || it.packageName.isNotBlank() }
                .sortedByDescending { it.totalDurationMs }
        }
    }

    /**
     * Records a foreground app observation. Returns true if the foreground app switched
     * (meaning an immediate telemetry write should occur outside the 6-second cadence).
     */
    fun onForegroundAppSample(
        packageName: String,
        appLabel: String,
        eventOpenedAtMs: Long,
        nowMs: Long,
        hasUsagePermission: Boolean,
    ): Boolean {
        if (!hasUsagePermission || isScreenLocked || !isSyncEnabled) {
            return false
        }
        if (packageName.isBlank() || UsageTelemetryTracker.isExcludedSystemJunkPackage(packageName)) {
            return false
        }

        val elapsedSinceLastSample = if (lastSampledAtMs in 1 until nowMs) {
            (nowMs - lastSampledAtMs).coerceAtMost(60_000L)
        } else {
            0L
        }

        if (currentPackage.isNotBlank() && elapsedSinceLastSample > 0L) {
            val prev = usageByPackage[currentPackage]
            if (prev != null) {
                usageByPackage[currentPackage] = prev.copy(
                    totalDurationMs = prev.totalDurationMs + elapsedSinceLastSample,
                    lastUsedAtMs = nowMs,
                )
            }
            if (!hasAuthoritative24hSnapshot) {
                screenTime24hMs += elapsedSinceLastSample
            }
        }

        val switched = currentPackage != packageName
        if (switched) {
            currentPackage = packageName
            currentAppLabel = appLabel.ifBlank { packageName }
            appOpenedAtMs = if (eventOpenedAtMs > 0L) minOf(eventOpenedAtMs, nowMs) else nowMs
            val existing = usageByPackage[packageName]
            usageByPackage[packageName] = if (existing == null) {
                RecentAppUsage(
                    packageName = packageName,
                    appLabel = currentAppLabel,
                    totalDurationMs = 0L,
                    lastUsedAtMs = nowMs,
                    sessionCount = 1,
                )
            } else {
                existing.copy(
                    appLabel = currentAppLabel,
                    lastUsedAtMs = nowMs,
                    sessionCount = existing.sessionCount + 1,
                )
            }
            pruneUsageMapIfNeeded()
        } else {
            if (appOpenedAtMs > nowMs) {
                appOpenedAtMs = nowMs
            }
            val existing = usageByPackage[packageName]
            if (existing != null) {
                usageByPackage[packageName] = existing.copy(
                    appLabel = appLabel.ifBlank { existing.appLabel },
                    lastUsedAtMs = nowMs,
                )
            }
        }

        lastSampledAtMs = nowMs
        return switched
    }

    private fun pruneUsageMapIfNeeded() {
        if (usageByPackage.size <= MAX_TRACKED_PACKAGES) return
        val keep = usageByPackage.values
            .sortedByDescending { it.lastUsedAtMs }
            .take(PRUNE_TARGET_PACKAGES)
        usageByPackage.clear()
        keep.forEach { usageByPackage[it.packageName] = it }
    }

    /**
     * Screen-off pauses the 6-second loop cleanly WITHOUT exiting the room or stopping the service.
     */
    fun onScreenOff(nowMs: Long, isInCall: Boolean = this.isInCall): LiveTelemetryPayload {
        if (!isScreenLocked && currentPackage.isNotBlank() && lastSampledAtMs in 1 until nowMs) {
            val elapsed = (nowMs - lastSampledAtMs).coerceAtMost(60_000L)
            val prev = usageByPackage[currentPackage]
            if (prev != null && elapsed > 0L) {
                usageByPackage[currentPackage] = prev.copy(
                    totalDurationMs = prev.totalDurationMs + elapsed,
                    lastUsedAtMs = nowMs,
                )
                if (!hasAuthoritative24hSnapshot) {
                    screenTime24hMs += elapsed
                }
            }
        }
        updateCallState(isInCall, nowMs)
        isScreenLocked = true
        lastSampledAtMs = 0L
        return buildLivePayload(nowMs, hasUsagePermission = true)
    }

    /**
     * Unlocking the phone automatically re-enables sync and resumes the 6-second loop.
     */
    fun onDeviceUnlocked(nowMs: Long, isInCall: Boolean = this.isInCall): LiveTelemetryPayload {
        updateCallState(isInCall, nowMs)
        isScreenLocked = false
        isSyncEnabled = true
        lastSampledAtMs = nowMs
        return buildLivePayload(nowMs, hasUsagePermission = true)
    }

    fun setSyncEnabled(enabled: Boolean, nowMs: Long): LiveTelemetryPayload {
        if (!enabled && isSyncEnabled && currentPackage.isNotBlank() && lastSampledAtMs in 1 until nowMs) {
            val elapsed = (nowMs - lastSampledAtMs).coerceAtMost(60_000L)
            val prev = usageByPackage[currentPackage]
            if (prev != null && elapsed > 0L) {
                usageByPackage[currentPackage] = prev.copy(
                    totalDurationMs = prev.totalDurationMs + elapsed,
                    lastUsedAtMs = nowMs,
                )
                if (!hasAuthoritative24hSnapshot) {
                    screenTime24hMs += elapsed
                }
            }
        }
        isSyncEnabled = enabled
        lastSampledAtMs = if (enabled && !isScreenLocked) nowMs else 0L
        return buildLivePayload(nowMs, hasUsagePermission = true)
    }

    fun buildLivePayload(nowMs: Long, hasUsagePermission: Boolean): LiveTelemetryPayload {
        return when {
            isScreenLocked && isInCall -> LiveTelemetryPayload(
                packageName = currentPackage,
                appLabel = currentAppLabel.ifBlank { "On Call" },
                appOpenedAtMs = if (callStartedAtMs > 0L) minOf(callStartedAtMs, nowMs) else nowMs,
                isScreenLocked = true,
                isInCall = true,
                syncPaused = !isSyncEnabled,
                hasUsagePermission = hasUsagePermission,
                batteryPercent = batteryPercent,
                isCharging = isCharging,
                screenTime24hMs = screenTime24hMs,
                updatedAtMs = nowMs,
            )
            isScreenLocked -> LiveTelemetryPayload(
                packageName = "",
                appLabel = "Screen Locked",
                appOpenedAtMs = nowMs,
                isScreenLocked = true,
                isInCall = false,
                syncPaused = !isSyncEnabled,
                hasUsagePermission = hasUsagePermission,
                batteryPercent = batteryPercent,
                isCharging = isCharging,
                screenTime24hMs = screenTime24hMs,
                updatedAtMs = nowMs,
            )
            !isSyncEnabled -> LiveTelemetryPayload(
                packageName = "",
                appLabel = "Sync Paused",
                appOpenedAtMs = nowMs,
                isScreenLocked = false,
                isInCall = isInCall,
                syncPaused = true,
                hasUsagePermission = hasUsagePermission,
                batteryPercent = batteryPercent,
                isCharging = isCharging,
                screenTime24hMs = screenTime24hMs,
                updatedAtMs = nowMs,
            )
            !hasUsagePermission -> LiveTelemetryPayload(
                packageName = "",
                appLabel = "Usage Access Needed",
                appOpenedAtMs = nowMs,
                isScreenLocked = false,
                isInCall = isInCall,
                syncPaused = false,
                hasUsagePermission = false,
                batteryPercent = batteryPercent,
                isCharging = isCharging,
                screenTime24hMs = screenTime24hMs,
                updatedAtMs = nowMs,
            )
            else -> LiveTelemetryPayload(
                packageName = currentPackage,
                appLabel = currentAppLabel.ifBlank { currentPackage },
                appOpenedAtMs = if (appOpenedAtMs > 0L) minOf(appOpenedAtMs, nowMs) else nowMs,
                isScreenLocked = false,
                isInCall = isInCall,
                syncPaused = false,
                hasUsagePermission = true,
                batteryPercent = batteryPercent,
                isCharging = isCharging,
                screenTime24hMs = screenTime24hMs,
                updatedAtMs = nowMs,
            )
        }
    }

    fun orderedRecentApps(): List<RecentAppUsage> {
        return usageByPackage.values.sortedByDescending { it.lastUsedAtMs }
    }

    fun ordered24hApps(): List<RecentAppUsage> {
        return if (apps24hList.isNotEmpty()) {
            apps24hList
        } else {
            usageByPackage.values.sortedByDescending { it.totalDurationMs }
        }
    }

    private var lastLiveFingerprint: String? = null
    private var lastUsageFingerprint: String? = null
    private var lastLivePushAtMs: Long = 0L
    private var lastUsagePushAtMs: Long = 0L
    private var lastMemberCount: Int = 0

    fun planNextPublish(
        nowMs: Long,
        hasUsagePermission: Boolean,
        memberCount: Int,
        forcePush: Boolean,
        appSwitched: Boolean,
    ): PublishPlan {
        val livePayload = buildLivePayload(nowMs, hasUsagePermission)
        val liveFingerprint = buildString {
            append(livePayload.isScreenLocked).append('|')
            append(livePayload.isInCall).append('|')
            append(livePayload.syncPaused).append('|')
            append(livePayload.hasUsagePermission).append('|')
            append(livePayload.packageName).append('|')
            append(livePayload.batteryPercent).append('|')
            append(livePayload.isCharging).append('|')
            append(livePayload.screenTime24hMs / 60_000L)
        }

        val orderedRecent = orderedRecentApps()
        val ordered24h = ordered24hApps()
        val usageFingerprint = buildString {
            append(orderedRecent.firstOrNull()?.packageName.orEmpty()).append('|')
            append(orderedRecent.firstOrNull()?.sessionCount ?: 0).append('|')
            append(orderedRecent.size).append('|')
            append(ordered24h.firstOrNull()?.packageName.orEmpty()).append('|')
            append(ordered24h.size)
        }

        val memberJoined = memberCount > lastMemberCount && memberCount >= 2
        if (forcePush || memberJoined || lastLivePushAtMs == 0L) {
            return PublishPlan(writeLive = true, writeUsage = true)
        }

        val liveHeartbeatMs = if (memberCount >= 2) LIVE_PARTNER_HEARTBEAT_MS else LIVE_SOLO_HEARTBEAT_MS
        val usageHeartbeatMs = if (memberCount >= 2) USAGE_PARTNER_HEARTBEAT_MS else USAGE_SOLO_HEARTBEAT_MS

        val liveElapsed = when {
            nowMs >= lastLivePushAtMs -> nowMs - lastLivePushAtMs
            (lastLivePushAtMs - nowMs) > liveHeartbeatMs -> liveHeartbeatMs
            else -> 0L
        }
        val usageElapsed = when {
            lastUsagePushAtMs == 0L -> usageHeartbeatMs
            nowMs >= lastUsagePushAtMs -> nowMs - lastUsagePushAtMs
            (lastUsagePushAtMs - nowMs) > usageHeartbeatMs -> usageHeartbeatMs
            else -> 0L
        }

        val writeLive = liveFingerprint != lastLiveFingerprint ||
            liveElapsed >= liveHeartbeatMs

        val writeUsage = appSwitched ||
            usageFingerprint != lastUsageFingerprint ||
            usageElapsed >= usageHeartbeatMs

        return PublishPlan(writeLive = writeLive, writeUsage = writeUsage)
    }

    fun markPublished(
        nowMs: Long,
        hasUsagePermission: Boolean,
        memberCount: Int,
        wroteLive: Boolean,
        wroteUsage: Boolean,
    ) {
        val livePayload = buildLivePayload(nowMs, hasUsagePermission)
        lastMemberCount = memberCount
        if (wroteLive) {
            lastLiveFingerprint = buildString {
                append(livePayload.isScreenLocked).append('|')
                append(livePayload.isInCall).append('|')
                append(livePayload.syncPaused).append('|')
                append(livePayload.hasUsagePermission).append('|')
                append(livePayload.packageName).append('|')
                append(livePayload.batteryPercent).append('|')
                append(livePayload.isCharging).append('|')
                append(livePayload.screenTime24hMs / 60_000L)
            }
            lastLivePushAtMs = nowMs
        }
        if (wroteUsage) {
            val orderedRecent = orderedRecentApps()
            val ordered24h = ordered24hApps()
            lastUsageFingerprint = buildString {
                append(orderedRecent.firstOrNull()?.packageName.orEmpty()).append('|')
                append(orderedRecent.firstOrNull()?.sessionCount ?: 0).append('|')
                append(orderedRecent.size).append('|')
                append(ordered24h.firstOrNull()?.packageName.orEmpty()).append('|')
                append(ordered24h.size)
            }
            lastUsagePushAtMs = nowMs
        }
    }

    companion object {
        const val MAX_TRACKED_PACKAGES = 60
        const val PRUNE_TARGET_PACKAGES = 45
        const val LIVE_PARTNER_HEARTBEAT_MS = 6_000L
        const val LIVE_SOLO_HEARTBEAT_MS = 6_000L
        const val USAGE_PARTNER_HEARTBEAT_MS = 30_000L
        const val USAGE_SOLO_HEARTBEAT_MS = 60_000L
        const val BASE_RETRY_MS = 6_000L
        const val MAX_RETRY_MS = 24_000L

        /**
         * Returns extra backoff delay (in ms) before the next Firestore write retry.
         * [jitterUnit] in [-1.0, 1.0] spreads 1M reconnecting clients to avoid thundering herds.
         */
        fun computeRetryDelayMs(consecutiveFailures: Int, jitterUnit: Double = 0.0): Long {
            if (consecutiveFailures <= 0) return BASE_RETRY_MS
            val shift = (consecutiveFailures - 1).coerceIn(0, 4)
            val base = (BASE_RETRY_MS * (1L shl shift)).coerceAtMost(MAX_RETRY_MS)
            val clampedJitter = jitterUnit.coerceIn(-1.0, 1.0)
            val jittered = (base * (1.0 + clampedJitter * 0.2)).toLong()
            return jittered.coerceIn(BASE_RETRY_MS, MAX_RETRY_MS)
        }
    }
}

data class PublishPlan(
    val writeLive: Boolean,
    val writeUsage: Boolean,
) {
    val shouldWriteAny: Boolean get() = writeLive || writeUsage
}
