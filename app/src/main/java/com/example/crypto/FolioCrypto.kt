package com.example.crypto

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Collections
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Client-side AES-256-GCM encryption & domain-separated key derivation for Focus Room payloads.
 * Pure Kotlin + JCA implementation (works identically on Android API 24+ and JVM tests).
 */
@OptIn(ExperimentalEncodingApi::class)
object FolioCrypto {
    private const val VERSION_PREFIX = "v1:"
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val PBKDF2_ITERATIONS = 10_000
    private const val KEY_BITS = 256
    private const val MAX_KEY_CACHE_SIZE = 32
    private const val MAX_PACKAGE_CHARS = 160
    private const val MAX_LABEL_CHARS = 80
    private const val MAX_USAGE_JSON_BYTES = 21_500
    private val secureRandom = SecureRandom()
    private val keyCache: MutableMap<String, SecretKeySpec> = Collections.synchronizedMap(
        object : LinkedHashMap<String, SecretKeySpec>(MAX_KEY_CACHE_SIZE + 1, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SecretKeySpec>?): Boolean {
                return size > MAX_KEY_CACHE_SIZE
            }
        }
    )

    fun derivePassHash(roomCode: String, password: String): String {
        val input = "folio_auth_v2:${roomCode.trim()}:$password"
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun deriveEncryptionKey(roomCode: String, password: String): SecretKeySpec {
        val cacheKey = derivePassHash(roomCode, password)
        keyCache[cacheKey]?.let { return it }

        val salt = "folio_enc_v2:${roomCode.trim()}".toByteArray(StandardCharsets.UTF_8)
        val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val keyBytes = factory.generateSecret(spec).encoded
        val secretKey = SecretKeySpec(keyBytes, "AES")
        keyCache[cacheKey] = secretKey
        return secretKey
    }

    fun encrypt(plaintext: String, roomCode: String, password: String): String {
        val key = deriveEncryptionKey(roomCode, password)
        val iv = ByteArray(GCM_IV_BYTES)
        secureRandom.nextBytes(iv)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))

        val ivB64 = Base64.encode(iv)
        val ctB64 = Base64.encode(ciphertext)
        return "$VERSION_PREFIX$ivB64:$ctB64"
    }

    fun decrypt(encryptedPayload: String, roomCode: String, password: String): String {
        require(encryptedPayload.startsWith(VERSION_PREFIX)) { "Unsupported payload version" }
        val parts = encryptedPayload.removePrefix(VERSION_PREFIX).split(":")
        require(parts.size == 2) { "Malformed encrypted payload" }

        val iv = Base64.decode(parts[0])
        val ciphertext = Base64.decode(parts[1])
        require(iv.size == GCM_IV_BYTES) { "Invalid GCM IV length" }

        val key = deriveEncryptionKey(roomCode, password)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val plaintextBytes = cipher.doFinal(ciphertext)
        return String(plaintextBytes, StandardCharsets.UTF_8)
    }

    fun encodeLivePayload(payload: LiveTelemetryPayload): String {
        return buildString {
            append('{')
            append("\"packageName\":").append(jsonString(payload.packageName.take(MAX_PACKAGE_CHARS))).append(',')
            append("\"appLabel\":").append(jsonString(payload.appLabel.take(MAX_LABEL_CHARS))).append(',')
            append("\"appOpenedAtMs\":").append(payload.appOpenedAtMs.coerceAtLeast(0L)).append(',')
            append("\"isScreenLocked\":").append(payload.isScreenLocked).append(',')
            append("\"isInCall\":").append(payload.isInCall).append(',')
            append("\"syncPaused\":").append(payload.syncPaused).append(',')
            append("\"hasUsagePermission\":").append(payload.hasUsagePermission).append(',')
            append("\"batteryPercent\":").append(payload.batteryPercent.coerceIn(-1, 100)).append(',')
            append("\"isCharging\":").append(payload.isCharging).append(',')
            append("\"screenTime24hMs\":").append(payload.screenTime24hMs.coerceAtLeast(0L)).append(',')
            append("\"updatedAtMs\":").append(payload.updatedAtMs.coerceAtLeast(0L))
            append('}')
        }
    }

    fun decodeLivePayload(json: String): LiveTelemetryPayload {
        val map = parseFlatJsonObject(json)
        return LiveTelemetryPayload(
            packageName = (map["packageName"] ?: "").take(MAX_PACKAGE_CHARS),
            appLabel = (map["appLabel"] ?: "").take(MAX_LABEL_CHARS),
            appOpenedAtMs = (map["appOpenedAtMs"]?.toLongOrNull() ?: 0L).coerceAtLeast(0L),
            isScreenLocked = map["isScreenLocked"]?.toBooleanStrictOrNull() ?: false,
            isInCall = map["isInCall"]?.toBooleanStrictOrNull() ?: false,
            syncPaused = map["syncPaused"]?.toBooleanStrictOrNull() ?: false,
            hasUsagePermission = map["hasUsagePermission"]?.toBooleanStrictOrNull() ?: true,
            batteryPercent = (map["batteryPercent"]?.toIntOrNull() ?: -1).coerceIn(-1, 100),
            isCharging = map["isCharging"]?.toBooleanStrictOrNull() ?: false,
            screenTime24hMs = (map["screenTime24hMs"]?.toLongOrNull() ?: 0L).coerceAtLeast(0L),
            updatedAtMs = (map["updatedAtMs"]?.toLongOrNull() ?: 0L).coerceAtLeast(0L),
        )
    }

    fun encodeUsageHistory(
        entries: List<RecentAppUsage>,
        updatedAtMs: Long,
        screenTime24hMs: Long = entries.sumOf { it.totalDurationMs.coerceAtLeast(0L) },
        apps24h: List<RecentAppUsage> = emptyList(),
    ): String {
        val safeUpdated = updatedAtMs.coerceAtLeast(0L)
        val safeScreenTime = screenTime24hMs.coerceAtLeast(0L)
        for (limit in intArrayOf(30, 20, 12, 6, 3)) {
            val candidate = buildUsageJson(
                entries = entries.take(limit),
                updatedAtMs = safeUpdated,
                screenTime24hMs = safeScreenTime,
                apps24h = apps24h.take(limit),
            )
            if (candidate.toByteArray(StandardCharsets.UTF_8).size <= MAX_USAGE_JSON_BYTES) {
                return candidate
            }
        }
        return buildUsageJson(
            entries = entries.take(1),
            updatedAtMs = safeUpdated,
            screenTime24hMs = safeScreenTime,
            apps24h = apps24h.take(1),
        )
    }

    private fun buildUsageJson(
        entries: List<RecentAppUsage>,
        updatedAtMs: Long,
        screenTime24hMs: Long,
        apps24h: List<RecentAppUsage>,
    ): String {
        return buildString {
            append('{')
            append("\"updatedAtMs\":").append(updatedAtMs).append(',')
            append("\"screenTime24hMs\":").append(screenTime24hMs).append(',')
            append("\"recentApps\":")
            appendAppUsageArray(this, entries)
            append(",\"apps24h\":")
            appendAppUsageArray(this, apps24h)
            append('}')
        }
    }

    private fun appendAppUsageArray(sb: StringBuilder, entries: List<RecentAppUsage>) {
        sb.append('[')
        entries.forEachIndexed { idx, entry ->
            if (idx > 0) sb.append(',')
            sb.append('{')
            sb.append("\"packageName\":").append(jsonString(entry.packageName.take(MAX_PACKAGE_CHARS))).append(',')
            sb.append("\"appLabel\":").append(jsonString(entry.appLabel.take(MAX_LABEL_CHARS))).append(',')
            sb.append("\"totalDurationMs\":").append(entry.totalDurationMs.coerceAtLeast(0L)).append(',')
            sb.append("\"lastUsedAtMs\":").append(entry.lastUsedAtMs.coerceAtLeast(0L)).append(',')
            sb.append("\"sessionCount\":").append(entry.sessionCount.coerceAtLeast(1))
            sb.append('}')
        }
        sb.append(']')
    }

    fun decodeUsageHistory(json: String): UsageHistoryPayload {
        val updatedMatch = Regex("\"updatedAtMs\"\\s*:\\s*(-?\\d+)").find(json)
        val updatedAtMs = updatedMatch?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
        val screenTimeMatch = Regex("\"screenTime24hMs\"\\s*:\\s*(-?\\d+)").find(json)
        val parsedScreenTime = screenTimeMatch?.groupValues?.getOrNull(1)?.toLongOrNull()

        val recentBody = extractJsonArrayBody(json, "recentApps")
        val recentList = parseAppUsageList(recentBody).sortedByDescending { it.lastUsedAtMs }

        val apps24hBody = extractJsonArrayBody(json, "apps24h")
        val apps24hList = parseAppUsageList(apps24hBody).sortedByDescending { it.totalDurationMs }

        return UsageHistoryPayload(
            updatedAtMs = updatedAtMs,
            screenTime24hMs = parsedScreenTime ?: recentList.sumOf { it.totalDurationMs },
            recentApps = recentList,
            apps24h = apps24hList,
        )
    }

    private fun parseAppUsageList(arrayBody: String?): List<RecentAppUsage> {
        if (arrayBody.isNullOrBlank()) return emptyList()
        return splitTopLevelObjects(arrayBody).mapNotNull { objStr ->
            val m = parseFlatJsonObject(objStr)
            val pkg = m["packageName"] ?: return@mapNotNull null
            RecentAppUsage(
                packageName = pkg,
                appLabel = m["appLabel"] ?: pkg,
                totalDurationMs = m["totalDurationMs"]?.toLongOrNull() ?: 0L,
                lastUsedAtMs = m["lastUsedAtMs"]?.toLongOrNull() ?: 0L,
                sessionCount = m["sessionCount"]?.toIntOrNull() ?: 1,
            )
        }
    }

    private fun extractJsonArrayBody(json: String, fieldName: String): String? {
        val keyRegex = Regex("\"${Regex.escape(fieldName)}\"\\s*:\\s*\\[")
        val match = keyRegex.find(json) ?: return null
        val openBracketIdx = match.range.last
        var depth = 0
        var inQuotes = false
        var escape = false
        for (i in openBracketIdx until json.length) {
            val c = json[i]
            if (escape) {
                escape = false
                continue
            }
            if (c == '\\' && inQuotes) {
                escape = true
                continue
            }
            if (c == '"') {
                inQuotes = !inQuotes
                continue
            }
            if (!inQuotes) {
                if (c == '[') depth++
                else if (c == ']') {
                    depth--
                    if (depth == 0) {
                        return json.substring(openBracketIdx + 1, i)
                    }
                }
            }
        }
        return null
    }

    private fun jsonString(value: String): String {
        val sb = StringBuilder(value.length + 2)
        sb.append('"')
        value.forEach { ch ->
            when {
                ch == '\\' -> sb.append("\\\\")
                ch == '"' -> sb.append("\\\"")
                ch == '\b' -> sb.append("\\b")
                ch == '\u000C' -> sb.append("\\f")
                ch == '\n' -> sb.append("\\n")
                ch == '\r' -> sb.append("\\r")
                ch == '\t' -> sb.append("\\t")
                ch.code < 0x20 -> sb.append("\\u%04x".format(ch.code))
                else -> sb.append(ch)
            }
        }
        sb.append('"')
        return sb.toString()
    }

    private fun splitTopLevelObjects(body: String): List<String> {
        val result = mutableListOf<String>()
        var depth = 0
        var inQuotes = false
        var escape = false
        var start = -1
        for (i in body.indices) {
            val c = body[i]
            if (escape) {
                escape = false
                continue
            }
            if (c == '\\' && inQuotes) {
                escape = true
                continue
            }
            if (c == '"') {
                inQuotes = !inQuotes
                continue
            }
            if (!inQuotes) {
                if (c == '{') {
                    if (depth == 0) start = i
                    depth++
                } else if (c == '}') {
                    depth--
                    if (depth == 0 && start >= 0) {
                        result.add(body.substring(start, i + 1))
                        start = -1
                    }
                }
            }
        }
        return result
    }

    private fun parseFlatJsonObject(json: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        var i = 0
        val n = json.length
        while (i < n) {
            if (json[i] == '"') {
                val (key, afterKey) = readJsonString(json, i)
                i = afterKey
                while (i < n && json[i] != ':') i++
                i++ // skip ':'
                while (i < n && json[i].isWhitespace()) i++
                if (i < n) {
                    if (json[i] == '"') {
                        val (value, afterVal) = readJsonString(json, i)
                        map[key] = value
                        i = afterVal
                    } else {
                        val start = i
                        while (i < n && json[i] != ',' && json[i] != '}') i++
                        map[key] = json.substring(start, i).trim()
                    }
                }
            } else {
                i++
            }
        }
        return map
    }

    private fun readJsonString(src: String, startQuoteIdx: Int): Pair<String, Int> {
        val sb = StringBuilder()
        var i = startQuoteIdx + 1
        while (i < src.length) {
            val c = src[i]
            if (c == '\\' && i + 1 < src.length) {
                when (val next = src[i + 1]) {
                    '\\' -> sb.append('\\')
                    '"' -> sb.append('"')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    else -> sb.append(next)
                }
                i += 2
            } else if (c == '"') {
                return sb.toString() to (i + 1)
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString() to src.length
    }
}

data class LiveTelemetryPayload(
    val packageName: String = "",
    val appLabel: String = "",
    val appOpenedAtMs: Long = 0L,
    val isScreenLocked: Boolean = false,
    val isInCall: Boolean = false,
    val syncPaused: Boolean = false,
    val hasUsagePermission: Boolean = true,
    val batteryPercent: Int = -1,
    val isCharging: Boolean = false,
    val screenTime24hMs: Long = 0L,
    val updatedAtMs: Long = 0L,
)

data class RecentAppUsage(
    val packageName: String,
    val appLabel: String,
    val totalDurationMs: Long,
    val lastUsedAtMs: Long,
    val sessionCount: Int = 1,
)

data class UsageHistoryPayload(
    val updatedAtMs: Long = 0L,
    val screenTime24hMs: Long = 0L,
    val recentApps: List<RecentAppUsage> = emptyList(),
    val apps24h: List<RecentAppUsage> = emptyList(),
)
