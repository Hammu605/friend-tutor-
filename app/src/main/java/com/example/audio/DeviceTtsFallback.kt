package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Reliable on-device Android TextToSpeech fallback so speaker buttons and live calls
 * keep speaking smoothly even if Fish.audio or cloud voice fails temporarily.
 */
class DeviceTtsFallback(context: Context) : TextToSpeech.OnInitListener {
    private var engine: TextToSpeech? = null
    private var isReady = false
    private var pendingSpeak: PendingUtterance? = null

    @Volatile
    private var activeFinishCallback: (() -> Unit)? = null

    private var useCallAudioRouting: Boolean = false

    private val _playingKey = MutableStateFlow<String?>(null)
    val playingKey: StateFlow<String?> = _playingKey.asStateFlow()

    private data class PendingUtterance(
        val key: String,
        val text: String,
        val speed: Float,
        val onFinished: (() -> Unit)?
    )

    init {
        runCatching {
            engine = TextToSpeech(context.applicationContext, this)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            isReady = true
            engine?.language = Locale.US
            applyAudioAttributes()
            engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    _playingKey.value = utteranceId
                }

                override fun onDone(utteranceId: String?) {
                    if (_playingKey.value == utteranceId) {
                        _playingKey.value = null
                        val cb = activeFinishCallback
                        activeFinishCallback = null
                        cb?.invoke()
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    if (_playingKey.value == utteranceId) {
                        _playingKey.value = null
                        val cb = activeFinishCallback
                        activeFinishCallback = null
                        cb?.invoke()
                    }
                }
            })
            pendingSpeak?.let { pending ->
                pendingSpeak = null
                speak(pending.key, pending.text, pending.speed, pending.onFinished)
            }
        }
    }

    fun setCallAudioRouting(active: Boolean) {
        useCallAudioRouting = active
        if (isReady) {
            applyAudioAttributes()
        }
    }

    private fun applyAudioAttributes() {
        runCatching {
            engine?.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(
                        if (useCallAudioRouting) AudioAttributes.USAGE_VOICE_COMMUNICATION
                        else AudioAttributes.USAGE_MEDIA
                    )
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
        }
    }

    fun speak(
        key: String,
        text: String,
        speed: Float = 1.0f,
        onFinished: (() -> Unit)? = null
    ) {
        val clean = text.trim()
        if (clean.isEmpty()) {
            onFinished?.invoke()
            return
        }
        if (!isReady) {
            pendingSpeak = PendingUtterance(key, clean, speed, onFinished)
            return
        }
        val tts = engine ?: run {
            onFinished?.invoke()
            return
        }
        tts.setSpeechRate(speed.coerceIn(0.6f, 1.75f))
        tts.setPitch(1.0f)
        _playingKey.value = key
        activeFinishCallback = onFinished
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
        activeFinishCallback = null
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
