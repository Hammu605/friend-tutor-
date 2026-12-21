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
    val presetModels: List<String>,
    val defaultDailyLimit: Int,
    val keyHint: String
) {
    GEMINI(
        displayName = "Google Gemini",
        defaultBaseUrl = "https://generativelanguage.googleapis.com",
        defaultModel = "gemini-2.5-flash",
        presetModels = listOf(
            "gemini-2.5-flash",
            "gemini-2.5-flash-lite",
            "gemini-2.5-pro",
            "gemini-3.5-flash-lite"
        ),
        defaultDailyLimit = 20,
        keyHint = "AIzaSy..."
    ),
    OPENAI(
        displayName = "OpenAI",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o-mini",
        presetModels = listOf("gpt-4o-mini", "gpt-4.1-mini", "gpt-4o"),
        defaultDailyLimit = 100,
        keyHint = "sk-..."
    ),
    GROQ(
        displayName = "Groq",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        defaultModel = "llama-3.1-8b-instant",
        presetModels = listOf("llama-3.1-8b-instant", "llama-3.3-70b-versatile", "gemma2-9b-it"),
        defaultDailyLimit = 100,
        keyHint = "gsk_..."
    ),
    OPENROUTER(
        displayName = "OpenRouter",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        defaultModel = "google/gemini-2.5-flash",
        presetModels = listOf(
            "google/gemini-2.5-flash",
            "openai/gpt-4o-mini",
            "meta-llama/llama-3.3-70b-instruct"
        ),
        defaultDailyLimit = 50,
        keyHint = "sk-or-v1-..."
    ),
    OPENAI_COMPAT(
        displayName = "Custom OpenAI",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o-mini",
        presetModels = emptyList(),
        defaultDailyLimit = 100,
        keyHint = "sk-..."
    )
}

enum class ApiKeyStatus(val label: String) {
    READY("Ready"),
    ACTIVE("Active"),
    QUOTA_HIT("Quota Hit"),
    ERROR("Error"),
    PAUSED("Paused")
}

data class AiApiKeyEntry(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val provider: AiProvider,
    val apiKey: String,
    val baseUrl: String,
    val model: String,
    val dailyLimit: Int = provider.defaultDailyLimit,
    val usedToday: Int = 0,
    val totalUsed: Int = 0,
    val lastResetDate: String = todayKey(),
    val status: ApiKeyStatus = ApiKeyStatus.READY,
    val exhaustedUntilMs: Long = 0L,
    val lastError: String? = null,
    val creditInfo: String? = null,
    val enabled: Boolean = true
) {
    val remainingToday: Int
        get() = (dailyLimit - usedToday).coerceAtLeast(0)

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
    val dailyLimit: Int = 20,
    val lastResetDate: String = todayKey(),
    val status: ApiKeyStatus = ApiKeyStatus.READY,
    val exhaustedUntilMs: Long = 0L,
    val lastError: String? = null,
    val enabled: Boolean = true
) {
    val remainingToday: Int
        get() = (dailyLimit - usedToday).coerceAtLeast(0)

    val isAvailableNow: Boolean
        get() = enabled && !(status == ApiKeyStatus.QUOTA_HIT && System.currentTimeMillis() < exhaustedUntilMs)
}

data class AiPoolSnapshot(
    val builtIn: BuiltInQuotaState = BuiltInQuotaState(),
    val keys: List<AiApiKeyEntry> = emptyList(),
    val autoRotateEnabled: Boolean = true,
    val activeSourceLabel: String = "App Default (AI Studio)",
    val lastSwitchMessage: String? = null
)

fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

private const val QUOTA_COOLDOWN_MS = 60L * 60L * 1000L // 1 hour auto-retry cooldown
private const val ERROR_COOLDOWN_MS = 2L * 60L * 1000L // 2 min cooldown so broken keys don't stall every reply

/**
 * Private device-local store for the multi-provider AI API fallback pool & daily quota tracker.
 * Automatically resets daily counts each morning and cycles across keys when quota errors hit.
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
        val builtInRaw = BuiltInQuotaState(
            usedToday = prefs.getInt("builtin_used_today", 0),
            totalUsed = prefs.getInt("builtin_total_used", 0),
            dailyLimit = prefs.getInt("builtin_daily_limit", 20).coerceAtLeast(1),
            lastResetDate = prefs.getString("builtin_reset_date", today).orEmpty().ifBlank { today },
            status = parseStatus(prefs.getString("builtin_status", null)),
            exhaustedUntilMs = prefs.getLong("builtin_exhausted_until", 0L),
            lastError = prefs.getString("builtin_last_error", null),
            enabled = prefs.getBoolean("builtin_enabled", true)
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
                        dailyLimit = o.optInt("dailyLimit", prov.defaultDailyLimit).coerceAtLeast(1),
                        usedToday = o.optInt("usedToday", 0).coerceAtLeast(0),
                        totalUsed = o.optInt("totalUsed", 0).coerceAtLeast(0),
                        lastResetDate = o.optString("lastResetDate").ifBlank { today },
                        status = parseStatus(o.optString("status")),
                        exhaustedUntilMs = o.optLong("exhaustedUntilMs", 0L),
                        lastError = o.optString("lastError").takeIf { it.isNotBlank() },
                        creditInfo = o.optString("creditInfo").takeIf { it.isNotBlank() },
                        enabled = o.optBoolean("enabled", true)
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
        } else if ((cur.status == ApiKeyStatus.QUOTA_HIT || cur.status == ApiKeyStatus.ERROR) && now >= cur.exhaustedUntilMs && cur.exhaustedUntilMs > 0L) {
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
        } else if ((cur.status == ApiKeyStatus.QUOTA_HIT || cur.status == ApiKeyStatus.ERROR) && now >= cur.exhaustedUntilMs && cur.exhaustedUntilMs > 0L && cur.enabled) {
            cur = cur.copy(status = ApiKeyStatus.READY, exhaustedUntilMs = 0L, lastError = null)
        }
        if (!cur.enabled) cur = cur.copy(status = ApiKeyStatus.PAUSED)
        return cur
    }

    private fun computeActiveLabel(builtIn: BuiltInQuotaState, keys: List<AiApiKeyEntry>): String {
        if (builtIn.isAvailableNow) return "App Default (AI Studio)"
        val next = keys.firstOrNull { it.isAvailableNow }
        return next?.let { "${it.label} (${it.provider.displayName})" } ?: "No active API key (add one below)"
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
                }
            )
        }
        prefs.edit()
            .putInt("builtin_used_today", snap.builtIn.usedToday)
            .putInt("builtin_total_used", snap.builtIn.totalUsed)
            .putInt("builtin_daily_limit", snap.builtIn.dailyLimit)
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
    fun setBuiltInDailyLimit(limit: Int) {
        val cur = _snapshot.value
        val b = cur.builtIn.copy(dailyLimit = limit.coerceIn(1, 100_000))
        val updated = cur.copy(builtIn = b)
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
        val b = if (isQuota) {
            cur.builtIn.copy(
                status = ApiKeyStatus.QUOTA_HIT,
                exhaustedUntilMs = System.currentTimeMillis() + QUOTA_COOLDOWN_MS,
                lastError = errorMsg.take(180)
            )
        } else {
            cur.builtIn.copy(
                status = ApiKeyStatus.ERROR,
                exhaustedUntilMs = System.currentTimeMillis() + ERROR_COOLDOWN_MS,
                lastError = errorMsg.take(180)
            )
        }
        val nextLabel = computeActiveLabel(b, cur.keys)
        val updated = cur.copy(
            builtIn = b,
            activeSourceLabel = nextLabel,
            lastSwitchMessage = if (isQuota) "AI Studio quota hit → switched to $nextLabel" else null
        )
        _snapshot.value = updated
        persist(updated)
    }

    @Synchronized
    fun addOrUpdateKey(entry: AiApiKeyEntry) {
        val cur = _snapshot.value
        val clean = entry.copy(
            label = entry.label.trim().ifBlank { entry.provider.displayName },
            apiKey = entry.apiKey.trim(),
            baseUrl = entry.baseUrl.trim().trimEnd('/').ifBlank { entry.provider.defaultBaseUrl },
            model = entry.model.trim().ifBlank { entry.provider.defaultModel },
            dailyLimit = entry.dailyLimit.coerceIn(1, 100_000),
            status = if (entry.enabled) ApiKeyStatus.READY else ApiKeyStatus.PAUSED
        )
        val exists = cur.keys.any { it.id == clean.id }
        val nextKeys = if (exists) cur.keys.map { if (it.id == clean.id) clean else it } else cur.keys + clean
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
    fun makeKeyPrimary(id: String) {
        val cur = _snapshot.value
        val idx = cur.keys.indexOfFirst { it.id == id }
        if (idx == -1) return
        val target = cur.keys[idx].copy(enabled = true, status = ApiKeyStatus.READY, exhaustedUntilMs = 0L, lastError = null)
        val reordered = listOf(target) + cur.keys.filterNot { it.id == id }
        val updated = cur.copy(
            builtIn = cur.builtIn.copy(enabled = false, status = ApiKeyStatus.PAUSED),
            keys = reordered,
            activeSourceLabel = computeActiveLabel(cur.builtIn.copy(enabled = false, status = ApiKeyStatus.PAUSED), reordered),
            lastSwitchMessage = "Using ${target.label} directly"
        )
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
        val nextKeys = cur.keys.map {
            if (it.id == id) {
                if (isQuota) {
                    it.copy(
                        status = ApiKeyStatus.QUOTA_HIT,
                        exhaustedUntilMs = System.currentTimeMillis() + QUOTA_COOLDOWN_MS,
                        lastError = errorMsg.take(180)
                    )
                } else {
                    it.copy(
                        status = ApiKeyStatus.ERROR,
                        exhaustedUntilMs = System.currentTimeMillis() + ERROR_COOLDOWN_MS,
                        lastError = errorMsg.take(180)
                    )
                }
            } else it
        }
        val nextLabel = computeActiveLabel(cur.builtIn, nextKeys)
        val updated = cur.copy(
            keys = nextKeys,
            activeSourceLabel = nextLabel,
            lastSwitchMessage = if (isQuota) "Quota hit → switched to $nextLabel" else null
        )
        _snapshot.value = updated
        persist(updated)
    }
}
