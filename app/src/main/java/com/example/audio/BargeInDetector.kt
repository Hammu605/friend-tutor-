package com.example.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sqrt

private const val TAG = "BargeInDetector"
private const val SAMPLE_RATE = 16000
private const val STARTUP_IGNORE_MS = 500L
private const val REQUIRED_CONSECUTIVE_HITS = 3
private const val RMS_THRESHOLD_HEADSET_OR_EAR = 0.085f
private const val RMS_THRESHOLD_SPEAKER = 0.165f

/**
 * Lightweight hardware-AEC barge-in listener used ONLY while Fish.audio TTS is playing.
 * The moment the learner starts speaking over the tutor, it triggers [onInterrupt]
 * so Fish.audio stops immediately just like Built-in Gemini Live!
 */
class BargeInDetector {
    private var monitorJob: Job? = null
    @Volatile
    private var activeRecord: AudioRecord? = null
    @Volatile
    private var echoCanceler: AcousticEchoCanceler? = null
    @Volatile
    private var noiseSuppressor: NoiseSuppressor? = null

    @SuppressLint("MissingPermission")
    fun start(
        scope: CoroutineScope,
        isSpeakerOn: Boolean,
        onInterrupt: () -> Unit
    ) {
        stop()
        val threshold = if (isSpeakerOn) RMS_THRESHOLD_SPEAKER else RMS_THRESHOLD_HEADSET_OR_EAR
        monitorJob = scope.launch(Dispatchers.IO) {
            val minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) return@launch
            val bufferSize = maxOf(minBuf, 3200)
            val record = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )
            }.getOrNull() ?: return@launch

            if (record.state != AudioRecord.STATE_INITIALIZED) {
                runCatching { record.release() }
                return@launch
            }

            activeRecord = record
            runCatching {
                if (AcousticEchoCanceler.isAvailable()) {
                    echoCanceler = AcousticEchoCanceler.create(record.audioSessionId)?.apply {
                        enabled = true
                    }
                }
            }
            runCatching {
                if (NoiseSuppressor.isAvailable()) {
                    noiseSuppressor = NoiseSuppressor.create(record.audioSessionId)?.apply {
                        enabled = true
                    }
                }
            }

            val samples = ShortArray(1280) // ~80ms chunk at 16kHz
            val startedAt = System.currentTimeMillis()
            var consecutiveHits = 0
            var interrupted = false

            try {
                record.startRecording()
                while (isActive && !interrupted) {
                    val read = record.read(samples, 0, samples.size)
                    if (read <= 0) continue
                    if (System.currentTimeMillis() - startedAt < STARTUP_IGNORE_MS) continue

                    var sumSq = 0.0
                    for (i in 0 until read) {
                        val v = samples[i] / 32768.0
                        sumSq += v * v
                    }
                    val rms = sqrt(sumSq / read).toFloat()
                    if (rms >= threshold) {
                        consecutiveHits += 1
                        if (consecutiveHits >= REQUIRED_CONSECUTIVE_HITS) {
                            interrupted = true
                            Log.d(TAG, "Barge-in detected (rms=$rms, speaker=$isSpeakerOn)")
                        }
                    } else {
                        consecutiveHits = 0
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Barge-in monitor stopped", t)
            } finally {
                releaseHardware()
            }

            if (interrupted && isActive) {
                onInterrupt()
            }
        }
    }

    fun stop() {
        val job = monitorJob
        monitorJob = null
        job?.cancel()
        releaseHardware()
    }

    suspend fun stopAndAwait() {
        val job = monitorJob
        monitorJob = null
        if (job != null) {
            releaseHardware()
            runCatching { job.cancelAndJoin() }
        } else {
            releaseHardware()
        }
    }

    private fun releaseHardware() {
        val rec = activeRecord
        activeRecord = null
        runCatching { echoCanceler?.release() }
        echoCanceler = null
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null
        if (rec != null) {
            runCatching { rec.stop() }
            runCatching { rec.release() }
        }
    }
}
