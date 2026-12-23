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
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

private const val TAG = "BargeInDetector"
private const val SAMPLE_RATE = 16000
private const val STARTUP_IGNORE_MS = 400L
private const val REQUIRED_CONSECUTIVE_HITS = 2
private const val RMS_THRESHOLD_HEADSET_OR_EAR = 0.042f
private const val RMS_THRESHOLD_SPEAKER = 0.085f

/**
 * Lightweight hardware-AEC barge-in listener used ONLY while Fish.audio TTS is playing.
 * Each monitor coroutine owns its own local [AudioRecord] and audio effects so an older
 * cancelled monitor can never release a newer monitor's hardware instance.
 */
class BargeInDetector {
    @Volatile
    private var monitorJob: Job? = null

    @SuppressLint("MissingPermission")
    fun start(
        scope: CoroutineScope,
        isSpeakerOn: Boolean,
        onInterrupt: () -> Unit
    ) {
        val previousJob = monitorJob
        previousJob?.cancel()
        val threshold = if (isSpeakerOn) RMS_THRESHOLD_SPEAKER else RMS_THRESHOLD_HEADSET_OR_EAR
        val newJob = scope.launch(Dispatchers.IO) {
            // Ensure any prior monitor exits and releases its local AudioRecord first.
            if (previousJob != null) {
                runCatching { previousJob.cancelAndJoin() }
            }
            if (!isActive) return@launch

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

            var echoCanceler: AcousticEchoCanceler? = null
            var noiseSuppressor: NoiseSuppressor? = null
            val released = AtomicBoolean(false)

            // Wake up a blocking read() on cancellation without touching any other coroutine's AudioRecord.
            val completionHandle = coroutineContext.job.invokeOnCompletion { cause ->
                if (cause != null && !released.get()) {
                    runCatching { record.stop() }
                }
            }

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
                completionHandle.dispose()
                released.set(true)
                runCatching { echoCanceler?.release() }
                runCatching { noiseSuppressor?.release() }
                runCatching { record.stop() }
                runCatching { record.release() }
            }

            if (interrupted && isActive) {
                onInterrupt()
            }
        }
        monitorJob = newJob
    }

    fun stop() {
        val job = monitorJob
        monitorJob = null
        job?.cancel()
    }

    suspend fun stopAndAwait() {
        val job = monitorJob
        monitorJob = null
        if (job != null) {
            runCatching { job.cancelAndJoin() }
        }
    }
}
