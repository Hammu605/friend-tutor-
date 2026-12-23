package com.example.data

import android.content.Context
import com.example.audio.AudioRouteMode
import com.example.audio.FishAudioConfig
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
    val fishAudio: FishAudioConfig = FishAudioConfig(),
    val starterWordsSeeded: Boolean = false,
    val showChatSpeakerButtons: Boolean = true,
    val showChatTranslateButtons: Boolean = true,
    val tutorStyleMode: TutorStyleMode = TutorStyleMode.FRIEND,
    val preferredLanguage: String = "Punjabi",
)

/**
 * Private device-local preferences for playback controls and optional user-entered API keys
 * (including Fish.audio TTS config). Keys entered here never leave this device.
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
        val fishConfig = FishAudioConfig(
            apiKey = prefs.getString("fish_api_key", "").orEmpty(),
            enabled = prefs.getBoolean("fish_enabled", false),
            model = prefs.getString("fish_model", "s2.1-pro-free").orEmpty().ifBlank { "s2.1-pro-free" },
            language = prefs.getString("fish_language", "All").orEmpty().ifBlank { "All" },
            bitrateKbps = prefs.getInt("fish_bitrate_kbps", 64).coerceIn(64, 192),
            voiceId = prefs.getString("fish_voice_id", "").orEmpty(),
            voiceTitle = prefs.getString("fish_voice_title", "").orEmpty(),
            gender = prefs.getString("fish_gender", "Female").orEmpty().ifBlank { "Female" }
        )
        val styleRaw = prefs.getString("tutor_style_mode", TutorStyleMode.FRIEND.name)
        val styleMode = TutorStyleMode.entries.firstOrNull { it.name == styleRaw } ?: TutorStyleMode.FRIEND
        val savedLang = prefs.getString("preferred_language", null)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: prefs.getString("translation_language", "Punjabi")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            ?: "Punjabi"
        return LocalTutorPreferences(
            autoReadTutorReplies = prefs.getBoolean("auto_read_tutor", false),
            ttsSpeed = prefs.getFloat("tts_speed", 1.0f).coerceIn(0.6f, 1.75f),
            audioRouteMode = route,
            customAudioApiKey = prefs.getString("custom_audio_api_key", "").orEmpty(),
            customVisionApiKey = prefs.getString("custom_vision_api_key", "").orEmpty(),
            customAudioEndpoint = prefs.getString("custom_audio_endpoint", "").orEmpty(),
            fishAudio = fishConfig,
            starterWordsSeeded = prefs.getBoolean("starter_words_seeded", false),
            showChatSpeakerButtons = prefs.getBoolean("show_chat_speaker_buttons", true),
            showChatTranslateButtons = prefs.getBoolean("show_chat_translate_buttons", true),
            tutorStyleMode = styleMode,
            preferredLanguage = savedLang
        )
    }

    fun setAutoReadTutorReplies(enabled: Boolean) {
        prefs.edit().putBoolean("auto_read_tutor", enabled).apply()
        _prefsFlow.value = _prefsFlow.value.copy(autoReadTutorReplies = enabled)
    }

    fun setTtsSpeed(speed: Float) {
        val safe = speed.coerceIn(0.6f, 1.75f)
        prefs.edit().putFloat("tts_speed", safe).apply()
        _prefsFlow.value = _prefsFlow.value.copy(ttsSpeed = safe)
    }

    fun setAudioRouteMode(mode: AudioRouteMode) {
        prefs.edit().putString("audio_route_mode", mode.name).apply()
        _prefsFlow.value = _prefsFlow.value.copy(audioRouteMode = mode)
    }

    fun saveFishAudioConfig(config: FishAudioConfig) {
        val clean = config.copy(
            apiKey = config.apiKey.trim(),
            model = config.model.trim().ifBlank { "s2.1-pro-free" },
            language = config.language.ifBlank { "All" },
            bitrateKbps = config.bitrateKbps.coerceIn(64, 192),
            voiceId = config.voiceId.trim(),
            voiceTitle = config.voiceTitle.trim(),
            gender = config.gender.ifBlank { "Female" }
        )
        prefs.edit()
            .putString("fish_api_key", clean.apiKey)
            .putBoolean("fish_enabled", clean.enabled && clean.apiKey.isNotEmpty())
            .putString("fish_model", clean.model)
            .putString("fish_language", clean.language)
            .putInt("fish_bitrate_kbps", clean.bitrateKbps)
            .putString("fish_voice_id", clean.voiceId)
            .putString("fish_voice_title", clean.voiceTitle)
            .putString("fish_gender", clean.gender)
            .apply()
        _prefsFlow.value = _prefsFlow.value.copy(
            fishAudio = clean.copy(enabled = clean.enabled && clean.apiKey.isNotEmpty())
        )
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

    fun setShowChatSpeakerButtons(show: Boolean) {
        prefs.edit().putBoolean("show_chat_speaker_buttons", show).apply()
        _prefsFlow.value = _prefsFlow.value.copy(showChatSpeakerButtons = show)
    }

    fun setShowChatTranslateButtons(show: Boolean) {
        prefs.edit().putBoolean("show_chat_translate_buttons", show).apply()
        _prefsFlow.value = _prefsFlow.value.copy(showChatTranslateButtons = show)
    }

    fun setTutorStyleMode(mode: TutorStyleMode) {
        prefs.edit().putString("tutor_style_mode", mode.name).apply()
        _prefsFlow.value = _prefsFlow.value.copy(tutorStyleMode = mode)
    }

    fun setPreferredLanguage(language: String) {
        val safe = language.trim().take(40).ifBlank { "Punjabi" }
        prefs.edit().putString("preferred_language", safe).apply()
        _prefsFlow.value = _prefsFlow.value.copy(preferredLanguage = safe)
    }
}
