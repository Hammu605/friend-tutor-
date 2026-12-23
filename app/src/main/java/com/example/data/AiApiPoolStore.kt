package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class AiProvider(
    val displayName: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val keyHint: String
) {
    GEMINI(
        displayName = "Google Gemini",
        defaultBaseUrl = "https://generativelanguage.googleapis.com",
        defaultModel = "gemini-2.5-flash",
        keyHint = "AIzaSy..."
    ),
    OPENROUTER(
        displayName = "OpenRouter",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        defaultModel = "meta-llama/llama-3.3-70b-instruct:free",
        keyHint = "sk-or-v1-..."
    ),
    OPENAI(
        displayName = "OpenAI",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o-mini",
        keyHint = "sk-..."
    ),
    GROQ(
        displayName = "Groq",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        defaultModel = "llama-3.3-70b-versatile",
        keyHint = "gsk_..."
    ),
    OPENAI_COMPAT(
        displayName = "Custom OpenAI",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o-mini",
        keyHint = "sk-..."
    )
}

enum class ApiKeyStatus(val label: String) {
    READY("Ready"),
    ACTIVE("Active"),
    QUOTA_HIT("Limit Hit"),
    ERROR("Error"),
    PAUSED("Paused")
}

private val SERVER_LIMIT_REGEX = Regex("""limit[:\s=]+(\d+)""", RegexOption.IGNORE_CASE)
private val RETRY_DURATION_REGEX = Regex(
    """retry in\s+(?:(\d+)h)?(?:(\d+)m)?(?:(\d+(?:\.\d+)?)s)?""",
    RegexOption.IGNORE_CASE
)

private fun parseServerLimit(errorMsg: String): Int? =
    SERVER_LIMIT_REGEX.find(errorMsg)?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }

private fun parseRetryDurationMs(errorMsg: String): Long? {
    val m = RETRY_DURATION_REGEX.find(errorMsg) ?: return null
    val hours = m.groupValues.getOrNull(1)?.toLongOrNull() ?: 0L
    val mins = m.groupValues.getOrNull(2)?.toLongOrNull() ?: 0L
    val secs = m.groupValues.getOrNull(3)?.toDoubleOrNull()?.toLong() ?: 0L
    val totalMs = ((hours * 3600L) + (mins * 60L) + secs) * 1000L
    return totalMs.takeIf { it > 0L }
}

fun formatCooldownRemaining(exhaustedUntilMs: Long): String? {
    val diffMs = exhaustedUntilMs - System.currentTimeMillis()
    if (diffMs <= 0L) return null
    val totalSec = diffMs / 1000L
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    return when {
        hours > 0 -> "Resets in ${hours}h ${mins}m"
        mins > 0 -> "Resets in ${mins}m"
        else -> "Resets in <1m"
    }
}

data class AiApiKeyEntry(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val provider: AiProvider,
    val apiKey: String,
    val baseUrl: String,
    val model: String,
    /** 0 means Auto-detect from real server responses (never a fake hardcoded limit). */
    val dailyLimit: Int = 0,
    val usedToday: Int = 0,
    val totalUsed: Int = 0,
    val lastResetDate: String = todayKey(),
    val status: ApiKeyStatus = ApiKeyStatus.READY,
    val exhaustedUntilMs: Long = 0L,
    val lastError: String? = null,
    val creditInfo: String? = null,
    val enabled: Boolean = true,
    val limitFromServer: Boolean = false
) {
    val hasKnownLimit: Boolean
        get() = dailyLimit > 0

    val remainingToday: Int?
        get() = if (dailyLimit > 0) (dailyLimit - usedToday).coerceAtLeast(0) else null

    val usedPercent: Int?
        get() = if (dailyLimit > 0) ((usedToday.toFloat() / dailyLimit.toFloat()) * 100f).toInt().coerceIn(0, 100) else null

    val remainingPercent: Int?
        get() = usedPercent?.let { (100 - it).coerceIn(0, 100) }

    val isAvailableNow: Boolean
        get() {
            if (!enabled || apiKey.isBlank()) return false
            val now = System.currentTimeMillis()
            if ((status == ApiKeyStatus.QUOTA_HIT || status == ApiKeyStatus.ERROR) && now < exhaustedUntilMs) {
                return false
            }
            if (dailyLimit > 0 && usedToday >= dailyLimit && now < exhaustedUntilMs) {
                return false
            }
            return true
        }

    fun maskedKey(): String {
        val k = apiKey.trim()
        if (k.length <= 8) return "••••••••"
        return "${k.take(4)}••••${k.takeLast(4)}"
    }
}

data class BuiltInQuotaState(
    val usedToday: Int = 0,
    val totalUsed: Int = 0,
    /** 0 means Auto-detect real server cap (only populated when server returns a real limit). */
    val dailyLimit: Int = 0,
    val lastResetDate: String = todayKey(),
    val status: ApiKeyStatus = ApiKeyStatus.READY,
    val exhaustedUntilMs: Long = 0L,
    val lastError: String? = null,
    val enabled: Boolean = true,
    val limitFromServer: Boolean = false
) {
    val hasKnownLimit: Boolean
        get() = dailyLimit > 0

    val remainingToday: Int?
        get() = if (dailyLimit > 0) (dailyLimit - usedToday).coerceAtLeast(0) else null

    val usedPercent: Int?
        get() = if (dailyLimit > 0) ((usedToday.toFloat() / dailyLimit.toFloat()) * 100f).toInt().coerceIn(0, 100) else null

    val remainingPercent: Int?
        get() = usedPercent?.let { (100 - it).coerceIn(0, 100) }

    val isAvailableNow: Boolean
        get() = enabled && !((status == ApiKeyStatus.QUOTA_HIT || status == ApiKeyStatus.ERROR) && System.currentTimeMillis() < exhaustedUntilMs)
}

data class AiPoolSnapshot(
    val builtIn: BuiltInQuotaState = BuiltInQuotaState(),
    val keys: List<AiApiKeyEntry> = emptyList(),
    val autoRotateEnabled: Boolean = true,
    val activeSourceLabel: String = "App Default (AI Studio)",
    val lastSwitchMessage: String? = null
) {
    val totalUsedToday: Int
        get() = (if (builtIn.enabled) builtIn.usedToday else 0) +
            keys.filter { it.enabled }.sumOf { it.usedToday }

    val totalCallsAllTime: Int
        get() = builtIn.totalUsed + keys.sumOf { it.totalUsed }

    val totalEnabledSources: Int
        get() = (if (builtIn.enabled) 1 else 0) + keys.count { it.enabled }

    val readySourcesCount: Int
        get() = (if (builtIn.isAvailableNow) 1 else 0) + keys.count { it.isAvailableNow }

    /**
     * Real percentage ONLY when every enabled source has a real server-reported or user-entered limit.
     * Returns null when server hasn't reported a numeric cap (never shows fake percentages).
     */
    val knownTotalDailyLimit: Int
        get() = (if (builtIn.enabled && builtIn.dailyLimit > 0) builtIn.dailyLimit else 0) +
            keys.filter { it.enabled && it.dailyLimit > 0 }.sumOf { it.dailyLimit }

    val hasCompleteKnownLimit: Boolean
        get() {
            val enabledBuiltInOk = !builtIn.enabled || builtIn.dailyLimit > 0
            val enabledKeysOk = keys.filter { it.enabled }.all { it.dailyLimit > 0 }
            return totalEnabledSources > 0 && enabledBuiltInOk && enabledKeysOk && knownTotalDailyLimit > 0
        }

    val totalUsedPercent: Int?
        get() = if (hasCompleteKnownLimit) {
            ((totalUsedToday.toFloat() / knownTotalDailyLimit.toFloat()) * 100f).toInt().coerceIn(0, 100)
        } else null

    val totalRemainingPercent: Int?
        get() = totalUsedPercent?.let { (100 - it).coerceIn(0, 100) }
}

fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

private const val DEFAULT_QUOTA_COOLDOWN_MS = 60L * 60L * 1000L
private const val ERROR_COOLDOWN_MS = 2L * 60L * 1000L

/**
 * Device-local store tracking real API usage, real server-reported limits & reset timers
 * (parsed directly from HTTP 429 / Gemini QuotaExceeded responses), and automatic key rotation.
 * Never fabricates hardcoded 20/day limits.
 */
class AiApiPoolStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        "linguaspark_ai_pool_prefs",
        Context.MODE_PRIVATE
    )

    private val _snapshot = MutableStateFlow(loadAndNormalize())
    val snapshot: StateFlow<AiPoolSnapshot> = _snapshot.asStateFlow()

    private fun loadAndNormalize(): AiPoolSnapshot {
        val today = todayKey()
        val now = System.currentTimeMillis()
        val savedLimitFromServer = prefs.getBoolean("builtin_limit_from_server", false)
        val rawSavedLimit = prefs.getInt("builtin_daily_limit", 0)
        // Automatically migrate away from old hardcoded fake 20-limit default
        val cleanBuiltInLimit = if (savedLimitFromServer) rawSavedLimit.coerceAtLeast(0) else 0

        val builtInRaw = BuiltInQuotaState(
            usedToday = prefs.getInt("builtin_used_today", 0),
            totalUsed = prefs.getInt("builtin_total_used", 0),
            dailyLimit = cleanBuiltInLimit,
            lastResetDate = prefs.getString("builtin_reset_date", today).orEmpty().ifBlank { today },
            status = parseStatus(prefs.getString("builtin_status", null)),
            exhaustedUntilMs = prefs.getLong("builtin_exhausted_until", 0L),
            lastError = prefs.getString("builtin_last_error", null),
            enabled = prefs.getBoolean("builtin_enabled", true),
            limitFromServer = savedLimitFromServer
        )
        val builtIn = normalizeBuiltIn(builtInRaw, today, now)

        val keysJson = prefs.getString("external_keys_json", "[]").orEmpty()
        val keys = runCatching {
            val arr = JSONArray(keysJson)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val prov = AiProvider.entries.firstOrNull { it.name == o.optString("provider") }
                        ?: AiProvider.GEMINI
                    val entry = AiApiKeyEntry(
                        id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                        label = o.optString("label").ifBlank { prov.displayName },
                        provider = prov,
                        apiKey = o.optString("apiKey"),
                        baseUrl = o.optString("baseUrl").ifBlank { prov.defaultBaseUrl },
                        model = o.optString("model").ifBlank { prov.defaultModel },
                        dailyLimit = o.optInt("dailyLimit", 0).coerceAtLeast(0),
                        usedToday = o.optInt("usedToday", 0).coerceAtLeast(0),
                        totalUsed = o.optInt("totalUsed", 0).coerceAtLeast(0),
                        lastResetDate = o.optString("lastResetDate").ifBlank { today },
                        status = parseStatus(o.optString("status")),
                        exhaustedUntilMs = o.optLong("exhaustedUntilMs", 0L),
                        lastError = o.optString("lastError").takeIf { it.isNotBlank() },
                        creditInfo = o.optString("creditInfo").takeIf { it.isNotBlank() },
                        enabled = o.optBoolean("enabled", true),
                        limitFromServer = o.optBoolean("limitFromServer", false)
                    )
                    add(normalizeEntry(entry, today, now))
                }
            }
        }.getOrDefault(emptyList())

        val autoRotate = prefs.getBoolean("auto_rotate_enabled", true)
        val activeLabel = computeActiveLabel(builtIn, keys)
        return AiPoolSnapshot(
            builtIn = builtIn,
            keys = keys,
            autoRotateEnabled = autoRotate,
            activeSourceLabel = activeLabel
        )
    }

    private fun parseStatus(raw: String?): ApiKeyStatus =
        ApiKeyStatus.entries.firstOrNull { it.name == raw } ?: ApiKeyStatus.READY

    private fun normalizeBuiltIn(b: BuiltInQuotaState, today: String, now: Long): BuiltInQuotaState {
        var cur = b
        if (cur.lastResetDate != today) {
            cur = cur.copy(usedToday = 0, lastResetDate = today, status = ApiKeyStatus.READY, exhaustedUntilMs = 0L, lastError = null)
        } else if ((cur.status == ApiKeyStatus.QUOTA_HIT || cur.status == ApiKeyStatus.ERROR) && now >= cur.exhaustedUntilMs) {
            cur = cur.copy(status = ApiKeyStatus.READY, exhaustedUntilMs = 0L, lastError = null)
        }
        return cur
    }

    private fun normalizeEntry(e: AiApiKeyEntry, today: String, now: Long): AiApiKeyEntry {
        var cur = e
        if (cur.lastResetDate != today) {
            cur = cur.copy(
                usedToday = 0,
                lastResetDate = today,
                status = if (cur.enabled) ApiKeyStatus.READY else ApiKeyStatus.PAUSED,
                exhaustedUntilMs = 0L,
                lastError = null
            )
        } else if ((cur.status == ApiKeyStatus.QUOTA_HIT || cur.status == ApiKeyStatus.ERROR) && now >= cur.exhaustedUntilMs && cur.enabled) {
            cur = cur.copy(status = ApiKeyStatus.READY, exhaustedUntilMs = 0L, lastError = null)
        }
        if (!cur.enabled) cur = cur.copy(status = ApiKeyStatus.PAUSED)
        return cur
    }

    private fun computeActiveLabel(builtIn: BuiltInQuotaState, keys: List<AiApiKeyEntry>): String {
        if (builtIn.isAvailableNow) return "App Default (AI Studio)"
        val next = keys.firstOrNull { it.isAvailableNow }
        return next?.let { "${it.label} (${it.provider.displayName})" } ?: "All sources cooling down"
    }

    private fun persist(snap: AiPoolSnapshot) {
        val arr = JSONArray()
        snap.keys.forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("label", e.label)
                    put("provider", e.provider.name)
                    put("apiKey", e.apiKey)
                    put("baseUrl", e.baseUrl)
                    put("model", e.model)
                    put("dailyLimit", e.dailyLimit)
                    put("usedToday", e.usedToday)
                    put("totalUsed", e.totalUsed)
                    put("lastResetDate", e.lastResetDate)
                    put("status", e.status.name)
                    put("exhaustedUntilMs", e.exhaustedUntilMs)
                    if (!e.lastError.isNullOrBlank()) put("lastError", e.lastError)
                    if (!e.creditInfo.isNullOrBlank()) put("creditInfo", e.creditInfo)
                    put("enabled", e.enabled)
                    put("limitFromServer", e.limitFromServer)
                }
            )
        }
        prefs.edit()
            .putInt("builtin_used_today", snap.builtIn.usedToday)
            .putInt("builtin_total_used", snap.builtIn.totalUsed)
            .putInt("builtin_daily_limit", snap.builtIn.dailyLimit)
            .putBoolean("builtin_limit_from_server", snap.builtIn.limitFromServer)
            .putString("builtin_reset_date", snap.builtIn.lastResetDate)
            .putString("builtin_status", snap.builtIn.status.name)
            .putLong("builtin_exhausted_until", snap.builtIn.exhaustedUntilMs)
            .putString("builtin_last_error", snap.builtIn.lastError)
            .putBoolean("builtin_enabled", snap.builtIn.enabled)
            .putBoolean("auto_rotate_enabled", snap.autoRotateEnabled)
            .putString("external_keys_json", arr.toString())
            .apply()
    }

    @Synchronized
    fun refreshNow(): AiPoolSnapshot {
        val today = todayKey()
        val now = System.currentTimeMillis()
        val cur = _snapshot.value
        val b = normalizeBuiltIn(cur.builtIn, today, now)
        val ks = cur.keys.map { normalizeEntry(it, today, now) }
        val updated = cur.copy(builtIn = b, keys = ks, activeSourceLabel = computeActiveLabel(b, ks))
        _snapshot.value = updated
        return updated
    }

    @Synchronized
    fun setAutoRotateEnabled(enabled: Boolean) {
        val updated = _snapshot.value.copy(autoRotateEnabled = enabled)
        _snapshot.value = updated
        persist(updated)
    }

    @Synchronized
    fun setBuiltInEnabled(enabled: Boolean) {
        val cur = _snapshot.value
        val b = cur.builtIn.copy(
            enabled = enabled,
            status = if (!enabled) ApiKeyStatus.PAUSED else ApiKeyStatus.READY
        )
        val updated = cur.copy(builtIn = b, activeSourceLabel = computeActiveLabel(b, cur.keys))
        _snapshot.value = updated
        persist(updated)
    }

    @Synchronized
    fun resetBuiltInQuota() {
        val cur = _snapshot.value
        val b = cur.builtIn.copy(
            usedToday = 0,
            lastResetDate = todayKey(),
            status = if (cur.builtIn.enabled) ApiKeyStatus.READY else ApiKeyStatus.PAUSED,
            exhaustedUntilMs = 0L,
            lastError = null
        )
        val updated = cur.copy(builtIn = b, activeSourceLabel = computeActiveLabel(b, cur.keys), lastSwitchMessage = null)
        _snapshot.value = updated
        persist(updated)
    }

    @Synchronized
    fun recordBuiltInSuccess() {
        val cur = refreshNow()
        val b = cur.builtIn.copy(
            usedToday = cur.builtIn.usedToday + 1,
            totalUsed = cur.builtIn.totalUsed + 1,
            status = ApiKeyStatus.ACTIVE,
            lastError = null
        )
        val updated = cur.copy(builtIn = b, activeSourceLabel = "App Default (AI Studio)")
        _snapshot.value = updated
        persist(updated)
    }

    @Synchronized
    fun recordBuiltInFailure(isQuota: Boolean, errorMsg: String) {
        val cur = refreshNow()
        val realLimit = if (isQuota) parseServerLimit(errorMsg) else null
        val realCooldownMs = if (isQuota) parseRetryDurationMs(errorMsg) ?: DEFAULT_QUOTA_COOLDOWN_MS else 0L
        val b = if (isQuota) {
            cur.builtIn.copy(
                dailyLimit = realLimit ?: cur.builtIn.dailyLimit,
                limitFromServer = realLimit != null || cur.builtIn.limitFromServer,
                status = ApiKeyStatus.QUOTA_HIT,
                exhaustedUntilMs = System.currentTimeMillis() + realCooldownMs,
                lastError = errorMsg.take(220)
            )
        } else {
            cur.builtIn.copy(
                status = ApiKeyStatus.ERROR,
                exhaustedUntilMs = System.currentTimeMillis() + ERROR_COOLDOWN_MS,
                lastError = errorMsg.take(220)
            )
        }
        val nextLabel = computeActiveLabel(b, cur.keys)
        val updated = cur.copy(
            builtIn = b,
            activeSourceLabel = nextLabel,
            lastSwitchMessage = if (isQuota) "AI Studio limit hit → switched to $nextLabel" else "AI Studio error (2m cooldown) → switched to $nextLabel"
        )
        _snapshot.value = updated
        persist(updated)
    }

    @Synchronized
    fun addOrUpdateKey(entry: AiApiKeyEntry) {
        val cur = _snapshot.value
        val existing = cur.keys.firstOrNull { it.id == entry.id }
        val clean = entry.copy(
            label = entry.label.trim().ifBlank { entry.provider.displayName },
            apiKey = entry.apiKey.trim(),
            baseUrl = entry.baseUrl.trim().trimEnd('/').ifBlank { entry.provider.defaultBaseUrl },
            model = entry.model.trim().ifBlank { entry.provider.defaultModel },
            dailyLimit = entry.dailyLimit.coerceIn(0, 100_000),
            usedToday = existing?.usedToday ?: entry.usedToday,
            totalUsed = existing?.totalUsed ?: entry.totalUsed,
            lastResetDate = existing?.lastResetDate ?: entry.lastResetDate,
            creditInfo = existing?.creditInfo ?: entry.creditInfo,
            limitFromServer = existing?.limitFromServer ?: entry.limitFromServer,
            exhaustedUntilMs = 0L,
            lastError = null,
            enabled = existing?.enabled ?: entry.enabled,
            status = if (existing?.enabled ?: entry.enabled) ApiKeyStatus.READY else ApiKeyStatus.PAUSED
        )
        val nextKeys = if (existing != null) cur.keys.map { if (it.id == clean.id) clean else it } else cur.keys + clean
        val updated = cur.copy(keys = nextKeys, activeSourceLabel = computeActiveLabel(cur.builtIn, nextKeys))
        _snapshot.value = updated
        persist(updated)
    }

    @Synchronized
    fun deleteKey(id: String) {
        val cur = _snapshot.value
        val nextKeys = cur.keys.filterNot { it.id == id }
        val updated = cur.copy(keys = nextKeys, activeSourceLabel = computeActiveLabel(cur.builtIn, nextKeys))
        _snapshot.value = updated
        persist(updated)
    }

    @Synchronized
    fun toggleKeyEnabled(id: String, enabled: Boolean) {
        val cur = _snapshot.value
        val nextKeys = cur.keys.map {
            if (it.id == id) {
                it.copy(
                    enabled = enabled,
                    status = if (enabled) ApiKeyStatus.READY else ApiKeyStatus.PAUSED
                )
            } else it
        }
        val updated = cur.copy(keys = nextKeys, activeSourceLabel = computeActiveLabel(cur.builtIn, nextKeys))
        _snapshot.value = updated
        persist(updated)
    }

    @Synchronized
    fun moveKey(id: String, moveUp: Boolean) {
        val cur = _snapshot.value
        val idx = cur.keys.indexOfFirst { it.id == id }
        if (idx == -1) return
        val target = if (moveUp) idx - 1 else idx + 1
        if (target !in cur.keys.indices) return
        val mutable = cur.keys.toMutableList()
        val item = mutable.removeAt(idx)
        mutable.add(target, item)
        val updated = cur.copy(keys = mutable, activeSourceLabel = computeActiveLabel(cur.builtIn, mutable))
        _snapshot.value = updated
        persist(updated)
    }

    @Synchronized
    fun resetKeyQuota(id: String) {
        val cur = _snapshot.value
        val nextKeys = cur.keys.map {
            if (it.id == id) {
                it.copy(
                    usedToday = 0,
                    lastResetDate = todayKey(),
                    status = if (it.enabled) ApiKeyStatus.READY else ApiKeyStatus.PAUSED,
                    exhaustedUntilMs = 0L,
                    lastError = null
                )
            } else it
        }
        val updated = cur.copy(keys = nextKeys, activeSourceLabel = computeActiveLabel(cur.builtIn, nextKeys), lastSwitchMessage = null)
        _snapshot.value = updated
        persist(updated)
    }

    @Synchronized
    fun updateKeyCredits(id: String, creditInfo: String?) {
        val cur = _snapshot.value
        val nextKeys = cur.keys.map {
            if (it.id == id) it.copy(creditInfo = creditInfo) else it
        }
        val updated = cur.copy(keys = nextKeys)
        _snapshot.value = updated
        persist(updated)
    }

    @Synchronized
    fun recordKeySuccess(id: String) {
        val cur = refreshNow()
        val nextKeys = cur.keys.map {
            if (it.id == id) {
                it.copy(
                    usedToday = it.usedToday + 1,
                    totalUsed = it.totalUsed + 1,
                    status = ApiKeyStatus.ACTIVE,
                    lastError = null
                )
            } else it
        }
        val active = nextKeys.firstOrNull { it.id == id }
        val updated = cur.copy(
            keys = nextKeys,
            activeSourceLabel = active?.let { "${it.label} (${it.provider.displayName})" } ?: cur.activeSourceLabel
        )
        _snapshot.value = updated
        persist(updated)
    }

    @Synchronized
    fun recordKeyFailure(id: String, isQuota: Boolean, errorMsg: String) {
        val cur = refreshNow()
        val realLimit = if (isQuota) parseServerLimit(errorMsg) else null
        val realCooldownMs = if (isQuota) parseRetryDurationMs(errorMsg) ?: DEFAULT_QUOTA_COOLDOWN_MS else 0L
        val nextKeys = cur.keys.map {
            if (it.id == id) {
                if (isQuota) {
                    it.copy(
                        dailyLimit = realLimit ?: it.dailyLimit,
                        limitFromServer = realLimit != null || it.limitFromServer,
                        status = ApiKeyStatus.QUOTA_HIT,
                        exhaustedUntilMs = System.currentTimeMillis() + realCooldownMs,
                        lastError = errorMsg.take(220)
                    )
                } else {
                    it.copy(
                        status = ApiKeyStatus.ERROR,
                        exhaustedUntilMs = System.currentTimeMillis() + ERROR_COOLDOWN_MS,
                        lastError = errorMsg.take(220)
                    )
                }
            } else it
        }
        val nextLabel = computeActiveLabel(cur.builtIn, nextKeys)
        val updated = cur.copy(
            keys = nextKeys,
            activeSourceLabel = nextLabel,
            lastSwitchMessage = if (isQuota) "API limit hit → switched to $nextLabel" else "Key error (2m cooldown) → switched to $nextLabel"
        )
        _snapshot.value = updated
        persist(updated)
    }
}
