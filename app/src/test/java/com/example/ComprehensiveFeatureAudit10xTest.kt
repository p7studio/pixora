package com.example

import androidx.compose.ui.graphics.toArgb
import com.example.crypto.FolioCrypto
import com.example.crypto.LiveTelemetryPayload
import com.example.crypto.RecentAppUsage
import com.example.data.local.BookEntity
import com.example.data.local.BookStatus
import com.example.data.local.CoverTheme
import com.example.data.remote.AppReleaseInfo
import com.example.data.remote.FocusRoomRepository
import com.example.data.remote.JoinEligibility
import com.example.data.remote.UpdateChecker
import com.example.data.remote.UpdateCheckUiState
import com.example.data.remote.UsernameValidator
import com.example.telemetry.RawEventType
import com.example.telemetry.RawUsageEvent
import com.example.telemetry.SyncCadenceStateMachine
import com.example.telemetry.UsageTelemetryTracker
import com.example.ui.library.LibraryViewModel
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.BrutalistBlack
import com.example.ui.theme.BrutalistCardSurface
import com.example.ui.theme.BrutalistCobaltBlue
import com.example.ui.theme.BrutalistElectricYellow
import com.example.ui.theme.BrutalistExtendedColors
import com.example.ui.theme.BrutalistOffWhite
import com.example.ui.theme.BrutalistRed
import com.example.ui.theme.BrutalistWarmBeige
import com.example.ui.theme.DarkExtendedColors
import com.example.ui.theme.GlassDarkAccentGreen
import com.example.ui.theme.GlassDarkBgPrimary
import com.example.ui.theme.GlassDarkBgSecondary
import com.example.ui.theme.GlassDarkBorder
import com.example.ui.theme.GlassDarkFrostedGlow
import com.example.ui.theme.GlassDarkInkPrimary
import com.example.ui.theme.GlassDarkInkSecondary
import com.example.ui.theme.GlassDarkSurface
import com.example.ui.theme.GlassLightAccentBlue
import com.example.ui.theme.GlassLightAmbientGlow
import com.example.ui.theme.GlassLightBgPrimary
import com.example.ui.theme.GlassLightBgSecondary
import com.example.ui.theme.GlassLightBorder
import com.example.ui.theme.GlassLightDeepBlue
import com.example.ui.theme.GlassLightGradientBlue
import com.example.ui.theme.GlassLightInkPrimary
import com.example.ui.theme.GlassLightInkSecondary
import com.example.ui.theme.GlassLightSurface
import com.example.ui.theme.LightExtendedColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Repeats every major app capability 10 times with adversarial inputs & state transitions
 * to catch regressions in lock/unlock recovery, search-bar room entry, room code generation,
 * Light/Dark purple-white palette, book tracking, friends & read-only shelves, encryption,
 * 24h screentime rollup, update validation, and delta publishing.
 */
class ComprehensiveFeatureAudit10xTest {

    @Test
    fun `feature 01 - screen lock and unlock clears locked state cleanly across 10 cycles`() {
        val sm = SyncCadenceStateMachine()
        var now = 1_750_000_000_000L

        for (cycle in 1..10) {
            // Simulate partner having paused sync before user locks phone
            val paused = sm.setSyncEnabled(enabled = false, nowMs = now)
            assertFalse(paused.isScreenLocked)
            assertTrue(paused.syncPaused)
            assertFalse(sm.shouldRunPeriodicLoop())

            // Phone locks
            now += 2_000L
            val locked = sm.onScreenOff(now)
            assertTrue("Cycle $cycle should lock cleanly", locked.isScreenLocked)
            assertEquals("Screen Locked", locked.appLabel)
            assertFalse(sm.shouldRunPeriodicLoop())

            // Even calling foreground sample while locked must NOT leak foreground or break lock
            val ignoredSample = sm.onForegroundAppSample(
                packageName = "com.example.secret$cycle",
                appLabel = "Secret App",
                eventOpenedAtMs = now + 200L,
                nowMs = now + 300L,
                hasUsagePermission = true,
            )
            assertFalse(ignoredSample)
            assertTrue(sm.isScreenLocked)

            // Phone unlocks -> sync auto-resumes, lock clears immediately
            now += 5_000L
            val unlocked = sm.onDeviceUnlocked(now)
            assertFalse("Cycle $cycle unlock must clear isScreenLocked", unlocked.isScreenLocked)
            assertFalse("Cycle $cycle unlock must resume syncPaused=false", unlocked.syncPaused)
            assertTrue("Cycle $cycle must restart periodic loop", sm.shouldRunPeriodicLoop())

            // First foreground app after unlock switches & updates live payload cleanly
            now += 950L
            val pkg = "com.reader.app$cycle"
            val label = "Reader $cycle"
            val switched = sm.onForegroundAppSample(
                packageName = pkg,
                appLabel = label,
                eventOpenedAtMs = now,
                nowMs = now,
                hasUsagePermission = true,
            )
            assertTrue("Cycle $cycle foreground app should register after unlock", switched)
            val live = sm.buildLivePayload(now, hasUsagePermission = true)
            assertFalse(live.isScreenLocked)
            assertEquals(label, live.appLabel)
            assertEquals(pkg, live.packageName)
        }

        // Calling someone and locking the screen preserves active call status & triggers publish plan
        val callSm = SyncCadenceStateMachine()
        callSm.onForegroundAppSample("com.whatsapp", "WhatsApp", 2_000_000L, 2_000_000L, hasUsagePermission = true)
        val lockedCall = callSm.onScreenOff(nowMs = 2_005_000L, isInCall = true)
        assertTrue(lockedCall.isScreenLocked)
        assertTrue(lockedCall.isInCall)
        assertEquals("WhatsApp", lockedCall.appLabel)
        assertEquals("com.whatsapp", lockedCall.packageName)
        assertEquals(2_005_000L, lockedCall.appOpenedAtMs)

        callSm.markPublished(2_005_000L, hasUsagePermission = true, memberCount = 2, wroteLive = true, wroteUsage = true)

        // Ending the call while still locked invalidates live fingerprint and reverts to Screen Locked
        assertTrue(callSm.updateCallState(inCall = false, nowMs = 2_030_000L))
        val endCallPlan = callSm.planNextPublish(
            nowMs = 2_030_000L,
            hasUsagePermission = true,
            memberCount = 2,
            forcePush = false,
            appSwitched = false,
        )
        assertTrue(endCallPlan.writeLive)
        val afterHangUp = callSm.buildLivePayload(2_030_000L, hasUsagePermission = true)
        assertTrue(afterHangUp.isScreenLocked)
        assertFalse(afterHangUp.isInCall)
        assertEquals("Screen Locked", afterHangUp.appLabel)
    }

    @Test
    fun `feature 02 - search bar 10 digit room code triggers password prompt 10x and rejects non-codes`() {
        for (i in 1..10) {
            val code = FocusRoomRepository.generateTenDigitRoomCode()
            assertEquals(code, LibraryViewModel.extractSecretRoomCode(code))
            assertEquals(code, LibraryViewModel.extractSecretRoomCode("  $code  "))

            // Leading-zero 10-digit code also accepted in search bar for joining
            val leadingZero = "012345678${i % 10}"
            assertEquals(leadingZero, LibraryViewModel.extractSecretRoomCode(leadingZero))

            // 9-digit, 11-digit, empty, and book titles must NEVER trigger room prompt
            assertNull(LibraryViewModel.extractSecretRoomCode(code.dropLast(1)))
            assertNull(LibraryViewModel.extractSecretRoomCode("${code}${i % 10}"))
            assertNull(LibraryViewModel.extractSecretRoomCode("The Secret History $i"))
            assertNull(LibraryViewModel.extractSecretRoomCode(""))
        }
    }

    @Test
    fun `feature 03 - generated room codes and refresh uniqueness and 2-member cap x10`() {
        val generated = HashSet<String>()
        for (i in 1..10) {
            val code = FocusRoomRepository.generateTenDigitRoomCode()
            assertTrue("Generated code must be 10 digits: $code", FocusRoomRepository.ROOM_CODE_REGEX.matches(code))
            assertNotEquals('0', code.first())
            assertTrue("Refresh code #$i collided unnecessarily", generated.add(code))

            val host = "host_$i"
            val guest = "guest_$i"
            val third = "intruder_$i"

            assertEquals(JoinEligibility.AlreadyMember, FocusRoomRepository.evaluateRoomJoinEligibility(listOf(host), host))
            val joinGuest = FocusRoomRepository.evaluateRoomJoinEligibility(listOf(host), guest)
            assertEquals(JoinEligibility.CanJoin(listOf(host, guest)), joinGuest)
            assertEquals(JoinEligibility.RoomFull, FocusRoomRepository.evaluateRoomJoinEligibility(listOf(host, guest), third))
        }
    }

    @Test
    fun `feature 04 - liquid glass light dark palette and automatic system theme invariant x10`() {
        val expectedLightBgPrimary = 0xFFF4F7FC.toInt()
        val expectedLightBgSecondary = 0xFFE9EFF8.toInt()
        val expectedLightPrimaryInk = 0xFF172033.toInt()
        val expectedLightSecondaryInk = 0xFF7C879B.toInt()
        val expectedLightAccent = 0xFF3985FF.toInt()
        val expectedLightGradBlue = 0xFF8EC5FF.toInt()
        val expectedLightDeepBlue = 0xFF315CEB.toInt()

        val expectedDarkBgPrimary = 0xFF090A0D.toInt()
        val expectedDarkBgSecondary = 0xFF13151A.toInt()
        val expectedDarkPrimaryInk = 0xFFF7F8FA.toInt()
        val expectedDarkSecondaryInk = 0xFFA3AAB8.toInt()
        val expectedDarkAccentGreen = 0xFF30D158.toInt()
        val expectedDarkFrostedGlow = 0xFFF3F5FA.toInt()

        val expectedBrutalistOffWhite = 0xFFF6F2E9.toInt()
        val expectedBrutalistWarmBeige = 0xFFEBE2D0.toInt()
        val expectedBrutalistBlack = 0xFF0A0A0A.toInt()
        val expectedBrutalistCobalt = 0xFF1649FF.toInt()
        val expectedBrutalistYellow = 0xFFFFE600.toInt()
        val expectedBrutalistRed = 0xFFF0281E.toInt()

        for (i in 1..10) {
            val modeRaw = if (i % 2 == 0) "light" else "LIGHT"
            assertEquals(AppThemeMode.LIGHT, AppThemeMode.fromRaw(modeRaw))
            assertEquals(AppThemeMode.DARK, AppThemeMode.fromRaw("dark"))
            assertEquals(AppThemeMode.BRUTALIST, AppThemeMode.fromRaw(if (i % 2 == 0) "brutalist" else "BRUTALIST"))
            assertEquals("Brutalist UI", AppThemeMode.BRUTALIST.label)
            assertEquals(AppThemeMode.SYSTEM, AppThemeMode.fromRaw("system"))
            assertEquals(AppThemeMode.SYSTEM, AppThemeMode.fromRaw("unknown_$i"))

            // Light Liquid Glass colors & frosted alpha channels (unchanged)
            assertFalse(LightExtendedColors.isBrutalist)
            assertEquals(expectedLightBgPrimary, GlassLightBgPrimary.toArgb())
            assertEquals(expectedLightBgSecondary, GlassLightBgSecondary.toArgb())
            assertEquals(expectedLightPrimaryInk, GlassLightInkPrimary.toArgb())
            assertEquals(expectedLightSecondaryInk, GlassLightInkSecondary.toArgb())
            assertEquals(expectedLightAccent, GlassLightAccentBlue.toArgb())
            assertEquals(expectedLightGradBlue, GlassLightGradientBlue.toArgb())
            assertEquals(expectedLightDeepBlue, GlassLightDeepBlue.toArgb())
            assertEquals(0.35f, GlassLightSurface.alpha, 0.01f)
            assertEquals(0.65f, GlassLightBorder.alpha, 0.01f)
            assertEquals(0.25f, GlassLightAmbientGlow.alpha, 0.01f)
            assertEquals(GlassLightInkPrimary.toArgb(), LightExtendedColors.primaryInk.toArgb())
            assertNotEquals(LightExtendedColors.primaryInk, LightExtendedColors.background)

            // Dark Liquid Glass off-white frost + iOS green accent (unchanged)
            assertFalse(DarkExtendedColors.isBrutalist)
            assertEquals(expectedDarkBgPrimary, GlassDarkBgPrimary.toArgb())
            assertEquals(expectedDarkBgSecondary, GlassDarkBgSecondary.toArgb())
            assertEquals(expectedDarkPrimaryInk, GlassDarkInkPrimary.toArgb())
            assertEquals(expectedDarkSecondaryInk, GlassDarkInkSecondary.toArgb())
            assertEquals(expectedDarkAccentGreen, GlassDarkAccentGreen.toArgb())
            assertEquals(expectedDarkFrostedGlow, GlassDarkFrostedGlow.toArgb())
            assertEquals(GlassDarkInkPrimary.toArgb(), DarkExtendedColors.primaryInk.toArgb())
            assertEquals(expectedDarkAccentGreen, DarkExtendedColors.accent.toArgb())
            assertNotEquals(DarkExtendedColors.primaryInk, DarkExtendedColors.background)

            // Brutalist UI third theme tokens
            assertTrue(BrutalistExtendedColors.isBrutalist)
            assertTrue(BrutalistExtendedColors.isLight)
            assertEquals(expectedBrutalistOffWhite, BrutalistOffWhite.toArgb())
            assertEquals(expectedBrutalistWarmBeige, BrutalistWarmBeige.toArgb())
            assertEquals(expectedBrutalistBlack, BrutalistBlack.toArgb())
            assertEquals(expectedBrutalistCobalt, BrutalistCobaltBlue.toArgb())
            assertEquals(expectedBrutalistYellow, BrutalistElectricYellow.toArgb())
            assertEquals(expectedBrutalistRed, BrutalistRed.toArgb())
            assertEquals(BrutalistCardSurface.toArgb(), BrutalistExtendedColors.cardSurface.toArgb())
            assertEquals(expectedBrutalistBlack, BrutalistExtendedColors.glassBorder.toArgb())
            assertEquals(expectedBrutalistBlack, BrutalistExtendedColors.primaryInk.toArgb())
            assertEquals(0, BrutalistExtendedColors.ambientGlow.toArgb())
        }
    }

    @Test
    fun `feature 05 - book progress clamping finished status and custom cover uri x10`() {
        for (i in 1..10) {
            val total = 100 + i * 25
            val coverPath = if (i % 2 == 0) "/data/user/0/com.aistudio.folio.kqvmzx/files/book_covers/cover_$i.jpg" else ""
            val theme = CoverTheme.entries[i % CoverTheme.entries.size]

            val book = BookEntity(
                id = i.toLong(),
                title = "Volume $i",
                author = "Author $i",
                totalPages = total,
                currentPage = total,
                status = BookStatus.FINISHED.name,
                coverTheme = theme.name,
                coverImageUri = coverPath,
            )
            assertEquals(100, book.progressPercent)
            assertEquals(1f, book.progressFraction, 0.0001f)
            assertEquals(coverPath, book.coverImageUri)
            // Completing a book never alters global Light/Dark mode parsing
            assertEquals(AppThemeMode.LIGHT, AppThemeMode.fromRaw("LIGHT"))

            val zeroTotal = book.copy(totalPages = 0, currentPage = 50)
            assertEquals(0, zeroTotal.progressPercent)
            assertEquals(BookStatus.READING, BookStatus.fromRaw("corrupted_status_$i"))
        }
        assertEquals(1, com.example.data.local.FolioDatabase.MIGRATION_1_2.startVersion)
        assertEquals(2, com.example.data.local.FolioDatabase.MIGRATION_1_2.endVersion)
    }

    @Test
    fun `feature 06 - username validator and normalizer x10`() {
        for (i in 1..10) {
            val raw = "  @Reader_No$i  "
            val normalized = UsernameValidator.normalize(raw)
            assertEquals("reader_no$i", normalized)
            assertNull("Expected valid username for $normalized", UsernameValidator.validate(normalized))

            assertNotNull(UsernameValidator.validate("u${i % 10}")) // always 2 chars -> too short
            assertNotNull(UsernameValidator.validate("this_username_is_definitely_over_20_$i"))
            assertNotNull(UsernameValidator.validate("bad.name$i"))
            assertNotNull(UsernameValidator.validate("bad name $i"))
        }
    }

    @Test
    fun `feature 07 - username preservation across whitespace and case variants x10`() {
        for (i in 1..10) {
            val candidate = UsernameValidator.normalize("  @Pixora_User_$i  ")
            assertEquals("pixora_user_$i", candidate)
            assertNull(UsernameValidator.validate(candidate))
        }
    }

    @Test
    fun `feature 08 - end to end AES-GCM encryption and oversized payload compaction x10`() {
        for (i in 1..10) {
            val code = FocusRoomRepository.generateTenDigitRoomCode()
            val password = "Pass#$i!Secure"
            val live = LiveTelemetryPayload(
                packageName = "com.pixora.book$i",
                appLabel = "Pixora Reader $i",
                appOpenedAtMs = 1_750_000_000_000L + i * 1_000L,
                isScreenLocked = false,
                syncPaused = false,
                hasUsagePermission = true,
                batteryPercent = 40 + i * 4,
                isCharging = i % 2 == 0,
                screenTime24hMs = 3_600_000L * i,
                updatedAtMs = 1_750_000_010_000L + i * 1_000L,
            )

            val encLive = FolioCrypto.encrypt(FolioCrypto.encodeLivePayload(live), code, password)
            assertTrue(encLive.length in 20..16384)
            val decLive = FolioCrypto.decodeLivePayload(FolioCrypto.decrypt(encLive, code, password))
            assertEquals(live.appLabel, decLive.appLabel)
            assertEquals(live.batteryPercent, decLive.batteryPercent)

            // Wrong password MUST fail decryption
            val wrongPassResult = runCatching {
                FolioCrypto.decrypt(encLive, code, "WrongPassword$i")
            }
            assertTrue(wrongPassResult.isFailure)

            // Oversized 80-app usage history auto-compacts within 32KB Firestore limit
            val bigRecents = (1..80).map { idx ->
                RecentAppUsage(
                    packageName = "com.example.heavy.package.name.$i.$idx",
                    appLabel = "Very Long App Name Number $idx For Audit",
                    totalDurationMs = 120_000L * idx,
                    lastUsedAtMs = 1_750_000_000_000L + idx * 1_000L,
                    sessionCount = idx,
                )
            }
            val encUsage = FolioCrypto.encrypt(
                FolioCrypto.encodeUsageHistory(bigRecents, 1_750_000_099_000L, 9_999_000L, bigRecents),
                code,
                password,
            )
            assertTrue("Usage ciphertext (${encUsage.length}) exceeded 32768", encUsage.length <= 32768)
            val decUsage = FolioCrypto.decodeUsageHistory(FolioCrypto.decrypt(encUsage, code, password))
            assertTrue(decUsage.recentApps.isNotEmpty())
        }
    }

    @Test
    fun `feature 09 - 24h screentime aggregation handles clock skew and active sessions x10`() {
        for (i in 1..10) {
            val now = 1_750_000_000_000L + i * 10_000L
            val windowStart = now - UsageTelemetryTracker.TWENTY_FOUR_HOURS_MS
            val events = listOf(
                RawUsageEvent("com.a", windowStart - 5_000L, RawEventType.FOREGROUND), // clipped to windowStart
                RawUsageEvent("com.a", windowStart + 60_000L, RawEventType.SCREEN_OFF), // 60s
                RawUsageEvent("com.b", now - 30_000L, RawEventType.FOREGROUND), // 30s open till now when unlocked
                RawUsageEvent("com.future", now + 99_999L, RawEventType.FOREGROUND), // future ignored
            )

            val unlockedSnap = UsageTelemetryTracker.aggregate24hUsageEvents(
                events = events,
                windowStartMs = windowStart,
                nowMs = now,
                isScreenCurrentlyLocked = false,
                labelResolver = { it },
            )
            assertEquals(90_000L, unlockedSnap.totalScreenTimeMs)
            assertEquals(2, unlockedSnap.recentApps.size)

            val lockedSnap = UsageTelemetryTracker.aggregate24hUsageEvents(
                events = events,
                windowStartMs = windowStart,
                nowMs = now,
                isScreenCurrentlyLocked = true,
                labelResolver = { it },
            )
            // Only closed com.a counts toward duration when screen is currently locked
            assertEquals(60_000L, lockedSnap.totalScreenTimeMs)
        }
    }

    @Test
    fun `feature 10 - release update validation and delta publish backoff x10`() {
        for (i in 1..10) {
            val url = "https://github.com/p7studio/pixora/releases/download/v$i/pixora-v$i.apk"
            assertTrue(UpdateChecker.isValidHttpsUrl(url))
            assertFalse(UpdateChecker.isValidHttpsUrl("http://insecure.example.com/$i"))
            assertFalse(UpdateChecker.isValidHttpsUrl("https://localhost/pixora$i.apk"))

            val newer = AppReleaseInfo(latestVersionCode = 6 + i, latestVersionName = "${6 + i}", releaseNotes = "Fix $i", downloadUrl = url)
            assertTrue(UpdateChecker.isUpdateAvailable(currentVersionCode = 6, release = newer))
            assertTrue(UpdateChecker.resolveCheckState(6, "6", newer) is UpdateCheckUiState.UpdateAvailable)

            val forcedNoLink = AppReleaseInfo(
                latestVersionCode = 6 + i,
                latestVersionName = "${6 + i}",
                releaseNotes = "DB stopped $i",
                downloadUrl = "",
                forceUpdate = true,
                databaseStopped = true,
                minSupportedVersionCode = 6 + i,
            )
            assertTrue(UpdateChecker.isMandatoryUpdate(currentVersionCode = 6, release = forcedNoLink))
            assertFalse(UpdateChecker.isMandatoryUpdate(currentVersionCode = 6 + i, release = forcedNoLink))

            val sameOrOlder = AppReleaseInfo(latestVersionCode = (6 - (i % 3)).coerceAtLeast(1), latestVersionName = "6", releaseNotes = "", downloadUrl = url)
            assertFalse(UpdateChecker.isUpdateAvailable(currentVersionCode = 6, release = sameOrOlder))
            assertTrue(UpdateChecker.resolveCheckState(6, "6", sameOrOlder) is UpdateCheckUiState.UpToDate)

            val delayMs = SyncCadenceStateMachine.computeRetryDelayMs(consecutiveFailures = i, jitterUnit = 0.0)
            assertTrue(delayMs in SyncCadenceStateMachine.BASE_RETRY_MS..SyncCadenceStateMachine.MAX_RETRY_MS)
        }
    }
}
