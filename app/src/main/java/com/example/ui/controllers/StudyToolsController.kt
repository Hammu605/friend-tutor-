package com.example.ui.controllers

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import com.example.audio.SpeakerMatchOutcome
import com.example.audio.SpeakerProfileStore
import com.example.audio.SpeakerSample
import com.example.audio.VoiceClipRecorder
import com.example.data.AudioCoachingResult
import com.example.data.GeminiTutorService
import com.example.data.PhotoAnalysisResult
import com.example.data.SPEAKING_PROMPTS
import com.example.data.SpeakingPrompt
import com.example.data.TutorRepository
import com.example.data.UiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val TAG = "StudyToolsController"

/**
 * Isolated Photo Tutor, Speak & Transcribe Studio, and Speaker Voice Library module.
 */
class StudyToolsController(
    private val scope: CoroutineScope,
    private val aiService: GeminiTutorService,
    private val repository: TutorRepository,
    private val voiceRecorder: VoiceClipRecorder,
    private val speakerStore: SpeakerProfileStore,
    private val speechController: SpeechController,
    private val levelProvider: () -> String,
    private val emitEvent: (String) -> Unit
) {
    // Photo Tutor
    private val _selectedPhotoBitmap = MutableStateFlow<Bitmap?>(null)
    val selectedPhotoBitmap: StateFlow<Bitmap?> = _selectedPhotoBitmap.asStateFlow()

    private val _photoAnalysisState = MutableStateFlow<UiState<PhotoAnalysisResult>?>(null)
    val photoAnalysisState: StateFlow<UiState<PhotoAnalysisResult>?> = _photoAnalysisState.asStateFlow()

    // Speak & Transcribe
    private val _selectedPrompt = MutableStateFlow(SPEAKING_PROMPTS.first())
    val selectedPrompt: StateFlow<SpeakingPrompt> = _selectedPrompt.asStateFlow()

    private val _isRecordingClip = MutableStateFlow(false)
    val isRecordingClip: StateFlow<Boolean> = _isRecordingClip.asStateFlow()

    private val _recordingSeconds = MutableStateFlow(0)
    val recordingSeconds: StateFlow<Int> = _recordingSeconds.asStateFlow()

    private val _recordingAmplitude = MutableStateFlow(0.1f)
    val recordingAmplitude: StateFlow<Float> = _recordingAmplitude.asStateFlow()

    private val _coachingState = MutableStateFlow<UiState<AudioCoachingResult>?>(null)
    val coachingState: StateFlow<UiState<AudioCoachingResult>?> = _coachingState.asStateFlow()

    // Speaker Voices
    val savedSpeakerSamples: StateFlow<List<SpeakerSample>> = speakerStore.samples
    val playingSpeakerSampleId: StateFlow<String?> = speakerStore.playingSampleId

    private val _recognizedSpeakerBanner = MutableStateFlow<String?>(null)
    val recognizedSpeakerBanner: StateFlow<String?> = _recognizedSpeakerBanner.asStateFlow()

    private val _pendingUnknownSpeaker = MutableStateFlow<SpeakerMatchOutcome?>(null)
    val pendingUnknownSpeaker: StateFlow<SpeakerMatchOutcome?> = _pendingUnknownSpeaker.asStateFlow()

    private val _isRecordingSpeakerEnroll = MutableStateFlow(false)
    val isRecordingSpeakerEnroll: StateFlow<Boolean> = _isRecordingSpeakerEnroll.asStateFlow()

    private var meteringJob: Job? = null

    fun analyzePhoto(context: Context, uri: Uri) {
        scope.launch {
            _photoAnalysisState.value = UiState.Loading
            try {
                val bitmap = DictationController.loadScaledBitmapFromUri(context, uri)
                _selectedPhotoBitmap.value = bitmap
                val result = aiService.analyzePhotoForEnglish(bitmap, levelProvider())
                _photoAnalysisState.value = UiState.Success(result)
                repository.saveSession(
                    mode = "photo",
                    title = result.sceneTitle,
                    summary = result.description.take(580),
                    transcript = result.naturalSentence,
                    feedback = "Learned ${result.vocabulary.size} visual vocabulary terms.",
                    durationSeconds = 60,
                    score = 90
                )
            } catch (e: TimeoutCancellationException) {
                _photoAnalysisState.value = UiState.Error("Photo analysis timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Photo analysis failed", e)
                _photoAnalysisState.value = UiState.Error(e.localizedMessage ?: "Could not analyze photo.")
            }
        }
    }

    fun clearPhoto() {
        _selectedPhotoBitmap.value = null
        _photoAnalysisState.value = null
    }

    fun selectPrompt(prompt: SpeakingPrompt) {
        _selectedPrompt.value = prompt
        _coachingState.value = null
    }

    fun toggleSpeakStudioRecording() {
        if (_isRecordingClip.value) {
            stopAndAnalyzeClip()
        } else {
            speechController.stop()
            speakerStore.stopPlayback()
            _coachingState.value = null
            _recognizedSpeakerBanner.value = null
            voiceRecorder.startRecording()
                .onSuccess {
                    _isRecordingClip.value = true
                    _recordingSeconds.value = 0
                    meteringJob?.cancel()
                    meteringJob = scope.launch {
                        while (isActive && _isRecordingClip.value) {
                            _recordingSeconds.value = voiceRecorder.elapsedSeconds()
                            _recordingAmplitude.value = voiceRecorder.currentAmplitudeNormalized()
                            delay(100L)
                        }
                    }
                }
                .onFailure { emitEvent(it.message ?: "Unable to access microphone.") }
        }
    }

    private fun stopAndAnalyzeClip() {
        _isRecordingClip.value = false
        meteringJob?.cancel()
        val elapsed = _recordingSeconds.value.coerceAtLeast(1)
        voiceRecorder.stopAndReadBytes().onSuccess { (bytes, mime) ->
            scope.launch {
                launch {
                    val outcome = speakerStore.evaluateClip(bytes, elapsed)
                    if (outcome.isNewVoice) {
                        _pendingUnknownSpeaker.value = outcome
                    } else {
                        val pct = (outcome.similarity * 100).toInt().coerceIn(70, 99)
                        _recognizedSpeakerBanner.value = "Recognized voice: ${outcome.matchedSpeakerName} ($pct% match)"
                    }
                }
                _coachingState.value = UiState.Loading
                try {
                    val coaching = aiService.transcribeAndCoachAudio(bytes, mime, _selectedPrompt.value.promptText, levelProvider())
                    _coachingState.value = UiState.Success(coaching)
                    repository.saveSession(
                        mode = "transcribe",
                        title = _selectedPrompt.value.title,
                        summary = coaching.strengths.ifBlank { "Pronunciation & fluency check." },
                        transcript = coaching.transcript,
                        feedback = "${coaching.grammarTips} ${coaching.pronunciationTips}".trim(),
                        durationSeconds = elapsed,
                        score = coaching.fluencyScore
                    )
                } catch (e: TimeoutCancellationException) {
                    _coachingState.value = UiState.Error("Audio analysis timed out. Please try again.")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _coachingState.value = UiState.Error(e.localizedMessage ?: "Audio transcription failed.")
                }
            }
        }.onFailure { err ->
            _coachingState.value = UiState.Error(err.message ?: "Could not process recorded audio.")
        }
    }

    fun toggleEnrollSpeakerRecording() {
        if (_isRecordingSpeakerEnroll.value) {
            _isRecordingSpeakerEnroll.value = false
            val elapsed = voiceRecorder.elapsedSeconds().coerceAtLeast(1)
            voiceRecorder.stopAndReadBytes().onSuccess { (bytes, _) ->
                scope.launch {
                    val outcome = speakerStore.evaluateClip(bytes, elapsed)
                    if (outcome.isNewVoice) {
                        _pendingUnknownSpeaker.value = outcome
                    } else {
                        _recognizedSpeakerBanner.value = "Recognized voice: ${outcome.matchedSpeakerName}"
                        emitEvent("Welcome back, ${outcome.matchedSpeakerName}! Voice matched.")
                    }
                }
            }.onFailure { emitEvent(it.message ?: "Recording failed.") }
        } else {
            speechController.stop()
            speakerStore.stopPlayback()
            voiceRecorder.startRecording()
                .onSuccess { _isRecordingSpeakerEnroll.value = true }
                .onFailure { emitEvent(it.message ?: "Microphone unavailable.") }
        }
    }

    fun savePendingSpeakerSample(name: String) {
        val pending = _pendingUnknownSpeaker.value ?: return
        _pendingUnknownSpeaker.value = null
        scope.launch {
            val saved = speakerStore.saveNamedSample(name, pending.pendingSampleBytes, pending.pendingFingerprint, pending.pendingDurationSec)
            _recognizedSpeakerBanner.value = "Saved voice sample for ${saved.speakerName}"
            emitEvent("Saved ${saved.speakerName}'s voice sample!")
        }
    }

    fun dismissPendingSpeaker() { _pendingUnknownSpeaker.value = null }
    fun togglePlaySpeakerSample(sample: SpeakerSample) {
        speechController.stop()
        speakerStore.togglePlayback(sample)
    }
    fun renameSpeaker(speakerId: String, newName: String) {
        speakerStore.renameSpeaker(speakerId, newName)
        emitEvent("Speaker renamed to $newName")
    }
    fun deleteSpeakerSample(sample: SpeakerSample) {
        speakerStore.deleteSample(sample.id)
        emitEvent("Deleted audio sample")
    }
}
