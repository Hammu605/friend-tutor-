package com.example.audio

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Reliable on-device Android TextToSpeech fallback so speaker buttons keep working
 * smoothly even if Gemini TTS free-tier quota is temporarily exhausted.
 */
class DeviceTtsFallback(context: Context) : TextToSpeech.OnInitListener {
    private var engine: TextToSpeech? = null
    private var isReady = false
    private var pendingSpeak: Triple<String, String, Float>? = null

    private val _playingKey = MutableStateFlow<String?>(null)
    val playingKey: StateFlow<String?> = _playingKey.asStateFlow()

    init {
        runCatching {
            engine = TextToSpeech(context.applicationContext, this)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            isReady = true
            engine?.language = Locale.US
            engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    _playingKey.value = utteranceId
                }

                override fun onDone(utteranceId: String?) {
                    if (_playingKey.value == utteranceId) _playingKey.value = null
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    if (_playingKey.value == utteranceId) _playingKey.value = null
                }
            })
            pendingSpeak?.let { (key, text, speed) ->
                pendingSpeak = null
                speak(key, text, speed)
            }
        }
    }

    fun speak(key: String, text: String, speed: Float = 1.0f) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        if (!isReady) {
            pendingSpeak = Triple(key, clean, speed)
            return
        }
        val tts = engine ?: return
        tts.setSpeechRate(speed.coerceIn(0.6f, 1.75f))
        tts.setPitch(1.0f)
        _playingKey.value = key
        val params = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, key)
        }
        tts.speak(clean, TextToSpeech.QUEUE_FLUSH, params, key)
    }

    fun updateSpeed(speed: Float) {
        engine?.setSpeechRate(speed.coerceIn(0.6f, 1.75f))
    }

    fun stop() {
        pendingSpeak = null
        runCatching { engine?.stop() }
        _playingKey.value = null
    }

    fun shutdown() {
        stop()
        runCatching { engine?.shutdown() }
        engine = null
        isReady = false
    }
}
