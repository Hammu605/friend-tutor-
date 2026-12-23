package com.example.audio

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class FishVoiceModel(
    val id: String,
    val title: String,
    val language: String = "",
    val author: String = ""
)

data class FishAudioConfig(
    val apiKey: String = "",
    val enabled: Boolean = false,
    val model: String = "s2.1-pro-free",
    val language: String = "All",
    val bitrateKbps: Int = 64,
    val voiceId: String = "",
    val voiceTitle: String = "",
    val gender: String = "Female"
)

val FISH_AUDIO_MODELS = listOf(
    "s2.1-pro-free" to "s2.1-pro-free (Free)",
    "s3-pro-free" to "s3-pro-free (Free)",
    "s2.5-free" to "s2.5 (Free fallback)",
    "s3-pro" to "s3-pro"
)

val FISH_AUDIO_LANGUAGES = listOf("English", "Hindi", "All")
val FISH_AUDIO_BITRATES = listOf(64, 128, 192)

/**
 * Direct REST client for Fish.audio API v1.
 * Uses the user's own API key stored locally on-device (never hardcoded).
 */
class FishAudioClient {

    /**
     * Synthesizes speech using Fish.audio /v1/tts.
     * Automatically falls back to s2.1-pro-free if a custom/alias model name (like s2.5-free) is unavailable.
     */
    suspend fun synthesizeSpeech(
        text: String,
        config: FishAudioConfig,
        fastLiveMode: Boolean = false
    ): Pair<ByteArray, String> = withContext(Dispatchers.IO) {
        val apiKey = config.apiKey.trim()
        require(apiKey.isNotEmpty()) { "Please enter your Fish.audio API key first." }
        val cleanText = text.trim().take(if (fastLiveMode) 450 else 1200)
        require(cleanText.isNotEmpty()) { "Nothing to speak." }

        val candidateModels = if (fastLiveMode) {
            listOf("s2.1-pro-free")
        } else {
            when (config.model.trim()) {
                "s2.5-free" -> listOf("s2.5-free", "s2.1-pro-free", "s3-pro-free")
                "s3-pro-free" -> listOf("s3-pro-free", "s2.1-pro-free")
                "s3-pro" -> listOf("s3-pro", "s3-pro-free", "s2.1-pro-free")
                else -> listOf(config.model.trim().ifBlank { "s2.1-pro-free" }, "s3-pro-free")
            }.distinct()
        }

        var lastError: Exception? = null
        for (modelHeader in candidateModels) {
            try {
                val bytes = executeTtsRequest(
                    apiKey = apiKey,
                    text = cleanText,
                    modelHeader = modelHeader,
                    referenceId = config.voiceId.trim().takeIf { it.isNotEmpty() },
                    bitrateKbps = if (fastLiveMode) 64 else config.bitrateKbps.coerceIn(64, 192),
                    connectTimeoutMs = if (fastLiveMode) 10_000 else 15_000,
                    readTimeoutMs = if (fastLiveMode) 15_000 else 25_000
                )
                return@withContext bytes to "audio/mpeg"
            } catch (e: Exception) {
                lastError = e
                // If key itself is invalid (401/403), stop trying other models immediately
                if (fastLiveMode || e.message?.contains("401") == true || e.message?.contains("403") == true) {
                    throw e
                }
            }
        }
        throw lastError ?: IllegalStateException("Fish.audio synthesis failed.")
    }

    private fun executeTtsRequest(
        apiKey: String,
        text: String,
        modelHeader: String,
        referenceId: String?,
        bitrateKbps: Int,
        connectTimeoutMs: Int = 15000,
        readTimeoutMs: Int = 25000
    ): ByteArray {
        val url = URL("https://api.fish.audio/v1/tts")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            doOutput = true
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("model", modelHeader)
        }

        val body = JSONObject().apply {
            put("text", text)
            put("format", "mp3")
            put("mp3_bitrate", bitrateKbps)
            if (!referenceId.isNullOrBlank()) {
                put("reference_id", referenceId)
            }
        }

        try {
            conn.outputStream.use { os ->
                os.write(body.toString().toByteArray(Charsets.UTF_8))
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                val errBody = runCatching {
                    conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                }.getOrDefault("")
                val friendly = when (code) {
                    401 -> "Fish.audio error 401: Invalid API key."
                    402 -> "Fish.audio error 402: Switch to a free model like s2.1-pro-free."
                    403 -> "Fish.audio error 403: Access denied for this key or model."
                    429 -> "Fish.audio error 429: Rate limit reached. Try again in a moment."
                    else -> "Fish.audio error $code: ${errBody.take(120)}"
                }
                throw IllegalStateException(friendly)
            }
            val out = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buf = ByteArray(8192)
                var read: Int
                while (input.read(buf).also { read = it } != -1) {
                    out.write(buf, 0, read)
                }
            }
            val bytes = out.toByteArray()
            require(bytes.isNotEmpty()) { "Fish.audio returned empty audio." }
            return bytes
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Fetches public voices from Fish.audio filtered by language (English / Hindi / All).
     */
    suspend fun loadVoices(
        apiKey: String,
        languageFilter: String
    ): List<FishVoiceModel> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        require(cleanKey.isNotEmpty()) { "Enter your Fish.audio API key to load voices." }

        val langQuery = when (languageFilter) {
            "English" -> "&language=${URLEncoder.encode("en", "UTF-8")}"
            "Hindi" -> "&language=${URLEncoder.encode("hi", "UTF-8")}"
            else -> ""
        }
        val url = URL("https://api.fish.audio/model?page_size=20&page_number=1&sort_by=score$langQuery")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12000
            readTimeout = 15000
            setRequestProperty("Authorization", "Bearer $cleanKey")
            setRequestProperty("Accept", "application/json")
        }

        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Could not load voices (HTTP $code). Check your API key.")
            }
            val raw = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(raw)
            val items = json.optJSONArray("items") ?: JSONArray()
            val results = mutableListOf<FishVoiceModel>()
            for (i in 0 until items.length()) {
                val obj = items.optJSONObject(i) ?: continue
                val id = obj.optString("_id").ifBlank { obj.optString("id") }
                val title = obj.optString("title").ifBlank { "Voice ${i + 1}" }
                if (id.isNotBlank()) {
                    val langs = obj.optJSONArray("languages")
                    val firstLang = langs?.optString(0).orEmpty()
                    val author = obj.optJSONObject("author")?.optString("nickname").orEmpty()
                    results.add(FishVoiceModel(id = id, title = title, language = firstLang, author = author))
                }
            }
            results
        } finally {
            conn.disconnect()
        }
    }
}
