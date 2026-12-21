package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private const val TAG = "AudioTools"
private const val MAX_AUDIO_BYTES = 18 * 1024 * 1024

/**
 * Plays WAV, compressed, or raw PCM (24kHz 16-bit mono) audio bytes from Gemini TTS
 * with real-time playback speed updates (0.6x–1.75x).
 */
class TtsAudioPlayer(private val context: Context) {
    private var mediaPlayer: MediaPlayer? = null
    private var audioTrack: AudioTrack? = null
    private var tempFile: File? = null

    private val _playingKey = MutableStateFlow<String?>(null)
    val playingKey: StateFlow<String?> = _playingKey.asStateFlow()

    suspend fun playAudio(
        key: String,
        bytes: ByteArray,
        mimeType: String?,
        speed: Float = 1.0f,
        useVoiceCommunication: Boolean = false
    ) {
        stop()
        if (bytes.isEmpty()) return
        _playingKey.value = key
        val safeSpeed = speed.coerceIn(0.6f, 1.75f)
        val audioUsage = if (useVoiceCommunication) {
            AudioAttributes.USAGE_VOICE_COMMUNICATION
        } else {
            AudioAttributes.USAGE_MEDIA
        }

        val isWav = (bytes.size >= 4 &&
            bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte()) ||
            (mimeType?.contains("wav", ignoreCase = true) == true)

        val isCompressed = mimeType?.contains("mp3", ignoreCase = true) == true ||
            mimeType?.contains("mpeg", ignoreCase = true) == true ||
            mimeType?.contains("ogg", ignoreCase = true) == true ||
            mimeType?.contains("mp4", ignoreCase = true) == true ||
            mimeType?.contains("aac", ignoreCase = true) == true

        withContext(Dispatchers.IO) {
            try {
                if (isWav || isCompressed) {
                    val ext = when {
                        isWav -> ".wav"
                        mimeType?.contains("mp3", true) == true || mimeType?.contains("mpeg", true) == true -> ".mp3"
                        mimeType?.contains("ogg", true) == true -> ".ogg"
                        else -> ".m4a"
                    }
                    val out = File.createTempFile("gemini_tts_", ext, context.cacheDir)
                    FileOutputStream(out).use { it.write(bytes) }
                    tempFile = out

                    withContext(Dispatchers.Main) {
                        val mp = MediaPlayer().apply {
                            setAudioAttributes(
                                AudioAttributes.Builder()
                                    .setUsage(audioUsage)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                    .build()
                            )
                            setDataSource(out.absolutePath)
                            setOnCompletionListener {
                                if (_playingKey.value == key) stop()
                            }
                            setOnErrorListener { _, what, extra ->
                                Log.e(TAG, "MediaPlayer error: what=$what extra=$extra")
                                if (_playingKey.value == key) stop()
                                true
                            }
                            prepare()
                            applyMediaPlayerSpeed(this, safeSpeed)
                            start()
                        }
                        mediaPlayer = mp
                    }
                } else {
                    val sampleRate = Regex("rate=(\\d+)").find(mimeType.orEmpty())
                        ?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 24000
                    val minBuf = AudioTrack.getMinBufferSize(
                        sampleRate,
                        AudioFormat.CHANNEL_OUT_MONO,
                        AudioFormat.ENCODING_PCM_16BIT
                    ).coerceAtLeast(4096)

                    val track = AudioTrack.Builder()
                        .setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(audioUsage)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                        )
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(sampleRate)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .build()
                        )
                        .setBufferSizeInBytes(maxOf(minBuf, bytes.size))
                        .setTransferMode(AudioTrack.MODE_STATIC)
                        .build()

                    audioTrack = track
                    track.write(bytes, 0, bytes.size)
                    track.setNotificationMarkerPosition(bytes.size / 2)
                    track.setPlaybackPositionUpdateListener(object : AudioTrack.OnPlaybackPositionUpdateListener {
                        override fun onMarkerReached(t: AudioTrack?) {
                            if (_playingKey.value == key) stop()
                        }
                        override fun onPeriodicNotification(t: AudioTrack?) = Unit
                    })
                    track.play()
                    applyAudioTrackSpeed(track, safeSpeed)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to play Gemini TTS audio", e)
                stop()
            }
        }
    }

    /** Adjusts playback speed immediately even while audio is actively playing. */
    fun updateSpeed(speed: Float) {
        val safeSpeed = speed.coerceIn(0.6f, 1.75f)
        mediaPlayer?.let { applyMediaPlayerSpeed(it, safeSpeed) }
        audioTrack?.let { applyAudioTrackSpeed(it, safeSpeed) }
    }

    private fun applyMediaPlayerSpeed(mp: MediaPlayer, speed: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                val params = mp.playbackParams
                params.speed = speed
                params.pitch = 1.0f
                mp.playbackParams = params
            }.onFailure { Log.w(TAG, "Could not set MediaPlayer speed=$speed", it) }
        }
    }

    private fun applyAudioTrackSpeed(track: AudioTrack, speed: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                val params = track.playbackParams
                params.speed = speed
                params.pitch = 1.0f
                track.playbackParams = params
            }.onFailure { Log.w(TAG, "Could not set AudioTrack speed=$speed", it) }
        }
    }

    fun stop() {
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null

        runCatching { audioTrack?.stop() }
        runCatching { audioTrack?.release() }
        audioTrack = null

        runCatching { tempFile?.delete() }
        tempFile = null

        _playingKey.value = null
    }
}

/**
 * Records user speech to a compact mono AAC/M4A file in cacheDir for reliable Gemini transcription.
 */
class VoiceClipRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var currentFile: File? = null
    private var startedAtMs: Long = 0L

    fun isRecording(): Boolean = recorder != null

    fun startRecording(): Result<Unit> = runCatching {
        stopAndDiscard()
        val file = File.createTempFile("voice_clip_", ".m4a", context.cacheDir)
        currentFile = file
        val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        rec.apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioChannels(1)
            setAudioEncodingBitRate(48000)
            setAudioSamplingRate(16000)
            setMaxFileSize(MAX_AUDIO_BYTES.toLong())
            setOutputFile(file.absolutePath)
            prepare()
            start()
        }
        recorder = rec
        startedAtMs = System.currentTimeMillis()
    }

    fun currentAmplitudeNormalized(): Float {
        return try {
            val amp = recorder?.maxAmplitude ?: 0
            (amp / 16000f).coerceIn(0.08f, 1f)
        } catch (_: Exception) {
            0.08f
        }
    }

    fun elapsedSeconds(): Int {
        if (startedAtMs == 0L) return 0
        return ((System.currentTimeMillis() - startedAtMs) / 1000L).toInt()
    }

    fun elapsedMillis(): Long {
        if (startedAtMs == 0L) return 0L
        return System.currentTimeMillis() - startedAtMs
    }

    fun stopAndReadBytes(): Result<Pair<ByteArray, String>> = runCatching {
        val rec = recorder ?: error("No active recording.")
        val file = currentFile ?: error("Missing recorded audio file.")
        val durationMs = elapsedMillis()
        recorder = null
        startedAtMs = 0L
        try {
            rec.stop()
        } catch (e: Exception) {
            Log.w(TAG, "MediaRecorder stop error after ${durationMs}ms", e)
            runCatching { file.delete() }
            currentFile = null
            throw IllegalStateException("Please hold or speak for at least 1 second.")
        } finally {
            runCatching { rec.release() }
        }
        val bytes = file.readBytes()
        file.delete()
        currentFile = null
        require(bytes.size > 512) { "Recording was too short. Please try again." }
        require(bytes.size <= MAX_AUDIO_BYTES) { "Audio clip is too large (max 18MB)." }
        bytes to "audio/mp4"
    }

    fun stopAndDiscard() {
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        recorder = null
        startedAtMs = 0L
        runCatching { currentFile?.delete() }
        currentFile = null
    }
}
