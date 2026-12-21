package com.example.data

import android.content.Context
import com.example.audio.AudioRouteMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LocalTutorPreferences(
    val autoReadTutorReplies: Boolean = false,
    val ttsSpeed: Float = 1.0f,
    val audioRouteMode: AudioRouteMode = AudioRouteMode.AUTO,
    val customAudioApiKey: String = "",
    val customVisionApiKey: String = "",
    val customAudioEndpoint: String = "",
    val starterWordsSeeded: Boolean = false,
)

/**
 * Private device-local preferences for playback controls and optional user-entered API keys.
 * Built-in Firebase AI Logic needs NO key; optional keys entered here never leave this device.
 */
class UserSettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        "linguaspark_local_prefs",
        Context.MODE_PRIVATE
    )

    private val _prefsFlow = MutableStateFlow(readPrefs())
    val preferences: StateFlow<LocalTutorPreferences> = _prefsFlow.asStateFlow()

    private fun readPrefs(): LocalTutorPreferences {
        val routeRaw = prefs.getString("audio_route_mode", AudioRouteMode.AUTO.name)
        val route = AudioRouteMode.entries.firstOrNull { it.name == routeRaw } ?: AudioRouteMode.AUTO
        return LocalTutorPreferences(
            autoReadTutorReplies = prefs.getBoolean("auto_read_tutor", false),
            ttsSpeed = prefs.getFloat("tts_speed", 1.0f).coerceIn(0.75f, 1.5f),
            audioRouteMode = route,
            customAudioApiKey = prefs.getString("custom_audio_api_key", "").orEmpty(),
            customVisionApiKey = prefs.getString("custom_vision_api_key", "").orEmpty(),
            customAudioEndpoint = prefs.getString("custom_audio_endpoint", "").orEmpty(),
            starterWordsSeeded = prefs.getBoolean("starter_words_seeded", false)
        )
    }

    fun setAutoReadTutorReplies(enabled: Boolean) {
        prefs.edit().putBoolean("auto_read_tutor", enabled).apply()
        _prefsFlow.value = _prefsFlow.value.copy(autoReadTutorReplies = enabled)
    }

    fun setTtsSpeed(speed: Float) {
        val safe = speed.coerceIn(0.75f, 1.5f)
        prefs.edit().putFloat("tts_speed", safe).apply()
        _prefsFlow.value = _prefsFlow.value.copy(ttsSpeed = safe)
    }

    fun setAudioRouteMode(mode: AudioRouteMode) {
        prefs.edit().putString("audio_route_mode", mode.name).apply()
        _prefsFlow.value = _prefsFlow.value.copy(audioRouteMode = mode)
    }

    fun saveOptionalCustomKeys(audioKey: String, visionKey: String, audioEndpoint: String) {
        val cleanAudio = audioKey.trim()
        val cleanVision = visionKey.trim()
        val cleanEndpoint = audioEndpoint.trim()
        prefs.edit()
            .putString("custom_audio_api_key", cleanAudio)
            .putString("custom_vision_api_key", cleanVision)
            .putString("custom_audio_endpoint", cleanEndpoint)
            .apply()
        _prefsFlow.value = _prefsFlow.value.copy(
            customAudioApiKey = cleanAudio,
            customVisionApiKey = cleanVision,
            customAudioEndpoint = cleanEndpoint
        )
    }

    fun markStarterWordsSeeded() {
        prefs.edit().putBoolean("starter_words_seeded", true).apply()
        _prefsFlow.value = _prefsFlow.value.copy(starterWordsSeeded = true)
    }
}
