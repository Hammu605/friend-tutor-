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
 * Direct HTTPS REST client for user-configured external AI keys:
 * - Google Gemini REST API (x-goog-api-key header, text/JSON/vision/audio)
 * - OpenRouter API (OpenAI-compatible + real /key credits check)
 * - Groq API (OpenAI-compatible)
 * - Custom OpenAI-compatible HTTPS endpoints
 */
class ExternalAiClient {

    /**
     * Validates that a custom endpoint uses HTTPS and does not target local/private network addresses.
     */
    fun validateSecureBaseUrl(rawUrl: String): String {
        val clean = rawUrl.trim().trimEnd('/')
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

    suspend fun generate(
        entry: AiApiKeyEntry,
        prompt: String,
        systemInstruction: String? = null,
        expectJson: Boolean = false,
        history: List<Pair<String, String>> = emptyList(),
        imageBitmap: Bitmap? = null,
        audioBytes: ByteArray? = null,
        audioMimeType: String? = null
    ): String = withContext(Dispatchers.IO) {
        val key = entry.apiKey.trim()
        require(key.isNotEmpty()) { "API key is empty." }
        val base = validateSecureBaseUrl(entry.baseUrl)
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
                audioMimeType = audioMimeType
            )
            AiProvider.OPENROUTER, AiProvider.OPENAI, AiProvider.GROQ, AiProvider.OPENAI_COMPAT -> callOpenAiCompatible(
                baseUrl = base,
                apiKey = key,
                model = model,
                prompt = prompt,
                systemInstruction = systemInstruction,
                expectJson = expectJson,
                history = history,
                imageBitmap = imageBitmap,
                isOpenRouter = entry.provider == AiProvider.OPENROUTER
            )
        }
    }

    suspend fun listModels(entry: AiApiKeyEntry): List<String> = withContext(Dispatchers.IO) {
        val key = entry.apiKey.trim()
        require(key.isNotEmpty()) { "Enter your API key first." }
        val base = validateSecureBaseUrl(entry.baseUrl)
        when (entry.provider) {
            AiProvider.GEMINI -> {
                val conn = (URL("$base/v1beta/models").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 12_000
                    readTimeout = 15_000
                    setRequestProperty("x-goog-api-key", key)
                    setRequestProperty("Accept", "application/json")
                }
                try {
                    val code = conn.responseCode
                    val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                        ?.bufferedReader()?.readText().orEmpty()
                    if (code !in 200..299) {
                        throw ExternalAiException(code, isQuotaHttp(code, body), "HTTP $code: ${extractErrorMsg(body)}")
                    }
                    val arr = JSONObject(body).optJSONArray("models") ?: return@withContext emptyList()
                    buildList {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val methods = obj.optJSONArray("supportedGenerationMethods")
                            val supportsGenerate = if (methods == null) {
                                true
                            } else {
                                (0 until methods.length()).any { methods.optString(it) == "generateContent" }
                            }
                            if (!supportsGenerate) continue
                            val id = obj.optString("name").removePrefix("models/").trim()
                            if (id.isNotEmpty()) add(id)
                        }
                    }.distinct().sorted()
                } finally {
                    conn.disconnect()
                }
            }
            AiProvider.OPENROUTER, AiProvider.OPENAI, AiProvider.GROQ, AiProvider.OPENAI_COMPAT -> {
                val modelsUrl = if (base.endsWith("/models")) base else "$base/models"
                val conn = (URL(modelsUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 12_000
                    readTimeout = 15_000
                    setRequestProperty("Authorization", "Bearer $key")
                    setRequestProperty("Accept", "application/json")
                    if (entry.provider == AiProvider.OPENROUTER) {
                        setRequestProperty("X-Title", "LinguaSpark English Tutor")
                    }
                }
                try {
                    val code = conn.responseCode
                    val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                        ?.bufferedReader()?.readText().orEmpty()
                    if (code !in 200..299) {
                        throw ExternalAiException(code, isQuotaHttp(code, body), "HTTP $code: ${extractErrorMsg(body)}")
                    }
                    val arr = JSONObject(body).optJSONArray("data") ?: return@withContext emptyList()
                    buildList {
                        for (i in 0 until arr.length()) {
                            val id = arr.optJSONObject(i)?.optString("id")?.trim().orEmpty()
                            if (id.isNotEmpty()) add(id)
                        }
                    }.distinct().sorted()
                } finally {
                    conn.disconnect()
                }
            }
        }
    }

    suspend fun testConnection(entry: AiApiKeyEntry): String {
        val raw = generate(
            entry = entry,
            prompt = "Reply with only: OK",
            systemInstruction = "Be extremely brief.",
            expectJson = false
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
            connectTimeout = 12_000
            readTimeout = 15_000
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

    private fun callGeminiRest(
        baseUrl: String,
        apiKey: String,
        model: String,
        prompt: String,
        systemInstruction: String?,
        expectJson: Boolean,
        history: List<Pair<String, String>>,
        imageBitmap: Bitmap?,
        audioBytes: ByteArray?,
        audioMimeType: String?
    ): String {
        val cleanModel = model.removePrefix("models/")
        val url = URL("$baseUrl/v1beta/models/$cleanModel:generateContent")
        val contents = JSONArray()
        for ((rawRole, text) in history.takeLast(14)) {
            if (text.isBlank()) continue
            val role = if (rawRole == "model" || rawRole == "assistant") "model" else "user"
            contents.put(
                JSONObject()
                    .put("role", role)
                    .put("parts", JSONArray().put(JSONObject().put("text", text)))
            )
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

        fun buildPayload(includeThinkingConfig: Boolean): JSONObject = JSONObject().apply {
            put("contents", contents)
            if (!systemInstruction.isNullOrBlank()) {
                put(
                    "systemInstruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
                )
            }
            val genConfig = JSONObject()
            if (expectJson) {
                genConfig.put("responseMimeType", "application/json")
            }
            if (includeThinkingConfig) {
                val lowerModel = cleanModel.lowercase()
                val thinkingObj = when {
                    lowerModel.contains("gemini-3") || lowerModel.contains("gemini-4") ->
                        JSONObject().put("thinkingLevel", "MINIMAL")
                    lowerModel.contains("gemini-2.5") ->
                        JSONObject().put("thinkingBudget", 0)
                    else -> null
                }
                if (thinkingObj != null) {
                    genConfig.put("thinkingConfig", thinkingObj)
                }
            }
            if (genConfig.length() > 0) {
                put("generationConfig", genConfig)
            }
        }

        fun executeOnce(payload: JSONObject): Pair<Int, String> {
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("x-goog-api-key", apiKey)
            }
            return try {
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.readText().orEmpty()
                code to body
            } finally {
                conn.disconnect()
            }
        }

        var (code, body) = executeOnce(buildPayload(includeThinkingConfig = true))
        if (code == 400) {
            val lower = body.lowercase()
            if ("thinking" in lower || "budget" in lower || "level" in lower) {
                val retry = executeOnce(buildPayload(includeThinkingConfig = false))
                code = retry.first
                body = retry.second
            }
        }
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
                    append(contentParts.optJSONObject(i)?.optString("text").orEmpty())
                }
            }
        }.trim()
        if (text.isEmpty()) throw ExternalAiException(500, false, "Empty response from Gemini API.")
        return if (expectJson) stripCodeFences(text) else text
    }

    private fun callOpenAiCompatible(
        baseUrl: String,
        apiKey: String,
        model: String,
        prompt: String,
        systemInstruction: String?,
        expectJson: Boolean,
        history: List<Pair<String, String>>,
        imageBitmap: Bitmap?,
        isOpenRouter: Boolean
    ): String {
        val urlPath = if (baseUrl.endsWith("/chat/completions")) baseUrl else "$baseUrl/chat/completions"
        val messages = JSONArray()
        if (!systemInstruction.isNullOrBlank()) {
            messages.put(JSONObject().put("role", "system").put("content", systemInstruction))
        }
        for ((rawRole, text) in history.takeLast(14)) {
            if (text.isBlank()) continue
            val role = if (rawRole == "model" || rawRole == "assistant") "assistant" else "user"
            messages.put(JSONObject().put("role", role).put("content", text))
        }
        if (imageBitmap != null) {
            val b64 = Base64.encodeToString(bitmapToJpeg(imageBitmap, 1024), Base64.NO_WRAP)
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
            if (expectJson) {
                put("response_format", JSONObject().put("type", "json_object"))
            }
        }

        val conn = (URL(urlPath).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 15_000
            readTimeout = 30_000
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
        scaled.compress(Bitmap.CompressFormat.JPEG, 80, out)
        return out.toByteArray()
    }
}
