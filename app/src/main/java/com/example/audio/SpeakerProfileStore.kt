package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaPlayer
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlin.math.abs
import kotlin.math.sqrt

private const val TAG = "SpeakerProfileStore"
private const val MATCH_THRESHOLD = 0.80f

data class SpeakerSample(
    val id: String,
    val speakerId: String,
    val speakerName: String,
    val filePath: String,
    val createdAtMs: Long,
    val durationSec: Int,
    val fingerprint: FloatArray
)

data class SpeakerMatchOutcome(
    val matchedSpeakerId: String?,
    val matchedSpeakerName: String?,
    val similarity: Float,
    val isNewVoice: Boolean,
    val pendingSampleBytes: ByteArray,
    val pendingFingerprint: FloatArray,
    val pendingDurationSec: Int
)

/**
 * Stores named speaker voice samples locally on device and computes lightweight acoustic
 * voiceprints (RMS energy profile, zero-crossing rate, dynamic bands) to tell speakers apart.
 */
class SpeakerProfileStore(private val context: Context) {
    private val speakersDir = File(context.filesDir, "speakers").apply { mkdirs() }
    private val indexFile = File(speakersDir, "index.json")

    private val _samples = MutableStateFlow<List<SpeakerSample>>(emptyList())
    val samples: StateFlow<List<SpeakerSample>> = _samples.asStateFlow()

    private val _playingSampleId = MutableStateFlow<String?>(null)
    val playingSampleId: StateFlow<String?> = _playingSampleId.asStateFlow()

    private var samplePlayer: MediaPlayer? = null

    init {
        loadIndex()
    }

    private fun loadIndex() {
        runCatching {
            if (!indexFile.exists()) {
                _samples.value = emptyList()
                return
            }
            val arr = JSONArray(indexFile.readText())
            val loaded = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val path = obj.optString("filePath")
                    if (!File(path).exists()) continue
                    val fpArr = obj.optJSONArray("fingerprint")
                    val fp = FloatArray(fpArr?.length() ?: 0) { idx ->
                        fpArr?.optDouble(idx, 0.0)?.toFloat() ?: 0f
                    }
                    add(
                        SpeakerSample(
                            id = obj.optString("id"),
                            speakerId = obj.optString("speakerId"),
                            speakerName = obj.optString("speakerName"),
                            filePath = path,
                            createdAtMs = obj.optLong("createdAtMs"),
                            durationSec = obj.optInt("durationSec", 1),
                            fingerprint = fp
                        )
                    )
                }
            }
            _samples.value = loaded.sortedByDescending { it.createdAtMs }
        }.onFailure {
            Log.e(TAG, "Failed loading speaker index", it)
            _samples.value = emptyList()
        }
    }

    private fun persistIndex(list: List<SpeakerSample>) {
        runCatching {
            val arr = JSONArray()
            list.forEach { sample ->
                val obj = JSONObject().apply {
                    put("id", sample.id)
                    put("speakerId", sample.speakerId)
                    put("speakerName", sample.speakerName)
                    put("filePath", sample.filePath)
                    put("createdAtMs", sample.createdAtMs)
                    put("durationSec", sample.durationSec)
                    val fpArr = JSONArray()
                    sample.fingerprint.forEach { fpArr.put(it.toDouble()) }
                    put("fingerprint", fpArr)
                }
                arr.put(obj)
            }
            indexFile.writeText(arr.toString())
        }.onFailure {
            Log.e(TAG, "Failed saving speaker index", it)
        }
    }

    suspend fun evaluateClip(bytes: ByteArray, durationSec: Int): SpeakerMatchOutcome =
        withContext(Dispatchers.IO) {
            val fingerprint = extractFingerprintFromEncodedAudio(bytes)
            val existing = _samples.value
            if (existing.isEmpty()) {
                return@withContext SpeakerMatchOutcome(
                    matchedSpeakerId = null,
                    matchedSpeakerName = null,
                    similarity = 0f,
                    isNewVoice = true,
                    pendingSampleBytes = bytes,
                    pendingFingerprint = fingerprint,
                    pendingDurationSec = durationSec
                )
            }

            // Compare against per-speaker average voiceprint
            val grouped = existing.groupBy { it.speakerId }
            var bestId: String? = null
            var bestName: String? = null
            var bestSim = -1f

            for ((speakerId, list) in grouped) {
                val bestForSpeaker = list.maxOfOrNull { cosineSimilarity(fingerprint, it.fingerprint) } ?: -1f
                if (bestForSpeaker > bestSim) {
                    bestSim = bestForSpeaker
                    bestId = speakerId
                    bestName = list.first().speakerName
                }
            }

            val isMatch = bestSim >= MATCH_THRESHOLD && bestId != null
            SpeakerMatchOutcome(
                matchedSpeakerId = if (isMatch) bestId else null,
                matchedSpeakerName = if (isMatch) bestName else null,
                similarity = bestSim.coerceAtLeast(0f),
                isNewVoice = !isMatch,
                pendingSampleBytes = bytes,
                pendingFingerprint = fingerprint,
                pendingDurationSec = durationSec
            )
        }

    suspend fun saveNamedSample(
        name: String,
        audioBytes: ByteArray,
        fingerprint: FloatArray,
        durationSec: Int,
        existingSpeakerId: String? = null
    ): SpeakerSample = withContext(Dispatchers.IO) {
        val cleanName = name.trim().take(50).ifBlank { "Speaker" }
        val matchingExisting = _samples.value.firstOrNull {
            (existingSpeakerId != null && it.speakerId == existingSpeakerId) ||
                it.speakerName.equals(cleanName, ignoreCase = true)
        }
        val speakerId = matchingExisting?.speakerId ?: UUID.randomUUID().toString()
        val sampleId = UUID.randomUUID().toString()
        val safeFile = File(speakersDir, "sample_${sampleId}.m4a")
        FileOutputStream(safeFile).use { it.write(audioBytes) }

        val sample = SpeakerSample(
            id = sampleId,
            speakerId = speakerId,
            speakerName = matchingExisting?.speakerName ?: cleanName,
            filePath = safeFile.absolutePath,
            createdAtMs = System.currentTimeMillis(),
            durationSec = durationSec.coerceAtLeast(1),
            fingerprint = fingerprint
        )

        val updated = (listOf(sample) + _samples.value).sortedByDescending { it.createdAtMs }
        _samples.value = updated
        persistIndex(updated)
        sample
    }

    fun renameSpeaker(speakerId: String, newName: String) {
        val clean = newName.trim().take(50)
        if (clean.isBlank()) return
        val updated = _samples.value.map { sample ->
            if (sample.speakerId == speakerId) sample.copy(speakerName = clean) else sample
        }
        _samples.value = updated
        persistIndex(updated)
    }

    fun deleteSample(sampleId: String) {
        if (_playingSampleId.value == sampleId) stopPlayback()
        val target = _samples.value.firstOrNull { it.id == sampleId }
        if (target != null) {
            runCatching { File(target.filePath).delete() }
        }
        val updated = _samples.value.filterNot { it.id == sampleId }
        _samples.value = updated
        persistIndex(updated)
    }

    fun togglePlayback(sample: SpeakerSample) {
        if (_playingSampleId.value == sample.id) {
            stopPlayback()
            return
        }
        stopPlayback()
        val file = File(sample.filePath)
        if (!file.exists()) return
        runCatching {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(file.absolutePath)
                setOnCompletionListener { stopPlayback() }
                setOnErrorListener { _, _, _ ->
                    stopPlayback()
                    true
                }
                prepare()
                start()
            }
            samplePlayer = mp
            _playingSampleId.value = sample.id
        }.onFailure {
            Log.e(TAG, "Failed playing speaker sample", it)
            stopPlayback()
        }
    }

    fun stopPlayback() {
        runCatching { samplePlayer?.stop() }
        runCatching { samplePlayer?.release() }
        samplePlayer = null
        _playingSampleId.value = null
    }

    /**
     * Decodes encoded M4A/AAC bytes briefly to extract a compact 8-feature acoustic voiceprint:
     * RMS energy, peak ratio, zero-crossing rate, and 5 amplitude-delta band energies.
     */
    private fun extractFingerprintFromEncodedAudio(audioBytes: ByteArray): FloatArray {
        val temp = File.createTempFile("fp_", ".m4a", context.cacheDir)
        return try {
            FileOutputStream(temp).use { it.write(audioBytes) }
            val pcm = decodeToPcmShorts(temp, maxSamples = 48_000)
            if (pcm.isEmpty()) fallbackByteFingerprint(audioBytes)
            else computeAcousticVector(pcm)
        } catch (e: Exception) {
            Log.w(TAG, "PCM decode fallback to compact byte profile", e)
            fallbackByteFingerprint(audioBytes)
        } finally {
            runCatching { temp.delete() }
        }
    }

    private fun decodeToPcmShorts(file: File, maxSamples: Int): ShortArray {
        val extractor = MediaExtractor()
        extractor.setDataSource(file.absolutePath)
        var trackIndex = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith("audio/")) {
                trackIndex = i
                format = f
                break
            }
        }
        if (trackIndex < 0 || format == null) {
            extractor.release()
            return ShortArray(0)
        }
        extractor.selectTrack(trackIndex)
        val mime = format.getString(MediaFormat.KEY_MIME) ?: return ShortArray(0)
        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        val collected = ArrayList<Short>(minOf(maxSamples, 16_000))
        val bufferInfo = MediaCodec.BufferInfo()
        var sawInputEOS = false
        var sawOutputEOS = false

        try {
            while (!sawOutputEOS && collected.size < maxSamples) {
                if (!sawInputEOS) {
                    val inIdx = codec.dequeueInputBuffer(5000)
                    if (inIdx >= 0) {
                        val inBuf: ByteBuffer? = codec.getInputBuffer(inIdx)
                        val sampleSize = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            sawInputEOS = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 5000)
                if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && bufferInfo.size > 0) {
                        val slice = outBuf.duplicate()
                        slice.position(bufferInfo.offset)
                        slice.limit(bufferInfo.offset + bufferInfo.size)
                        val shorts = slice.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        while (shorts.hasRemaining() && collected.size < maxSamples) {
                            collected.add(shorts.get())
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        sawOutputEOS = true
                    }
                }
            }
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            runCatching { extractor.release() }
        }
        return collected.toShortArray()
    }

    private fun computeAcousticVector(pcm: ShortArray): FloatArray {
        val n = pcm.size.toDouble()
        var sumSq = 0.0
        var zcr = 0
        var peak = 1.0
        val diffBands = DoubleArray(5)
        var prev = pcm[0].toDouble() / 32768.0
        var activeFrames = 0

        for (i in 1 until pcm.size) {
            val v = pcm[i].toDouble() / 32768.0
            sumSq += v * v
            val av = abs(v)
            if (av > peak) peak = av
            if (av > 0.03) activeFrames++
            if ((v >= 0 && prev < 0) || (v < 0 && prev >= 0)) zcr++
            val d = abs(v - prev)
            when {
                d < 0.015 -> diffBands[0] += d
                d < 0.04 -> diffBands[1] += d
                d < 0.08 -> diffBands[2] += d
                d < 0.16 -> diffBands[3] += d
                else -> diffBands[4] += d
            }
            prev = v
        }

        val rms = sqrt(sumSq / n).toFloat()
        val zcrRate = (zcr.toDouble() / n).toFloat()
        val crest = (peak / (rms + 0.001)).toFloat()
        val activity = (activeFrames.toDouble() / n).toFloat()
        val bandSum = diffBands.sum().coerceAtLeast(1e-6)
        val raw = floatArrayOf(
            rms * 4f,
            zcrRate * 3f,
            crest * 0.25f,
            activity * 2f,
            (diffBands[0] / bandSum).toFloat(),
            (diffBands[1] / bandSum).toFloat(),
            (diffBands[2] / bandSum).toFloat(),
            (diffBands[3] / bandSum).toFloat(),
            (diffBands[4] / bandSum).toFloat()
        )
        return normalize(raw)
    }

    private fun fallbackByteFingerprint(bytes: ByteArray): FloatArray {
        val buckets = FloatArray(8)
        val step = (bytes.size / 256).coerceAtLeast(1)
        var i = 0
        while (i < bytes.size) {
            val unsigned = bytes[i].toInt() and 0xFF
            buckets[unsigned / 32] += 1f
            i += step
        }
        return normalize(buckets)
    }

    private fun normalize(v: FloatArray): FloatArray {
        var sumSq = 0f
        for (x in v) sumSq += x * x
        val norm = sqrt(sumSq).coerceAtLeast(1e-6f)
        return FloatArray(v.size) { v[it] / norm }
    }

    private fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        if (a.isEmpty() || b.isEmpty() || a.size != b.size) return 0f
        var dot = 0f
        var normA = 0f
        var normB = 0f
        for (i in a.indices) {
            dot += a[i] * b[i]
            normA += a[i] * a[i]
            normB += b[i] * b[i]
        }
        return (dot / (sqrt(normA) * sqrt(normB)).coerceAtLeast(1e-6f)).coerceIn(-1f, 1f)
    }
}
