package com.example.data

import java.util.Locale
import java.util.UUID

val SONG_SPEED_OPTIONS = listOf(0.75f, 1.0f, 1.25f)

data class SongItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val audioUriString: String = "",
    val youtubeVideoId: String = "",
    val lyricsText: String = "",
    val playbackSpeed: Float = 1.0f,
    val updatedAtMillis: Long = System.currentTimeMillis()
) {
    val isYouTubeSong: Boolean get() = youtubeVideoId.isNotBlank()
}

private val YOUTUBE_ID_REGEX = Regex("""^[A-Za-z0-9_-]{11}$""")
private val YOUTUBE_URL_PATTERNS = listOf(
    Regex("""(?:youtube\.com|youtube-nocookie\.com)/watch\?(?:.*&)?v=([A-Za-z0-9_-]{11})"""),
    Regex("""youtu\.be/([A-Za-z0-9_-]{11})"""),
    Regex("""youtube\.com/(?:shorts|embed|live|v)/([A-Za-z0-9_-]{11})""")
)

fun extractYoutubeVideoId(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    if (YOUTUBE_ID_REGEX.matches(trimmed)) return trimmed
    for (pattern in YOUTUBE_URL_PATTERNS) {
        val match = pattern.find(trimmed)
        if (match != null) return match.groupValues[1]
    }
    return ""
}

data class LyricLine(
    val index: Int,
    val timestampMs: Long?,
    val text: String
)

private val LRC_TIMESTAMP_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
private val LRC_META_REGEX = Regex("""^\[[a-zA-Z]{2,}:.*]$""")

/**
 * Parses plain lyrics or LRC-formatted lyrics with `[mm:ss]` / `[mm:ss.xx]` timestamps.
 * Supports multiple timestamps on a single line and skips LRC metadata tags like `[ti:...]`.
 */
fun parseLyrics(rawText: String): List<LyricLine> {
    if (rawText.isBlank()) return emptyList()

    val timed = mutableListOf<Pair<Long, String>>()
    val plain = mutableListOf<String>()

    rawText.lineSequence().forEach { rawLine ->
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty()) return@forEach

        val matches = LRC_TIMESTAMP_REGEX.findAll(trimmed).toList()
        if (matches.isNotEmpty()) {
            val text = trimmed.replace(LRC_TIMESTAMP_REGEX, "").trim()
            if (text.isNotEmpty()) {
                matches.forEach { m ->
                    val minutes = m.groupValues[1].toLongOrNull() ?: 0L
                    val seconds = m.groupValues[2].toLongOrNull() ?: 0L
                    val fracRaw = m.groupValues[3]
                    val millis = when (fracRaw.length) {
                        0 -> 0L
                        1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                        2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                        else -> fracRaw.take(3).toLongOrNull() ?: 0L
                    }
                    val totalMs = (minutes * 60L + seconds) * 1000L + millis
                    timed.add(totalMs to text)
                }
            }
        } else if (!LRC_META_REGEX.matches(trimmed)) {
            plain.add(trimmed)
        }
    }

    return if (timed.isNotEmpty()) {
        timed.sortedBy { it.first }
            .mapIndexed { idx, (ms, text) -> LyricLine(index = idx, timestampMs = ms, text = text) }
    } else {
        plain.mapIndexed { idx, text -> LyricLine(index = idx, timestampMs = null, text = text) }
    }
}

fun List<LyricLine>.hasTimestamps(): Boolean = any { it.timestampMs != null }

fun findActiveLyricIndex(lines: List<LyricLine>, positionMs: Long): Int {
    if (lines.isEmpty() || !lines.hasTimestamps()) return -1
    var active = -1
    for (i in lines.indices) {
        val ts = lines[i].timestampMs ?: continue
        if (ts <= positionMs + 80L) {
            active = i
        } else {
            break
        }
    }
    return active
}

fun formatSongTime(ms: Long): String {
    val safeSec = (ms.coerceAtLeast(0L) / 1000L)
    val minutes = safeSec / 60L
    val seconds = safeSec % 60L
    return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}

fun formatSongSpeed(speed: Float): String {
    return when {
        kotlin.math.abs(speed - 0.75f) < 0.02f -> "0.75x"
        kotlin.math.abs(speed - 1.25f) < 0.02f -> "1.25x"
        else -> "1.0x"
    }
}
