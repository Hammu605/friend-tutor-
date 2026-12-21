package com.example.data

import android.graphics.Bitmap
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

class ExternalAiException(
    val httpCode: Int,
    val isQuotaError: Boolean,
    override val message: String
) : Exception(message)

/**
 * Direct HTTPS REST client for user-configured external AI keys (matching english-tutor):
 * - Google Gemini REST API (low-latency thinkingConfig, text/JSON/vision/audio, listModels)
 * - OpenAI, Groq, OpenRouter, and Custom OpenAI-compatible HTTPS endpoints (history, vision, listModels)
 */
class ExternalAiClient {

    /**
     * Validates that a custom endpoint uses HTTPS and does not target local/private network addresses.
     */
    fun validateSecureBaseUrl(rawUrl: String): String {
        val clean = rawUrl.trim().trimEnd('/').removeSuffix("/chat/completions")
        val uri = runCatching { URI(clean) }.getOrNull()
            ?: throw IllegalArgumentException("Invalid API URL format.")
        require(uri.scheme.equals("https", ignoreCase = true)) {
            "API endpoint must start with https://"
        }
        val host = uri.host?.lowercase().orEmpty()
        require(host.isNotBlank()) { "API endpoint host is missing." }
        val forbidden = host == "localhost" ||
            host == "127.0.0.1" ||
            host == "::1" ||
            host.startsWith("10.") ||
            host.startsWith("192.168.") ||
            host.startsWith("169.254.") ||
            Regex("^172\\.(1[6-9]|2\\d|3[01])\\.").containsMatchIn(host)
        require(!forbidden) { "Local or private network URLs are not allowed." }
        return clean
    }

    /**
     * Fetches live available models for the selected provider using the user's API key (like english-tutor).
     */
    suspend fun listModels(
        provider: AiProvider,
        apiKey: String,
        baseUrl: String
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        val key = apiKey.trim()
        if (key.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Enter API key first."))
        val base = runCatching { validateSecureBaseUrl(baseUrl.ifBlank { provider.defaultBaseUrl }) }
            .getOrElse { return@withContext Result.failure(it) }

        val urlStr = when (provider) {
            AiProvider.GEMINI -> "$base/v1beta/models"
            AiProvider.OPENAI, AiProvider.GROQ, AiProvider.OPENROUTER, AiProvider.OPENAI_COMPAT -> "$base/models"
        }

        var conn: HttpURLConnection? = null
        try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/json")
                if (provider == AiProvider.GEMINI) {
                    setRequestProperty("x-goog-api-key", key)
                } else {
                    setRequestProperty("Authorization", "Bearer $key")
                }
            }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.readText().orEmpty()
            if (code !in 200..299) {
                return@withContext Result.failure(Exception("HTTP $code: ${extractErrorMsg(body)}"))
            }
            val models = mutableListOf<String>()
            val root = JSONObject(body)
            if (provider == AiProvider.GEMINI) {
                val arr = root.optJSONArray("models")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val name = obj.optString("name").removePrefix("models/")
                        val methods = obj.optJSONArray("supportedGenerationMethods")?.toString().orEmpty()
                        if (name.contains("gemini", ignoreCase = true) && methods.contains("generateContent")) {
                            models.add(name)
                        }
                    }
                }
            } else {
                val arr = root.optJSONArray("data")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val id = arr.optJSONObject(i)?.optString("id").orEmpty()
                        if (id.isNotBlank()) models.add(id)
                    }
                }
            }
            Result.success(models.distinct().take(40))
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun generate(
        entry: AiApiKeyEntry,
        prompt: String,
        systemInstruction: String? = null,
        expectJson: Boolean = false,
        history: List<Pair<Boolean, String>> = emptyList(),
        imageBitmap: Bitmap? = null,
        audioBytes: ByteArray? = null,
        audioMimeType: String? = null,
        readTimeoutMs: Int = 18_000
    ): String = withContext(Dispatchers.IO) {
        val key = entry.apiKey.trim()
        require(key.isNotEmpty()) { "API key is empty." }
        val base = validateSecureBaseUrl(entry.baseUrl.ifBlank { entry.provider.defaultBaseUrl })
        val model = entry.model.trim().ifBlank { entry.provider.defaultModel }

        when (entry.provider) {
            AiProvider.GEMINI -> callGeminiRest(
                baseUrl = base,
                apiKey = key,
                model = model,
                prompt = prompt,
                systemInstruction = systemInstruction,
                expectJson = expectJson,
                history = history,
                imageBitmap = imageBitmap,
                audioBytes = audioBytes,
                audioMimeType = audioMimeType,
                readTimeoutMs = readTimeoutMs
            )
            AiProvider.OPENAI, AiProvider.OPENROUTER, AiProvider.GROQ, AiProvider.OPENAI_COMPAT -> callOpenAiCompatible(
                baseUrl = base,
                apiKey = key,
                model = model,
                prompt = prompt,
                systemInstruction = systemInstruction,
                expectJson = expectJson,
                history = history,
                imageBitmap = imageBitmap,
                isOpenRouter = entry.provider == AiProvider.OPENROUTER,
                readTimeoutMs = readTimeoutMs
            )
        }
    }

    suspend fun testConnection(entry: AiApiKeyEntry): String {
        val raw = generate(
            entry = entry,
            prompt = "Reply with only: OK",
            systemInstruction = "Be extremely brief.",
            expectJson = false,
            readTimeoutMs = 15_000
        ).trim()
        return if (raw.isNotBlank()) "Connected · ${entry.model} replied: \"${raw.take(40)}\"" else "Connected"
    }

    /**
     * Checks live OpenRouter credits/usage via GET /api/v1/key (never logs the key).
     */
    suspend fun fetchOpenRouterCredits(apiKey: String): String = withContext(Dispatchers.IO) {
        val key = apiKey.trim()
        require(key.isNotEmpty()) { "API key is empty." }
        val conn = (URL("https://openrouter.ai/api/v1/key").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 12_000
            setRequestProperty("Authorization", "Bearer $key")
            setRequestProperty("Accept", "application/json")
        }
        try {
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.readText().orEmpty()
            if (code !in 200..299) {
                throw ExternalAiException(code, isQuotaHttp(code, body), "OpenRouter HTTP $code: ${body.take(120)}")
            }
            val data = JSONObject(body).optJSONObject("data") ?: return@withContext "Credits info unavailable"
            val usage = data.optDouble("usage", -1.0)
            val limit = if (data.isNull("limit")) null else data.optDouble("limit", -1.0)
            val freeTier = data.optBoolean("is_free_tier", false)
            buildString {
                if (usage >= 0) append("Used: $${String.format("%.4f", usage)}")
                if (limit != null && limit >= 0) {
                    val left = (limit - usage.coerceAtLeast(0.0)).coerceAtLeast(0.0)
                    append(" · Left: $${String.format("%.4f", left)} / $${String.format("%.2f", limit)}")
                } else if (freeTier) {
                    append(" · Free tier")
                } else {
                    append(" · Unlimited / pay-as-you-go")
                }
            }.ifBlank { "Key active" }
        } finally {
            conn.disconnect()
        }
    }

    private fun buildGeminiThinkingConfig(model: String): JSONObject? {
        val lower = model.lowercase()
        return when {
            lower.contains("gemini-3") || lower.contains("gemini-4") ->
                JSONObject().put("thinkingLevel", "MINIMAL")
            lower.contains("gemini-2.5") ->
                JSONObject().put("thinkingBudget", 0).put("includeThoughts", false)
            else -> null
        }
    }

    private fun callGeminiRest(
        baseUrl: String,
        apiKey: String,
        model: String,
        prompt: String,
        systemInstruction: String?,
        expectJson: Boolean,
        history: List<Pair<Boolean, String>>,
        imageBitmap: Bitmap?,
        audioBytes: ByteArray?,
        audioMimeType: String?,
        readTimeoutMs: Int
    ): String {
        val cleanModel = model.removePrefix("models/")
        val thinkingConfig = buildGeminiThinkingConfig(cleanModel)
        return try {
            executeGeminiOnce(
                baseUrl, apiKey, cleanModel, prompt, systemInstruction,
                expectJson, history, imageBitmap, audioBytes, audioMimeType,
                thinkingConfig, readTimeoutMs
            )
        } catch (e: ExternalAiException) {
            // Some model versions reject thinkingConfig with HTTP 400 — retry cleanly without it
            if (e.httpCode == 400 && thinkingConfig != null) {
                executeGeminiOnce(
                    baseUrl, apiKey, cleanModel, prompt, systemInstruction,
                    expectJson, history, imageBitmap, audioBytes, audioMimeType,
                    null, readTimeoutMs
                )
            } else throw e
        }
    }

    private fun executeGeminiOnce(
        baseUrl: String,
        apiKey: String,
        cleanModel: String,
        prompt: String,
        systemInstruction: String?,
        expectJson: Boolean,
        history: List<Pair<Boolean, String>>,
        imageBitmap: Bitmap?,
        audioBytes: ByteArray?,
        audioMimeType: String?,
        thinkingConfig: JSONObject?,
        readTimeoutMs: Int
    ): String {
        val url = URL("$baseUrl/v1beta/models/$cleanModel:generateContent")
        val contents = JSONArray()
        history.takeLast(12).forEach { (fromUser, text) ->
            if (text.isNotBlank()) {
                contents.put(
                    JSONObject()
                        .put("role", if (fromUser) "user" else "model")
                        .put("parts", JSONArray().put(JSONObject().put("text", text)))
                )
            }
        }
        val parts = JSONArray()
        if (imageBitmap != null) {
            val jpeg = bitmapToJpeg(imageBitmap, 1024)
            parts.put(
                JSONObject().put(
                    "inline_data",
                    JSONObject()
                        .put("mime_type", "image/jpeg")
                        .put("data", Base64.encodeToString(jpeg, Base64.NO_WRAP))
                )
            )
        }
        if (audioBytes != null && !audioMimeType.isNullOrBlank()) {
            parts.put(
                JSONObject().put(
                    "inline_data",
                    JSONObject()
                        .put("mime_type", audioMimeType)
                        .put("data", Base64.encodeToString(audioBytes, Base64.NO_WRAP))
                )
            )
        }
        parts.put(JSONObject().put("text", prompt))
        contents.put(JSONObject().put("role", "user").put("parts", parts))

        val genConfig = JSONObject().apply {
            put("temperature", 0.7)
            if (expectJson) put("responseMimeType", "application/json")
            if (thinkingConfig != null) put("thinkingConfig", thinkingConfig)
        }

        val payload = JSONObject().apply {
            put("contents", contents)
            if (!systemInstruction.isNullOrBlank()) {
                put(
                    "systemInstruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
                )
            }
            put("generationConfig", genConfig)
        }

        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 10_000
            readTimeout = readTimeoutMs
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("x-goog-api-key", apiKey)
        }
        try {
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.readText().orEmpty()
            if (code !in 200..299) {
                throw ExternalAiException(
                    httpCode = code,
                    isQuotaError = isQuotaHttp(code, body),
                    message = "Gemini API HTTP $code: ${extractErrorMsg(body)}"
                )
            }
            val root = JSONObject(body)
            val candidates = root.optJSONArray("candidates") ?: throw ExternalAiException(500, false, "No candidates returned")
            val contentParts = candidates.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
            val text = buildString {
                if (contentParts != null) {
                    for (i in 0 until contentParts.length()) {
                        val p = contentParts.optJSONObject(i) ?: continue
                        if (!p.optBoolean("thought", false)) {
                            append(p.optString("text").orEmpty())
                        }
                    }
                }
            }.trim()
            if (text.isEmpty()) throw ExternalAiException(500, false, "Empty response from Gemini API.")
            return if (expectJson) stripCodeFences(text) else text
        } finally {
            conn.disconnect()
        }
    }

    private fun callOpenAiCompatible(
        baseUrl: String,
        apiKey: String,
        model: String,
        prompt: String,
        systemInstruction: String?,
        expectJson: Boolean,
        history: List<Pair<Boolean, String>>,
        imageBitmap: Bitmap?,
        isOpenRouter: Boolean,
        readTimeoutMs: Int
    ): String {
        return try {
            executeOpenAiOnce(
                baseUrl, apiKey, model, prompt, systemInstruction,
                expectJson, history, imageBitmap, isOpenRouter, readTimeoutMs,
                includeResponseFormat = expectJson
            )
        } catch (e: ExternalAiException) {
            if (e.httpCode == 400 && expectJson) {
                executeOpenAiOnce(
                    baseUrl, apiKey, model, prompt, systemInstruction,
                    expectJson, history, imageBitmap, isOpenRouter, readTimeoutMs,
                    includeResponseFormat = false
                )
            } else throw e
        }
    }

    private fun executeOpenAiOnce(
        baseUrl: String,
        apiKey: String,
        model: String,
        prompt: String,
        systemInstruction: String?,
        expectJson: Boolean,
        history: List<Pair<Boolean, String>>,
        imageBitmap: Bitmap?,
        isOpenRouter: Boolean,
        readTimeoutMs: Int,
        includeResponseFormat: Boolean
    ): String {
        val urlPath = if (baseUrl.endsWith("/chat/completions")) baseUrl else "$baseUrl/chat/completions"
        val messages = JSONArray()
        if (!systemInstruction.isNullOrBlank()) {
            messages.put(JSONObject().put("role", "system").put("content", systemInstruction))
        }
        history.takeLast(12).forEach { (fromUser, text) ->
            if (text.isNotBlank()) {
                messages.put(JSONObject().put("role", if (fromUser) "user" else "assistant").put("content", text))
            }
        }
        if (imageBitmap != null) {
            val b64 = Base64.encodeToString(bitmapToJpeg(imageBitmap, 960), Base64.NO_WRAP)
            val contentArr = JSONArray()
                .put(JSONObject().put("type", "text").put("text", prompt))
                .put(
                    JSONObject()
                        .put("type", "image_url")
                        .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$b64"))
                )
            messages.put(JSONObject().put("role", "user").put("content", contentArr))
        } else {
            messages.put(JSONObject().put("role", "user").put("content", prompt))
        }

        val payload = JSONObject().apply {
            put("model", model)
            put("messages", messages)
            put("temperature", 0.7)
            if (includeResponseFormat) {
                put("response_format", JSONObject().put("type", "json_object"))
            }
        }

        val conn = (URL(urlPath).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 10_000
            readTimeout = readTimeoutMs
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Authorization", "Bearer $apiKey")
            if (isOpenRouter) {
                setRequestProperty("X-Title", "LinguaSpark English Tutor")
            }
        }
        try {
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.readText().orEmpty()
            if (code !in 200..299) {
                throw ExternalAiException(
                    httpCode = code,
                    isQuotaError = isQuotaHttp(code, body),
                    message = "API HTTP $code: ${extractErrorMsg(body)}"
                )
            }
            val root = JSONObject(body)
            val text = root.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                .orEmpty()
                .trim()
            if (text.isEmpty()) throw ExternalAiException(500, false, "Empty response from AI provider.")
            return if (expectJson) stripCodeFences(text) else text
        } finally {
            conn.disconnect()
        }
    }

    private fun isQuotaHttp(code: Int, body: String): Boolean {
        if (code == 429 || code == 402) return true
        val lower = body.lowercase()
        return "resource_exhausted" in lower ||
            "quota" in lower ||
            "rate limit" in lower ||
            "rate_limit" in lower ||
            "insufficient_quota" in lower ||
            "credit" in lower ||
            "too many requests" in lower
    }

    private fun extractErrorMsg(body: String): String {
        return runCatching {
            val obj = JSONObject(body)
            obj.optJSONObject("error")?.optString("message")
                ?.takeIf { it.isNotBlank() }
                ?: body.take(140)
        }.getOrDefault(body.take(140))
    }

    private fun stripCodeFences(raw: String): String {
        var s = raw.trim()
        if (s.startsWith("```json")) s = s.removePrefix("```json")
        else if (s.startsWith("```")) s = s.removePrefix("```")
        if (s.endsWith("```")) s = s.removeSuffix("```")
        return s.trim()
    }

    private fun bitmapToJpeg(source: Bitmap, maxDim: Int): ByteArray {
        val w = source.width
        val h = source.height
        val scaled = if (w > maxDim || h > maxDim) {
            val ratio = maxDim.toFloat() / maxOf(w, h).toFloat()
            Bitmap.createScaledBitmap(source, (w * ratio).toInt().coerceAtLeast(1), (h * ratio).toInt().coerceAtLeast(1), true)
        } else source
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 76, out)
        return out.toByteArray()
    }
}
