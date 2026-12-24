package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.roundToInt

data class LrclibTrackResult(
    val id: Long,
    val trackName: String,
    val artistName: String,
    val albumName: String,
    val durationSec: Int,
    val syncedLyrics: String,
    val plainLyrics: String
) {
    val hasSyncedLyrics: Boolean get() = syncedLyrics.isNotBlank()
    val bestLyrics: String get() = syncedLyrics.ifBlank { plainLyrics }
}

/**
 * Lightweight zero-dependency client for the free LRCLIB lyrics API (no API key required).
 */
object LrclibClient {
    private const val SEARCH_ENDPOINT = "https://lrclib.net/api/search?q="
    private const val USER_AGENT = "LinguaSpark-Android/1.0 (Language Learning Lyrics Player)"
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 12_000
    private const val MAX_RESULTS = 10

    suspend fun searchLyrics(query: String): List<LrclibTrackResult> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return@withContext emptyList()

        val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
        val url = URL("$SEARCH_ENDPOINT$encoded")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/json")
        }

        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

            if (code !in 200..299) {
                throw IOException("LRCLIB returned HTTP $code")
            }
            if (body.isBlank()) return@withContext emptyList()

            val array = JSONArray(body)
            val parsed = buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val trackName = obj.optString("trackName").trim()
                    val artistName = obj.optString("artistName").trim()
                    val synced = obj.optString("syncedLyrics").takeUnless { it == "null" }?.trim().orEmpty()
                    val plain = obj.optString("plainLyrics").takeUnless { it == "null" }?.trim().orEmpty()
                    if (trackName.isBlank() || (synced.isBlank() && plain.isBlank())) continue
                    val durationDouble = obj.optDouble("duration", 0.0)
                    add(
                        LrclibTrackResult(
                            id = obj.optLong("id", i.toLong()),
                            trackName = trackName,
                            artistName = artistName.ifBlank { "Unknown Artist" },
                            albumName = obj.optString("albumName").takeUnless { it == "null" }?.trim().orEmpty(),
                            durationSec = if (durationDouble.isNaN()) 0 else durationDouble.roundToInt().coerceAtLeast(0),
                            syncedLyrics = synced,
                            plainLyrics = plain
                        )
                    )
                }
            }

            // Prefer tracks with timestamped [mm:ss] synced lyrics first, limit to top 10.
            parsed
                .sortedByDescending { it.hasSyncedLyrics }
                .take(MAX_RESULTS)
        } finally {
            connection.disconnect()
        }
    }
}
