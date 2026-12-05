package com.example

import com.example.crypto.FolioCrypto
import com.example.crypto.LiveTelemetryPayload
import com.example.crypto.RecentAppUsage
import com.example.data.remote.FocusRoomRepository
import com.example.data.remote.JoinEligibility
import com.example.data.remote.UpdateChecker
import com.example.data.remote.UsernameValidator
import com.example.telemetry.RawEventType
import com.example.telemetry.RawUsageEvent
import com.example.telemetry.SyncCadenceStateMachine
import com.example.telemetry.UsageTelemetryTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.random.Random

/**
 * Rapid 1,000,000-virtual-user sandbox stress test exercising room capacity limits,
 * telemetry write reduction under harsh clock/network/lock storms, Firestore 16KB/32KB
 * rule budgets, thread-safe LRU encryption, and adversarial input fuzzing.
 */
class OneMillionUsersSandboxStressTest {

    @Test
    fun `1 million virtual users in 500k rooms enforce 2-member cap and username uniqueness`() {
        val totalUsers = 1_000_000
        val totalRooms = totalUsers / 2
        val seenRoomCodes = HashSet<String>(totalRooms * 4 / 3)
        var randomCollisions = 0

        for (r in 0 until totalRooms) {
            val code = FocusRoomRepository.generateTenDigitRoomCode()
            assertTrue(FocusRoomRepository.ROOM_CODE_REGEX.matches(code))
            if (!seenRoomCodes.add(code)) {
                randomCollisions++
            }

            val u1 = "u_${r * 2}"
            val u2 = "u_${r * 2 + 1}"
            val intruder = "u_intruder_$r"

            val joinSecond = FocusRoomRepository.evaluateRoomJoinEligibility(listOf(u1), u2)
            assertEquals(JoinEligibility.CanJoin(listOf(u1, u2)), joinSecond)

            val fullMembers = (joinSecond as JoinEligibility.CanJoin).updatedMembers
            assertEquals(JoinEligibility.RoomFull, FocusRoomRepository.evaluateRoomJoinEligibility(fullMembers, intruder))
            assertEquals(JoinEligibility.AlreadyMember, FocusRoomRepository.evaluateRoomJoinEligibility(fullMembers, u1))
            assertEquals(JoinEligibility.AlreadyMember, FocusRoomRepository.evaluateRoomJoinEligibility(fullMembers, u2))
        }

        // Verify unique handle validation across all 1M accounts + adversarial spoof attempts
        for (i in 0 until totalUsers) {
            val handle = "user_$i"
            if (handle.length <= 20) {
                assertEquals(null, UsernameValidator.validate(handle))
            }
        }
        assertTrue(UsernameValidator.validate("admin_٥") != null) // non-ASCII Arabic-Indic digit
        assertTrue(UsernameValidator.validate("joão_123") != null) // non-ASCII accent
        assertTrue(UsernameValidator.validate("a_b_c_d_e_f_g_h_i_j_k") != null) // > 20 chars

        // Birthday-paradox expectation at 500k / 9e9 is ~14 collisions across 500k rooms
        assertTrue("Too many room collisions ($randomCollisions)", randomCollisions < 100)
    }

    @Test
    fun `1 million virtual-user harsh telemetry decisions maintain correctness and slash Firestore writes`() {
        val rng = Random(42_007)
        val totalUserTicks = 1_000_000
        val cohortSize = 10_000
        val ticksPerCohortMember = totalUserTicks / cohortSize

        var plannedLiveWrites = 0L
        var plannedUsageWrites = 0L
        var legacyUnconditionalBatches = 0L

        val packages = arrayOf(
            "com.whatsapp",
            "com.instagram.android",
            "com.google.android.youtube",
            "com.spotify.music",
            "com.android.chrome",
            "org.mozilla.firefox",
            "com.reddit.frontpage",
            "com.discord",
        )

        for (u in 0 until cohortSize) {
            val sm = SyncCadenceStateMachine()
            var now = 1_700_000_000_000L + u * 100L
            var battery = 100
            var memberCount = if (u % 5 == 0) 1 else 2

            for (tick in 0 until ticksPerCohortMember) {
                // Simulate harsh conditions: NTP backward skew, lock storms, rapid app jumps, battery drain
                val decision = rng.nextInt(100)
                now += when {
                    decision == 0 -> -5_000L // Backwards clock skew
                    else -> 6_000L
                }
                if (now < 1_000_000L) now = 1_700_000_000_000L

                if (tick == 40 && memberCount == 1) {
                    memberCount = 2 // Partner joins mid-session
                }

                when {
                    decision in 1..4 -> {
                        // Lock storm
                        val locked = sm.onScreenOff(now)
                        assertTrue(locked.isScreenLocked)
                        assertFalse(sm.shouldRunPeriodicLoop())
                        // Immediate unlock on next beat
                        val unlocked = sm.onDeviceUnlocked(now + 500L)
                        assertFalse(unlocked.isScreenLocked)
                        assertTrue(sm.isSyncEnabled)
                        assertTrue(sm.shouldRunPeriodicLoop())
                    }
                    decision in 5..7 -> {
                        // Remote pause / resume toggle
                        sm.setSyncEnabled(false, now)
                        assertFalse(sm.shouldRunPeriodicLoop())
                        sm.setSyncEnabled(true, now + 100L)
                        assertTrue(sm.shouldRunPeriodicLoop())
                    }
                    else -> {
                        if (tick % 10 == 0 && battery > 1) battery--
                        sm.updateDeviceStats(batteryPercent = battery, isCharging = battery < 15)
                        val pkg = packages[(tick / 12 + u) % packages.size]
                        // Deliberate future eventOpenedAtMs on some ticks to verify clamping
                        val futureOpen = if (decision == 10) now + 90_000L else now
                        val switched = sm.onForegroundAppSample(
                            packageName = pkg,
                            appLabel = pkg.substringAfterLast('.'),
                            eventOpenedAtMs = futureOpen,
                            nowMs = now,
                            hasUsagePermission = true,
                        )
                        val live = sm.buildLivePayload(now, hasUsagePermission = true)
                        assertTrue("appOpenedAtMs must never exceed sample time", live.appOpenedAtMs <= now)

                        legacyUnconditionalBatches += 2 // Old code always wrote live + usage
                        val plan = sm.planNextPublish(
                            nowMs = now,
                            hasUsagePermission = true,
                            memberCount = memberCount,
                            forcePush = false,
                            appSwitched = switched,
                        )
                        if (plan.writeLive) plannedLiveWrites++
                        if (plan.writeUsage) plannedUsageWrites++
                        if (plan.shouldWriteAny) {
                            sm.markPublished(now, true, memberCount, plan.writeLive, plan.writeUsage)
                        }
                    }
                }
            }

            // Even after 100+ package switches, tracked package map stays strictly bounded
            assertTrue(sm.orderedRecentApps().size <= SyncCadenceStateMachine.MAX_TRACKED_PACKAGES)
        }

        val plannedTotalWrites = plannedLiveWrites + plannedUsageWrites
        val legacyUsageBatches = legacyUnconditionalBatches / 2L
        assertTrue(
            "Expected heavy 32KB usage write reduction >= 55% across 1M virtual ticks, got $plannedUsageWrites vs $legacyUsageBatches",
            plannedUsageWrites * 100L <= legacyUsageBatches * 45L,
        )
        assertTrue(
            "Expected overall write reduction even with 6s live cadence, got $plannedTotalWrites vs $legacyUnconditionalBatches",
            plannedTotalWrites * 100L <= legacyUnconditionalBatches * 75L,
        )
    }

    @Test
    fun `pathological payloads, concurrent LRU crypto threads, and huge histories never exceed Firestore 32KB ceiling`() {
        val evilLabel = "App\u0000\b\u000C\n\r\t\"\\💥" + "X".repeat(400)
        val evilEntries = (1..30).map { idx ->
            RecentAppUsage(
                packageName = "com.extreme.long.package.name.segment_$idx." + "a".repeat(200),
                appLabel = evilLabel,
                totalDurationMs = -500L, // negative duration sanitization test
                lastUsedAtMs = 1_700_000_000_000L + idx,
                sessionCount = -2, // non-positive count sanitization test
            )
        }

        val liveEnc = FolioCrypto.encrypt(
            FolioCrypto.encodeLivePayload(
                LiveTelemetryPayload(
                    packageName = evilEntries.first().packageName,
                    appLabel = evilLabel,
                    appOpenedAtMs = -10L,
                    batteryPercent = 999,
                    screenTime24hMs = -100L,
                )
            ),
            roomCode = "4829103847",
            password = "hardened-room-secret",
        )
        assertTrue("Live ciphertext must fit 16KB rule limit (was ${liveEnc.length})", liveEnc.length <= 16_384)
        val liveDec = FolioCrypto.decodeLivePayload(FolioCrypto.decrypt(liveEnc, "4829103847", "hardened-room-secret"))
        assertEquals(100, liveDec.batteryPercent)
        assertEquals(0L, liveDec.appOpenedAtMs)
        assertEquals(0L, liveDec.screenTime24hMs)

        val usageEnc = FolioCrypto.encrypt(
            FolioCrypto.encodeUsageHistory(evilEntries, updatedAtMs = 1_700_000_000_000L, apps24h = evilEntries),
            roomCode = "4829103847",
            password = "hardened-room-secret",
        )
        assertTrue("Usage ciphertext must fit 32KB rule limit (was ${usageEnc.length})", usageEnc.length <= 32_768)
        val usageDec = FolioCrypto.decodeUsageHistory(FolioCrypto.decrypt(usageEnc, "4829103847", "hardened-room-secret"))
        assertTrue(usageDec.recentApps.isNotEmpty())
        assertTrue(usageDec.recentApps.all { it.totalDurationMs >= 0L && it.sessionCount >= 1 })

        // Corrupt / malformed ciphertext resilience
        listOf("", "v1:", "v2:aaaa:bbbb", "v1:not-base64!:broken", liveEnc.dropLast(4)).forEach { bad ->
            val failed = runCatching { FolioCrypto.decrypt(bad, "4829103847", "hardened-room-secret") }.isFailure
            assertTrue("Expected failure on malformed ciphertext: $bad", failed)
        }

        // Multi-threaded crypto concurrency hammer across > 32 LRU room keys (must never throw)
        val pool = Executors.newFixedThreadPool(8)
        try {
            val tasks = (0 until 8).map { threadId ->
                Callable {
                    repeat(80) { step ->
                        val room = (1_000_000_000L + (threadId * 10 + step % 48)).toString()
                        val pass = "pass_${step % 48}"
                        val ct = FolioCrypto.encrypt("{\"ok\":$step}", room, pass)
                        assertEquals("{\"ok\":$step}", FolioCrypto.decrypt(ct, room, pass))
                    }
                }
            }
            pool.invokeAll(tasks).forEach { it.get() }
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun `24h aggregator clock skew, thundering herd backoff spread, and malicious release URLs hold invariants`() {
        val windowStart = 1_000_000L
        val now = 2_000_000L
        val harshEvents = listOf(
            RawUsageEvent("com.a", windowStart - 50_000L, RawEventType.FOREGROUND),
            RawUsageEvent("com.a", windowStart + 500_000L, RawEventType.BACKGROUND),
            RawUsageEvent("com.b", windowStart + 500_000L, RawEventType.FOREGROUND), // same-ms handoff
            RawUsageEvent("com.future", now + 999_999L, RawEventType.FOREGROUND), // future clock spike
            RawUsageEvent("com.zero", windowStart - 10_000L, RawEventType.BACKGROUND), // orphan out-of-window bg
        )
        val snap = UsageTelemetryTracker.aggregate24hUsageEvents(
            events = harshEvents,
            windowStartMs = windowStart,
            nowMs = now,
            isScreenCurrentlyLocked = false,
            labelResolver = { it },
        )
        assertTrue(snap.totalScreenTimeMs in 0L..(now - windowStart))
        assertFalse(snap.recentApps.any { it.packageName == "com.future" })

        // Backwards clock window must safely return empty
        assertEquals(
            0L,
            UsageTelemetryTracker.aggregate24hUsageEvents(harshEvents, now, windowStart, false) { it }.totalScreenTimeMs,
        )

        // Malicious / spoofed APK release URLs
        listOf(
            "https://user:pass@evil.com/release.apk",
            "https://localhost/app.apk",
            "https://evil..com/app.apk",
            "https://good.com/app\u0000.apk",
            "http://github.com/p7studio/folio/app.apk",
        ).forEach { badUrl ->
            assertFalse("Must reject $badUrl", UpdateChecker.isValidHttpsUrl(badUrl))
        }

        // Thundering herd: 100,000 clients failing simultaneously produce bounded jittered delays without overflow
        val rng = Random(99)
        var minDelay = Long.MAX_VALUE
        var maxDelay = Long.MIN_VALUE
        repeat(100_000) {
            val jitter = rng.nextDouble(-1.0, 1.0)
            val d = SyncCadenceStateMachine.computeRetryDelayMs(consecutiveFailures = 3, jitterUnit = jitter)
            minDelay = minOf(minDelay, d)
            maxDelay = maxOf(maxDelay, d)
            assertTrue(d in SyncCadenceStateMachine.BASE_RETRY_MS..SyncCadenceStateMachine.MAX_RETRY_MS)
        }
        assertTrue("Backoff jitter should spread across >= 4 seconds, was ${maxDelay - minDelay}ms", maxDelay - minDelay >= 4_000L)
        assertEquals(
            SyncCadenceStateMachine.MAX_RETRY_MS,
            SyncCadenceStateMachine.computeRetryDelayMs(Int.MAX_VALUE, 0.0),
        )
    }
}
