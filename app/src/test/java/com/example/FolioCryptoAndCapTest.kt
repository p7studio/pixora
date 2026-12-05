package com.example

import com.example.crypto.FolioCrypto
import com.example.crypto.LiveTelemetryPayload
import com.example.crypto.RecentAppUsage
import com.example.data.local.BookEntity
import com.example.data.local.BookStatus
import com.example.data.remote.AppReleaseInfo
import com.example.data.remote.DeveloperPopupAd
import com.example.data.remote.FocusRoomRepository
import com.example.data.remote.JoinEligibility
import com.example.data.remote.PopupAdPolicy
import com.example.data.remote.RegisteredUsernameEntry
import com.example.data.remote.UpdateCheckUiState
import com.example.data.remote.UpdateChecker
import com.example.data.remote.UserProfileRepository
import com.example.data.remote.UsernameValidator
import com.example.telemetry.FocusSyncService
import com.example.telemetry.PermissionChecker
import com.example.telemetry.RawEventType
import com.example.telemetry.RawUsageEvent
import com.example.telemetry.ServiceTelemetrySnapshot
import com.example.telemetry.SyncCadenceStateMachine
import com.example.telemetry.SyncWatchdogReceiver
import com.example.telemetry.TelemetryPermissionStatus
import com.example.telemetry.UsageTelemetryTracker
import com.example.ui.focus.canEnableLiveSync
import com.example.ui.focus.formatDuration
import com.example.ui.library.LibraryViewModel
import com.example.ui.library.UpdatesViewModel
import com.example.ui.theme.AppThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.AEADBadTagException

class FolioCryptoAndCapTest {

    @Test
    fun `AES-GCM encrypts with unique IV per write and decrypts accurately`() {
        val roomCode = "4829103847"
        val password = "obsidian-library-key"
        val original = LiveTelemetryPayload(
            packageName = "com.whatsapp",
            appLabel = "WhatsApp",
            appOpenedAtMs = 1_700_000_000_000L,
            isScreenLocked = false,
            syncPaused = false,
            hasUsagePermission = true,
            batteryPercent = 78,
            isCharging = true,
            screenTime24hMs = 11_700_000L,
            updatedAtMs = 1_700_000_018_000L,
        )

        val json = FolioCrypto.encodeLivePayload(original)
        val enc1 = FolioCrypto.encrypt(json, roomCode, password)
        val enc2 = FolioCrypto.encrypt(json, roomCode, password)

        assertNotEquals("Each write must use a fresh random IV", enc1, enc2)
        val decoded = FolioCrypto.decodeLivePayload(FolioCrypto.decrypt(enc1, roomCode, password))
        assertEquals(original, decoded)

        assertThrows(AEADBadTagException::class.java) {
            FolioCrypto.decrypt(enc1, roomCode, "wrong-password")
        }

        val lockedCallPayload = LiveTelemetryPayload(
            packageName = "com.whatsapp",
            appLabel = "WhatsApp",
            appOpenedAtMs = 1_700_000_050_000L,
            isScreenLocked = true,
            isInCall = true,
            syncPaused = false,
            hasUsagePermission = true,
            batteryPercent = 76,
            isCharging = false,
            screenTime24hMs = 11_700_000L,
            updatedAtMs = 1_700_000_060_000L,
        )
        val decodedLockedCall = FolioCrypto.decodeLivePayload(
            FolioCrypto.decrypt(
                FolioCrypto.encrypt(FolioCrypto.encodeLivePayload(lockedCallPayload), roomCode, password),
                roomCode,
                password,
            )
        )
        assertEquals(lockedCallPayload, decodedLockedCall)
        assertTrue(decodedLockedCall.isInCall)
        assertTrue(decodedLockedCall.isScreenLocked)
    }

    @Test
    fun `2-member cap blocks third user and allows re-entry for existing members`() {
        val oneMember = listOf("uid_alice")
        assertEquals(
            JoinEligibility.CanJoin(listOf("uid_alice", "uid_bob")),
            FocusRoomRepository.evaluateRoomJoinEligibility(oneMember, "uid_bob"),
        )
        assertEquals(
            JoinEligibility.AlreadyMember,
            FocusRoomRepository.evaluateRoomJoinEligibility(oneMember, "uid_alice"),
        )

        val fullRoom = listOf("uid_alice", "uid_bob")
        assertEquals(
            JoinEligibility.RoomFull,
            FocusRoomRepository.evaluateRoomJoinEligibility(fullRoom, "uid_charlie"),
        )
        assertEquals(
            JoinEligibility.AlreadyMember,
            FocusRoomRepository.evaluateRoomJoinEligibility(fullRoom, "uid_bob"),
        )
    }

    @Test
    fun `screen off pauses periodic loop without exiting and unlock auto-resumes sync`() {
        val sm = SyncCadenceStateMachine()
        assertTrue(sm.shouldRunPeriodicLoop())

        val switched1 = sm.onForegroundAppSample(
            packageName = "com.whatsapp",
            appLabel = "WhatsApp",
            eventOpenedAtMs = 1_000L,
            nowMs = 1_000L,
            hasUsagePermission = true,
        )
        assertTrue(switched1)

        val sameApp = sm.onForegroundAppSample(
            packageName = "com.whatsapp",
            appLabel = "WhatsApp",
            eventOpenedAtMs = 1_000L,
            nowMs = 7_000L,
            hasUsagePermission = true,
        )
        assertFalse(sameApp)

        val switched2 = sm.onForegroundAppSample(
            packageName = "com.instagram.android",
            appLabel = "Instagram",
            eventOpenedAtMs = 10_000L,
            nowMs = 10_000L,
            hasUsagePermission = true,
        )
        assertTrue(switched2)

        // Partner pauses sync remotely
        sm.setSyncEnabled(false, nowMs = 12_000L)
        assertFalse(sm.shouldRunPeriodicLoop())

        // Screen turns off -> periodic loop paused, room remains active
        val locked = sm.onScreenOff(nowMs = 15_000L)
        assertTrue(locked.isScreenLocked)
        assertTrue(sm.isRoomActive)
        assertFalse(sm.shouldRunPeriodicLoop())

        // Phone unlocks -> sync automatically turns back ON!
        val unlocked = sm.onDeviceUnlocked(nowMs = 25_000L)
        assertFalse(unlocked.isScreenLocked)
        assertTrue(sm.isSyncEnabled)
        assertTrue(sm.shouldRunPeriodicLoop())

        // Recent apps are stored with accumulated duration and ordered most-recent first
        val recents = sm.orderedRecentApps()
        assertEquals(listOf("com.instagram.android", "com.whatsapp"), recents.map { it.packageName })
        assertEquals(9_000L, recents.first { it.packageName == "com.whatsapp" }.totalDurationMs)
        assertEquals(2_000L, recents.first { it.packageName == "com.instagram.android" }.totalDurationMs)
    }

    @Test
    fun `usage history codec preserves reverse-chronological recentApps and separate apps24h breakdown`() {
        val entries = listOf(
            RecentAppUsage("com.whatsapp", "WhatsApp", 15_000L, 100L, 1),
            RecentAppUsage("com.instagram.android", "Instagram", 42_000L, 500L, 3),
        )
        val breakdown24h = listOf(
            RecentAppUsage("com.youtube", "YouTube", 3_600_000L, 50L, 4),
            RecentAppUsage("com.whatsapp", "WhatsApp", 900_000L, 100L, 2),
        )
        val raw = FolioCrypto.encodeUsageHistory(
            entries = entries,
            updatedAtMs = 500L,
            screenTime24hMs = 11_700_000L,
            apps24h = breakdown24h,
        )
        val enc = FolioCrypto.encrypt(raw, "1234567890", "secret123")
        val decoded = FolioCrypto.decodeUsageHistory(FolioCrypto.decrypt(enc, "1234567890", "secret123"))

        assertEquals("com.instagram.android", decoded.recentApps.first().packageName)
        assertEquals("com.whatsapp", decoded.recentApps.last().packageName)
        assertEquals(listOf("com.youtube", "com.whatsapp"), decoded.apps24h.map { it.packageName })
        assertEquals(11_700_000L, decoded.screenTime24hMs)
    }

    @Test
    fun `24h usage aggregator ignores background-only packages, clamps intervals, and orders most recent first`() {
        val windowStart = 10_000L
        val now = 100_000L
        val events = listOf(
            RawUsageEvent("com.whatsapp", 5_000L, RawEventType.FOREGROUND),
            RawUsageEvent("com.whatsapp", 30_000L, RawEventType.BACKGROUND),
            RawUsageEvent("com.instagram.android", 40_000L, RawEventType.FOREGROUND),
            RawUsageEvent("", 60_000L, RawEventType.SCREEN_OFF),
            RawUsageEvent("com.android.chrome", 80_000L, RawEventType.FOREGROUND),
            RawUsageEvent("com.android.systemui", 95_000L, RawEventType.BACKGROUND),
        )
        val snapshot = UsageTelemetryTracker.aggregate24hUsageEvents(
            events = events,
            windowStartMs = windowStart,
            nowMs = now,
            isScreenCurrentlyLocked = false,
            labelResolver = { pkg -> pkg.substringAfterLast('.') },
        )

        // WhatsApp: 10_000..30_000 = 20_000; Instagram: 40_000..60_000 = 20_000; Chrome: 80_000..100_000 = 20_000
        assertEquals(60_000L, snapshot.totalScreenTimeMs)
        assertEquals(
            listOf("com.android.chrome", "com.instagram.android", "com.whatsapp"),
            snapshot.recentApps.map { it.packageName },
        )

        // State machine keeps live orderedRecentApps separate from 24h breakdown
        val sm = SyncCadenceStateMachine()
        sm.onForegroundAppSample("com.whatsapp", "WhatsApp", 85_000L, 90_000L, hasUsagePermission = true)
        sm.updateDeviceStats(batteryPercent = 82, isCharging = false, snapshot24h = snapshot)
        assertEquals(listOf("com.whatsapp"), sm.orderedRecentApps().map { it.packageName })
        assertEquals(60_000L, sm.screenTime24hMs)
        assertEquals(3, sm.ordered24hApps().size)
    }

    @Test
    fun `secret entry detects exact 10-digit numeric codes only`() {
        assertEquals("4829103847", LibraryViewModel.extractSecretRoomCode("4829103847"))
        assertEquals("4829103847", LibraryViewModel.extractSecretRoomCode("  4829103847 "))
        assertNull(LibraryViewModel.extractSecretRoomCode("482910384"))
        assertNull(LibraryViewModel.extractSecretRoomCode("48291038471"))
        assertNull(LibraryViewModel.extractSecretRoomCode("The Secret History"))
    }

    @Test
    fun `consent and permission gate blocks live sync until all permissions and consent are granted`() {
        val missingUsage = TelemetryPermissionStatus(
            usageAccessGranted = false,
            batteryUnrestricted = true,
            notificationsGranted = true,
        )
        assertFalse(canEnableLiveSync(missingUsage, consentAccepted = true))

        val withoutNotifications = TelemetryPermissionStatus(
            usageAccessGranted = true,
            batteryUnrestricted = true,
            notificationsGranted = false,
        )
        assertTrue(withoutNotifications.requiredGranted)
        assertTrue(withoutNotifications.allGranted)
        assertFalse(canEnableLiveSync(withoutNotifications, consentAccepted = false))
        assertTrue(canEnableLiveSync(withoutNotifications, consentAccepted = true))

        val allGranted = TelemetryPermissionStatus(
            usageAccessGranted = true,
            batteryUnrestricted = true,
            notificationsGranted = true,
        )
        assertFalse(canEnableLiveSync(allGranted, consentAccepted = false))
        assertTrue(canEnableLiveSync(allGranted, consentAccepted = true))
    }

    @Test
    fun `book progress calculation and route formatting work cleanly`() {
        val book = BookEntity(
            id = 1L,
            title = "The Secret History",
            author = "Donna Tartt",
            totalPages = 400,
            currentPage = 100,
            status = BookStatus.READING.name,
        )
        assertEquals(25, book.progressPercent)
        assertEquals(0.25f, book.progressFraction, 0.001f)
        assertEquals("04m 12s", formatDuration(252_000L))
        assertEquals("focus?code=4829103847", FolioRoutes.focusRoute("4829103847"))
        assertEquals("focus", FolioRoutes.focusRoute(null))
        assertEquals(AppThemeMode.LIGHT, AppThemeMode.fromRaw("light"))
        assertEquals(AppThemeMode.DARK, AppThemeMode.fromRaw("DARK"))
        assertEquals(AppThemeMode.BRUTALIST, AppThemeMode.fromRaw("brutalist"))
        assertEquals(AppThemeMode.BRUTALIST, AppThemeMode.fromRaw("BRUTALIST"))
        assertEquals(AppThemeMode.SYSTEM, AppThemeMode.fromRaw(null))
    }

    @Test
    fun `update checker validates https download urls, version comparisons, and studio publisher email`() {
        assertTrue(UpdateChecker.isValidHttpsUrl("https://github.com/p7studio/pixora/releases/download/v7/app.apk"))
        assertTrue(UpdateChecker.isValidHttpsUrl("  https://drive.google.com/file/d/12345/view  "))
        assertFalse(UpdateChecker.isValidHttpsUrl("http://example.com/app.apk"))
        assertFalse(UpdateChecker.isValidHttpsUrl("javascript:alert(1)"))
        assertFalse(UpdateChecker.isValidHttpsUrl("file:///sdcard/app.apk"))
        assertFalse(UpdateChecker.isValidHttpsUrl("https://bad"))
        assertFalse(UpdateChecker.isValidHttpsUrl(""))

        val newerRelease = AppReleaseInfo(
            latestVersionCode = 7,
            latestVersionName = "7",
            releaseNotes = "Dark mode polish and update checker",
            downloadUrl = "https://github.com/p7studio/pixora/releases/latest",
        )
        assertTrue(UpdateChecker.isUpdateAvailable(currentVersionCode = 6, release = newerRelease))
        assertFalse(UpdateChecker.isUpdateAvailable(currentVersionCode = 7, release = newerRelease))
        assertFalse(UpdateChecker.isUpdateAvailable(currentVersionCode = 6, release = null))
        assertFalse(
            UpdateChecker.isUpdateAvailable(
                currentVersionCode = 6,
                release = newerRelease.copy(downloadUrl = "http://insecure.example.com/apk"),
            )
        )

        // Personal APK sharing without URL + databaseStopped / forceUpdate / minSupportedVersionCode
        val personalApkForcedStop = AppReleaseInfo(
            latestVersionCode = 7,
            latestVersionName = "7",
            releaseNotes = "Contact us for the new Pixora APK.",
            downloadUrl = "",
            forceUpdate = true,
            databaseStopped = true,
            minSupportedVersionCode = 7,
            forceMessage = "Database paused. Ask us for the new Pixora v7 APK.",
        )
        assertTrue(UpdateChecker.isMandatoryUpdate(currentVersionCode = 6, release = personalApkForcedStop))
        assertTrue(UpdateChecker.isUpdateAvailable(currentVersionCode = 6, release = personalApkForcedStop))
        assertFalse(UpdateChecker.isMandatoryUpdate(currentVersionCode = 7, release = personalApkForcedStop))
        assertEquals(
            "Database paused. Ask us for the new Pixora v7 APK.",
            UpdateChecker.effectiveUpdateMessage(personalApkForcedStop),
        )

        val immediateDbStop = AppReleaseInfo(
            latestVersionCode = 6,
            latestVersionName = "6",
            releaseNotes = "Maintenance active",
            downloadUrl = "",
            databaseStopped = true,
        )
        assertTrue(UpdateChecker.isMandatoryUpdate(currentVersionCode = 6, release = immediateDbStop))
        assertTrue(UpdateChecker.isUpdateAvailable(currentVersionCode = 6, release = immediateDbStop))

        val availableState = UpdateChecker.resolveCheckState(6, "6", newerRelease)
        assertTrue(availableState is UpdateCheckUiState.UpdateAvailable)

        val currentState = UpdateChecker.resolveCheckState(7, "7", newerRelease)
        assertTrue(currentState is UpdateCheckUiState.UpToDate)

        assertTrue(UpdateChecker.isPublisherAccount("prabhatrsingh16@gmail.com", isEmailVerified = true))
        assertTrue(UpdateChecker.isPublisherAccount("  PRABHATRSINGH16@GMAIL.COM ", isEmailVerified = true))
        assertTrue(UpdateChecker.isPublisherAccount("ahmadhassanhaha1@gmail.com", isEmailVerified = true))
        assertTrue(UpdateChecker.isPublisherAccount("  AHMADHASSANHAHA1@GMAIL.COM ", isEmailVerified = true))
        assertFalse(UpdateChecker.isPublisherAccount("prabhatrsingh16@gmail.com", isEmailVerified = false))
        assertFalse(UpdateChecker.isPublisherAccount("ahmadhassanhaha1@gmail.com", isEmailVerified = false))

        val nonDeveloperEmails = listOf(
            "riya1122khan79@gmail.com",
            "ahmadhassandev1@gmail.com",
            "prabhatsinghh1603@gmail.com",
            "other@example.com",
        )
        nonDeveloperEmails.forEach { email ->
            assertFalse(UpdateChecker.isPublisherAccount(email, isEmailVerified = true))
        }
    }

    @Test
    fun `username validator enforces unique handle normalization and rules`() {
        assertEquals("folio_reader1", UsernameValidator.normalize("  @Folio_Reader1 "))
        assertNull(UsernameValidator.validate("arjun_07"))
        assertNull(UsernameValidator.validate("abc"))
        assertEquals("Username must be at least 3 characters.", UsernameValidator.validate("ab"))
        assertEquals(
            "Username can be at most 20 characters.",
            UsernameValidator.validate("a".repeat(21)),
        )
        assertEquals(
            "Use only lowercase letters, numbers, and underscores (_).",
            UsernameValidator.validate("arjun.reader"),
        )
        assertEquals(
            "Use only lowercase letters, numbers, and underscores (_).",
            UsernameValidator.validate("arjun-reader"),
        )
    }

    @Test
    fun `delta publish planner skips redundant Firestore writes and scales with jittered backoff`() {
        val sm = SyncCadenceStateMachine()
        sm.updateDeviceStats(batteryPercent = 80, isCharging = false)
        sm.onForegroundAppSample("com.whatsapp", "WhatsApp", 1_000L, 1_000L, hasUsagePermission = true)

        // First sample must publish both live & usage
        val initial = sm.planNextPublish(
            nowMs = 1_000L,
            hasUsagePermission = true,
            memberCount = 1,
            forcePush = false,
            appSwitched = true,
        )
        assertTrue(initial.writeLive && initial.writeUsage)
        sm.markPublished(1_000L, hasUsagePermission = true, memberCount = 1, wroteLive = true, wroteUsage = true)

        // 2s later on same app & same battery -> zero Firestore writes
        sm.onForegroundAppSample("com.whatsapp", "WhatsApp", 1_000L, 3_000L, hasUsagePermission = true)
        val idle = sm.planNextPublish(
            nowMs = 3_000L,
            hasUsagePermission = true,
            memberCount = 1,
            forcePush = false,
            appSwitched = false,
        )
        assertFalse(idle.shouldWriteAny)

        // 6s continuous solo heartbeat refreshes live status
        sm.onForegroundAppSample("com.whatsapp", "WhatsApp", 1_000L, 7_000L, hasUsagePermission = true)
        val soloHeartbeat = sm.planNextPublish(
            nowMs = 7_000L,
            hasUsagePermission = true,
            memberCount = 1,
            forcePush = false,
            appSwitched = false,
        )
        assertTrue(soloHeartbeat.writeLive)
        assertFalse(soloHeartbeat.writeUsage)
        sm.markPublished(7_000L, hasUsagePermission = true, memberCount = 1, wroteLive = true, wroteUsage = false)

        // Partner joins room -> immediate full push
        val partnerJoined = sm.planNextPublish(
            nowMs = 10_000L,
            hasUsagePermission = true,
            memberCount = 2,
            forcePush = false,
            appSwitched = false,
        )
        assertTrue(partnerJoined.writeLive && partnerJoined.writeUsage)
        sm.markPublished(10_000L, hasUsagePermission = true, memberCount = 2, wroteLive = true, wroteUsage = true)

        // Battery drops 1% -> only live doc updates, heavy usage doc skipped
        sm.updateDeviceStats(batteryPercent = 79, isCharging = false)
        val batteryTick = sm.planNextPublish(
            nowMs = 13_000L,
            hasUsagePermission = true,
            memberCount = 2,
            forcePush = false,
            appSwitched = false,
        )
        assertTrue(batteryTick.writeLive)
        assertFalse(batteryTick.writeUsage)
        sm.markPublished(13_000L, hasUsagePermission = true, memberCount = 2, wroteLive = true, wroteUsage = false)

        // 6s partner heartbeat keeps sync continuous without rewriting 32KB usage blob
        val heartbeat = sm.planNextPublish(
            nowMs = 19_000L,
            hasUsagePermission = true,
            memberCount = 2,
            forcePush = false,
            appSwitched = false,
        )
        assertTrue(heartbeat.writeLive)
        assertFalse(heartbeat.writeUsage)

        // Backoff grows exponentially with jitter capped at 24s
        assertEquals(6_000L, SyncCadenceStateMachine.computeRetryDelayMs(0, 0.0))
        assertEquals(6_000L, SyncCadenceStateMachine.computeRetryDelayMs(1, 0.0))
        assertEquals(12_000L, SyncCadenceStateMachine.computeRetryDelayMs(2, 0.0))
        assertEquals(24_000L, SyncCadenceStateMachine.computeRetryDelayMs(3, 0.0))
        assertEquals(24_000L, SyncCadenceStateMachine.computeRetryDelayMs(8, 0.0))
        assertTrue(SyncCadenceStateMachine.computeRetryDelayMs(2, 1.0) > 12_000L)
        assertTrue(SyncCadenceStateMachine.computeRetryDelayMs(2, -1.0) < 12_000L)
    }

    @Test
    fun `release cache TTL protects global app_config document on repeated opens`() {
        val now = 1_000_000_000L
        assertTrue(UpdatesViewModel.isReleaseCacheFresh(now - 60_000L, now))
        assertFalse(UpdatesViewModel.isReleaseCacheFresh(now - UpdatesViewModel.RELEASE_CACHE_TTL_MS, now))
        assertFalse(UpdatesViewModel.isReleaseCacheFresh(0L, now))
    }

    @Test
    fun `today screen time filter excludes wallpaper carousel clock AOD and includes launchers`() {
        // Junk packages that pollute screen time must be excluded
        assertTrue(UsageTelemetryTracker.isExcludedSystemJunkPackage("com.miui.android.fashiongallery"))
        assertTrue(UsageTelemetryTracker.isExcludedSystemJunkPackage("com.mfashiongallery.emag"))
        assertTrue(UsageTelemetryTracker.isExcludedSystemJunkPackage("com.glance.internet"))
        assertTrue(UsageTelemetryTracker.isExcludedSystemJunkPackage("com.android.deskclock"))
        assertTrue(UsageTelemetryTracker.isExcludedSystemJunkPackage("com.google.android.deskclock"))
        assertTrue(UsageTelemetryTracker.isExcludedSystemJunkPackage("com.sec.android.app.clockpackage"))
        assertTrue(UsageTelemetryTracker.isExcludedSystemJunkPackage("com.miui.aod"))
        assertTrue(UsageTelemetryTracker.isExcludedSystemJunkPackage("com.samsung.android.app.aodservice"))
        assertTrue(UsageTelemetryTracker.isExcludedSystemJunkPackage("com.android.systemui"))
        assertTrue(UsageTelemetryTracker.isExcludedSystemJunkPackage("com.android.keyguard"))

        // Launchers & real user apps MUST be included
        assertFalse(UsageTelemetryTracker.isExcludedSystemJunkPackage("com.miui.home"))
        assertFalse(UsageTelemetryTracker.isExcludedSystemJunkPackage("com.google.android.apps.nexuslauncher"))
        assertFalse(UsageTelemetryTracker.isExcludedSystemJunkPackage("com.sec.android.app.launcher"))
        assertFalse(UsageTelemetryTracker.isExcludedSystemJunkPackage("com.android.launcher3"))
        assertFalse(
            UsageTelemetryTracker.isExcludedSystemJunkPackage(
                packageName = "org.fossify.home",
                defaultLauncherPkg = "org.fossify.home",
            )
        )
        assertFalse(UsageTelemetryTracker.isExcludedSystemJunkPackage("com.whatsapp"))
        assertFalse(UsageTelemetryTracker.isExcludedSystemJunkPackage("com.aistudio.folio.kqvmzx"))

        // Local midnight helper produces exact start of local day
        val now = 1_764_925_354_123L
        val dayStart = UsageTelemetryTracker.startOfLocalDayMs(now)
        assertTrue(dayStart in (now - UsageTelemetryTracker.TWENTY_FOUR_HOURS_MS)..now)
    }

    @Test
    fun `developer panel username merger deduplicates, fills metadata, and sorts alphabetically`() {
        val merged = UserProfileRepository.mergeRegisteredUsernames(
            userProfiles = listOf(
                RegisteredUsernameEntry(username = "Zara_01", displayName = "Zara", uid = "uid_z", claimedAtMs = 0L),
                RegisteredUsernameEntry(username = "arjun_07", displayName = "Arjun", uid = "uid_a", claimedAtMs = 100L),
            ),
            reservedHandles = listOf(
                RegisteredUsernameEntry(username = "zara_01", displayName = "", uid = "uid_z", claimedAtMs = 200L),
                RegisteredUsernameEntry(username = "maya_read", displayName = "", uid = "uid_m", claimedAtMs = 300L),
            ),
        )
        assertEquals(listOf("arjun_07", "maya_read", "zara_01"), merged.map { it.username })
        assertEquals("Zara", merged.first { it.username == "zara_01" }.displayName)
        assertEquals(200L, merged.first { it.username == "zara_01" }.claimedAtMs)
        assertEquals("uid_m", merged.first { it.username == "maya_read" }.uid)
    }

    @Test
    fun `popup ad policy enforces active flag, valid payload, and strictly one ad per day`() {
        val dayOneNoonMs = 1_764_936_000_000L
        val dayOneKey = PopupAdPolicy.localDayKey(dayOneNoonMs)
        val dayTwoNoonMs = dayOneNoonMs + 86_400_000L

        assertFalse(PopupAdPolicy.shouldShowOnAppOpen(null, null, dayOneNoonMs))
        assertFalse(
            PopupAdPolicy.shouldShowOnAppOpen(
                DeveloperPopupAd(isActive = false, adId = "ad_1", title = "Sale", message = "50% off"),
                lastShownDayKey = null,
                nowMs = dayOneNoonMs,
            )
        )
        assertFalse(
            PopupAdPolicy.shouldShowOnAppOpen(
                DeveloperPopupAd(isActive = true, adId = "ad_1", title = "   ", message = "Missing title"),
                lastShownDayKey = null,
                nowMs = dayOneNoonMs,
            )
        )
        assertFalse(
            PopupAdPolicy.shouldShowOnAppOpen(
                DeveloperPopupAd(
                    isActive = true,
                    adId = "ad_1",
                    title = "Promo",
                    ctaUrl = "http://insecure.example.com",
                ),
                lastShownDayKey = null,
                nowMs = dayOneNoonMs,
            )
        )

        val liveAd = DeveloperPopupAd(
            isActive = true,
            adId = "ad_1",
            title = "Pixora Pro Launch",
            message = "Check out the new release.",
            ctaLabel = "Learn More",
            ctaUrl = "https://pixora.example.com/offer",
        )
        assertTrue(PopupAdPolicy.shouldShowOnAppOpen(liveAd, lastShownDayKey = null, nowMs = dayOneNoonMs))

        // Already seen an ad today -> blocked even if the developer updates adId the same day
        assertFalse(PopupAdPolicy.shouldShowOnAppOpen(liveAd, lastShownDayKey = dayOneKey, nowMs = dayOneNoonMs))
        assertFalse(
            PopupAdPolicy.shouldShowOnAppOpen(
                liveAd.copy(adId = "ad_2"),
                lastShownDayKey = dayOneKey,
                nowMs = dayOneNoonMs + 3_600_000L,
            )
        )

        // Next calendar day -> eligible once on app open
        assertTrue(PopupAdPolicy.shouldShowOnAppOpen(liveAd, lastShownDayKey = dayOneKey, nowMs = dayTwoNoonMs))
    }

    @Test
    fun `multi-activity transitions and launcher home sessions preserve true settings plus launcher screen time`() {
        val windowStart = 0L
        val now = 3_600_000L // 1h window
        val events = listOf(
            // WhatsApp switches from HomeActivity -> ConversationActivity cleanly without cutting off session
            RawUsageEvent("com.whatsapp", 100_000L, RawEventType.FOREGROUND, className = "HomeActivity"),
            RawUsageEvent("com.whatsapp", 400_000L, RawEventType.FOREGROUND, className = "ConversationActivity"),
            RawUsageEvent("com.whatsapp", 400_050L, RawEventType.BACKGROUND, className = "HomeActivity"),
            RawUsageEvent("com.whatsapp", 1_900_000L, RawEventType.BACKGROUND, className = "ConversationActivity"), // 1_800_000ms = 30m
            // User stays on POCO / MIUI Home Launcher for 10m
            RawUsageEvent("com.mi.android.globallauncher", 1_900_100L, RawEventType.FOREGROUND, className = "Launcher"),
            RawUsageEvent("com.mi.android.globallauncher", 2_500_100L, RawEventType.BACKGROUND, className = "Launcher"), // 600_000ms = 10m
        )
        val snap = UsageTelemetryTracker.aggregate24hUsageEvents(
            events = events,
            windowStartMs = windowStart,
            nowMs = now,
            isScreenCurrentlyLocked = false,
            labelResolver = { it },
        )

        assertFalse(UsageTelemetryTracker.isExcludedSystemJunkPackage("com.mi.android.globallauncher"))
        assertEquals(2_400_000L, snap.totalScreenTimeMs)
        assertEquals(1_800_000L, snap.recentApps.first { it.packageName == "com.whatsapp" }.totalDurationMs)
        assertEquals(600_000L, snap.recentApps.first { it.packageName == "com.mi.android.globallauncher" }.totalDurationMs)

        // State machine with authoritative OS snapshot must NOT add extra elapsed seconds on top
        val sm = SyncCadenceStateMachine()
        sm.updateDeviceStats(batteryPercent = 88, isCharging = false, snapshot24h = snap, nowMs = now)
        sm.onForegroundAppSample("com.whatsapp", "WhatsApp", 100_000L, now + 6_000L, hasUsagePermission = true)
        assertEquals(2_400_000L, sm.screenTime24hMs)
    }

    @Test
    fun `app-wide gate blocks app usage without 6-second sync permissions and allows optional notifications`() {
        assertFalse(
            PermissionChecker.canUseApp(
                TelemetryPermissionStatus(
                    usageAccessGranted = false,
                    batteryUnrestricted = false,
                    notificationsGranted = true,
                )
            )
        )
        assertFalse(
            PermissionChecker.canUseApp(
                TelemetryPermissionStatus(
                    usageAccessGranted = true,
                    batteryUnrestricted = false,
                    notificationsGranted = true,
                )
            )
        )
        assertFalse(
            PermissionChecker.canUseApp(
                TelemetryPermissionStatus(
                    usageAccessGranted = false,
                    batteryUnrestricted = true,
                    notificationsGranted = true,
                )
            )
        )
        // Notifications stay optional; usage + unrestricted battery unlock the app
        assertTrue(
            PermissionChecker.canUseApp(
                TelemetryPermissionStatus(
                    usageAccessGranted = true,
                    batteryUnrestricted = true,
                    notificationsGranted = false,
                )
            )
        )
    }

    @Test
    fun `watchdog detects stale remote 6-second sync even when local telemetry updates`() {
        assertEquals(6_000L, FocusSyncService.SYNC_INTERVAL_MS)
        assertEquals(6_000L, SyncWatchdogReceiver.WATCHDOG_PERIOD_MS)
        assertEquals(6_000L, SyncCadenceStateMachine.LIVE_PARTNER_HEARTBEAT_MS)
        assertEquals(6_000L, SyncCadenceStateMachine.LIVE_SOLO_HEARTBEAT_MS)

        val now = 1_765_000_000_000L
        // Healthy 6s sync (last confirmed remote upload was 5.5s ago)
        assertFalse(
            SyncWatchdogReceiver.isRemoteSyncStale(
                ServiceTelemetrySnapshot(
                    isServiceRunning = true,
                    isScreenLocked = false,
                    isSyncEnabled = true,
                    lastSyncedAtMs = now - 5_500L,
                    lastLocalUpdateAtMs = now - 100L,
                ),
                nowMs = now,
            )
        )
        // Stale remote sync (last confirmed remote upload > 6s ago even if local UI sampled 1s ago)
        assertTrue(
            SyncWatchdogReceiver.isRemoteSyncStale(
                ServiceTelemetrySnapshot(
                    isServiceRunning = true,
                    isScreenLocked = false,
                    isSyncEnabled = true,
                    lastSyncedAtMs = now - 6_500L,
                    lastLocalUpdateAtMs = now - 1_000L,
                ),
                nowMs = now,
            )
        )
        // Never completed a remote upload while service is running unlocked -> stale
        assertTrue(
            SyncWatchdogReceiver.isRemoteSyncStale(
                ServiceTelemetrySnapshot(
                    isServiceRunning = true,
                    isScreenLocked = false,
                    isSyncEnabled = true,
                    lastSyncedAtMs = 0L,
                    lastLocalUpdateAtMs = now - 1_000L,
                ),
                nowMs = now,
            )
        )
        // Locked screen or paused sync intentionally pauses periodic loop
        assertFalse(
            SyncWatchdogReceiver.isRemoteSyncStale(
                ServiceTelemetrySnapshot(
                    isServiceRunning = true,
                    isScreenLocked = true,
                    isSyncEnabled = true,
                    lastSyncedAtMs = now - 60_000L,
                ),
                nowMs = now,
            )
        )
        assertFalse(
            SyncWatchdogReceiver.isRemoteSyncStale(
                ServiceTelemetrySnapshot(
                    isServiceRunning = true,
                    isScreenLocked = false,
                    isSyncEnabled = false,
                    lastSyncedAtMs = now - 60_000L,
                ),
                nowMs = now,
            )
        )
    }

    @Test
    fun `blocked user status is preserved across user and handle registry merge`() {
        val merged = UserProfileRepository.mergeRegisteredUsernames(
            userProfiles = listOf(
                RegisteredUsernameEntry(
                    username = "blocked_user",
                    displayName = "Blocked Reader",
                    uid = "uid_blocked",
                    claimedAtMs = 100L,
                    blocked = true,
                ),
                RegisteredUsernameEntry(
                    username = "active_user",
                    displayName = "Active Reader",
                    uid = "uid_active",
                    claimedAtMs = 200L,
                    blocked = false,
                ),
            ),
            reservedHandles = listOf(
                RegisteredUsernameEntry(username = "blocked_user", displayName = "", uid = "uid_blocked", claimedAtMs = 100L),
                RegisteredUsernameEntry(username = "active_user", displayName = "", uid = "uid_active", claimedAtMs = 200L),
            ),
        )
        assertEquals(2, merged.size)
        assertTrue(merged.first { it.username == "blocked_user" }.blocked)
        assertFalse(merged.first { it.username == "active_user" }.blocked)
        assertFalse(com.example.data.remote.UserProfileDoc().blocked)
    }
}
