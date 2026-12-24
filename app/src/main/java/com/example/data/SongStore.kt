package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lightweight device-local SharedPreferences/JSON store for saved songs and lyrics.
 */
class SongStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _songs = MutableStateFlow(loadSongs())
    val songs: StateFlow<List<SongItem>> = _songs.asStateFlow()

    fun upsertSong(song: SongItem): SongItem {
        val safeSpeed = song.playbackSpeed.coerceIn(0.75f, 1.25f)
        val normalized = song.copy(
            title = song.title.trim().ifBlank { "Untitled Song" },
            audioUriString = song.audioUriString.trim(),
            youtubeVideoId = extractYoutubeVideoId(song.youtubeVideoId),
            playbackSpeed = safeSpeed,
            updatedAtMillis = System.currentTimeMillis()
        )
        val updated = _songs.value.toMutableList().apply {
            val existingIdx = indexOfFirst { it.id == normalized.id }
            if (existingIdx >= 0) {
                set(existingIdx, normalized)
            } else {
                add(0, normalized)
            }
        }.sortedByDescending { it.updatedAtMillis }
        persistSongs(updated)
        return normalized
    }

    fun updatePlaybackSpeed(songId: String, speed: Float) {
        val safeSpeed = speed.coerceIn(0.75f, 1.25f)
        val updated = _songs.value.map { item ->
            if (item.id == songId) item.copy(playbackSpeed = safeSpeed) else item
        }
        persistSongs(updated)
    }

    fun deleteSong(songId: String) {
        val updated = _songs.value.filterNot { it.id == songId }
        persistSongs(updated)
    }

    private fun loadSongs(): List<SongItem> {
        val raw = prefs.getString(KEY_SONGS_JSON, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    val title = obj.optString("title").trim()
                    val uri = obj.optString("audioUriString").trim()
                    val ytId = extractYoutubeVideoId(obj.optString("youtubeVideoId"))
                    if (id.isBlank() || (uri.isBlank() && ytId.isBlank())) continue
                    add(
                        SongItem(
                            id = id,
                            title = title.ifBlank { "Untitled Song" },
                            audioUriString = uri,
                            youtubeVideoId = ytId,
                            lyricsText = obj.optString("lyricsText"),
                            playbackSpeed = obj.optDouble("playbackSpeed", 1.0).toFloat().coerceIn(0.75f, 1.25f),
                            updatedAtMillis = obj.optLong("updatedAtMillis", System.currentTimeMillis())
                        )
                    )
                }
            }.sortedByDescending { it.updatedAtMillis }
        }.getOrDefault(emptyList())
    }

    private fun persistSongs(items: List<SongItem>) {
        val array = JSONArray()
        items.forEach { song ->
            array.put(
                JSONObject().apply {
                    put("id", song.id)
                    put("title", song.title)
                    put("audioUriString", song.audioUriString)
                    put("youtubeVideoId", song.youtubeVideoId)
                    put("lyricsText", song.lyricsText)
                    put("playbackSpeed", song.playbackSpeed.toDouble())
                    put("updatedAtMillis", song.updatedAtMillis)
                }
            )
        }
        prefs.edit().putString(KEY_SONGS_JSON, array.toString()).apply()
        _songs.value = items
    }

    companion object {
        private const val PREFS_NAME = "linguaspark_songs"
        private const val KEY_SONGS_JSON = "saved_songs_json"
    }
}
