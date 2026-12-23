package com.example.ui.controllers

import android.util.Log
import com.example.audio.DeviceTtsFallback
import com.example.audio.FishAudioClient
import com.example.audio.TtsAudioPlayer
import com.example.data.GeminiTutorService
import com.example.data.LocalTutorPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "SpeechController"

/**
 * Isolated audio playback module handling Cloud TTS, Fish.audio API, and Device TTS fallback.
 * Calling [stop] immediately cancels in-flight synthesis AND halts active playback.
 */
class SpeechController(
    private val scope: CoroutineScope,
    private val aiService: GeminiTutorService,
    private val ttsPlayer: TtsAudioPlayer,
    private val deviceTtsFallback: DeviceTtsFallback,
    private val fishAudioClient: FishAudioClient,
    private val prefsProvider: () -> LocalTutorPreferences,
    private val voiceProvider: () -> String,
    private val emitEvent: (String) -> Unit
) {
    val playingTtsKey: StateFlow<String?> = combine(
        ttsPlayer.playingKey,
        deviceTtsFallback.playingKey
    ) { cloudKey, localKey -> cloudKey ?: localKey }
        .stateIn(scope, SharingStarted.Eagerly, null)

    private val _loadingTtsKey = MutableStateFlow<String?>(null)
    val loadingTtsKey: StateFlow<String?> = _loadingTtsKey.asStateFlow()

    private var ttsJob: Job? = null

    fun toggleSpeakText(
        key: String,
        text: String,
        expressive: Boolean = false,
        speedOverride: Float? = null,
        voiceOverride: String? = null,
        forceFishAudio: Boolean = false,
        fastFishLiveMode: Boolean = false,
        onPlaybackFinished: (() -> Unit)? = null
    ) {
        if (playingTtsKey.value == key) {
            stop()
            return
        }
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            onPlaybackFinished?.invoke()
            return
        }
        val speed = speedOverride ?: prefsProvider().ttsSpeed
        val fishConfig = prefsProvider().fishAudio
        val useFish = (forceFishAudio || fishConfig.enabled) && fishConfig.apiKey.isNotBlank() && voiceOverride == null

        ttsJob?.cancel()
        ttsJob = scope.launch {
            _loadingTtsKey.value = key
            try {
                if (useFish) {
                    val (bytes, mime) = fishAudioClient.synthesizeSpeech(
                        text = cleanText,
                        config = fishConfig,
                        fastLiveMode = fastFishLiveMode
                    )
                    deviceTtsFallback.stop()
                    ttsPlayer.playAudio(
                        key = key,
                        bytes = bytes,
                        mimeType = mime,
                        speed = speed,
                        onFinished = onPlaybackFinished
                    )
                } else {
                    val audio = aiService.synthesizeSpeech(
                        text = cleanText,
                        voiceName = voiceOverride ?: voiceProvider(),
                        expressive = expressive
                    )
                    deviceTtsFallback.stop()
                    ttsPlayer.playAudio(
                        key = key,
                        bytes = audio.bytes,
                        mimeType = audio.mimeType,
                        speed = speed,
                        onFinished = onPlaybackFinished
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "TTS timed out", e)
                deviceTtsFallback.speak(key, cleanText, speed, onFinished = onPlaybackFinished)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.localizedMessage.orEmpty()
                val isQuota = msg.contains("quota", ignoreCase = true) ||
                    msg.contains("rate", ignoreCase = true) ||
                    msg.contains("429")
                Log.w(TAG, "Cloud TTS failed (useFish=$useFish, quota=$isQuota), falling back to device TTS", e)
                ttsPlayer.stop()
                deviceTtsFallback.speak(key, cleanText, speed, onFinished = onPlaybackFinished)
                if (useFish) {
                    val reason = msg.take(90).ifBlank { "request failed" }
                    emitEvent("Fish.audio: $reason — using device voice.")
                } else if (isQuota) {
                    emitEvent("Daily cloud voice limit reached — using device voice.")
                }
            } finally {
                if (_loadingTtsKey.value == key) {
                    _loadingTtsKey.value = null
                }
            }
        }
    }

    fun previewVoice(voiceName: String) {
        val key = "preview_$voiceName"
        if (playingTtsKey.value == key) {
            stop()
            return
        }
        toggleSpeakText(
            key = key,
            text = "Hello! I am $voiceName, your English tutor. Let's practice together.",
            expressive = false,
            voiceOverride = voiceName
        )
    }

    fun setCallAudioRouting(active: Boolean) {
        ttsPlayer.useCallAudioRouting = active
        deviceTtsFallback.setCallAudioRouting(active)
    }

    fun updateSpeed(speed: Float) {
        val safe = speed.coerceIn(0.6f, 1.75f)
        ttsPlayer.updateSpeed(safe)
        deviceTtsFallback.updateSpeed(safe)
    }

    fun stop() {
        ttsJob?.cancel()
        ttsJob = null
        _loadingTtsKey.value = null
        ttsPlayer.stop()
        deviceTtsFallback.stop()
    }

    fun shutdown() {
        stop()
        deviceTtsFallback.shutdown()
    }
}
