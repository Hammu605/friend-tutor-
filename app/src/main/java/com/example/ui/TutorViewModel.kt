package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.TtsAudioPlayer
import com.example.audio.VoiceClipRecorder
import com.example.data.AudioCoachingResult
import com.example.data.ChatMessage
import com.example.data.DAILY_WORDS
import com.example.data.DEFAULT_SCENARIOS
import com.example.data.DailyWord
import com.example.data.GeminiTutorService
import com.example.data.PhotoAnalysisResult
import com.example.data.PracticeSession
import com.example.data.SPEAKING_PROMPTS
import com.example.data.SpeakingPrompt
import com.example.data.TutorRepository
import com.example.data.TutorScenario
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.data.VocabCard
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.content
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.UUID

private const val TAG = "TutorViewModel"
private const val STOP_TIMEOUT_MILLIS = 5000L

enum class LiveConnectionState {
    IDLE,
    CONNECTING,
    LIVE,
    MUTED,
    ERROR
}

@OptIn(PublicPreviewAPI::class)
class TutorViewModel(
    private val repository: TutorRepository,
    private val aiService: GeminiTutorService,
    private val ttsPlayer: TtsAudioPlayer,
    private val voiceRecorder: VoiceClipRecorder,
    private val currentUserId: String,
) : ViewModel() {

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val events: SharedFlow<String> = _events.asSharedFlow()

    val playingTtsKey: StateFlow<String?> = ttsPlayer.playingKey
    private val _loadingTtsKey = MutableStateFlow<String?>(null)
    val loadingTtsKey: StateFlow<String?> = _loadingTtsKey.asStateFlow()

    // --- Firestore Live Flows with two-tier CancellationException unwrapping ---

    val profileState: StateFlow<UiState<UserProfile?>> = repository.observeProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Error observing profile", root)
            emit(UiState.Error(root.message ?: "Failed to load profile"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val vocabState: StateFlow<UiState<List<VocabCard>>> = repository.observeVocab(currentUserId)
        .map<List<VocabCard>, UiState<List<VocabCard>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Error observing vocab", root)
            emit(UiState.Error(root.message ?: "Failed to load vocabulary"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val sessionsState: StateFlow<UiState<List<PracticeSession>>> = repository.observeSessions(currentUserId)
        .map<List<PracticeSession>, UiState<List<PracticeSession>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Error observing sessions", root)
            emit(UiState.Error(root.message ?: "Failed to load practice history"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val dailyWord: DailyWord = DAILY_WORDS[Calendar.getInstance().get(Calendar.DAY_OF_YEAR) % DAILY_WORDS.size]

    init {
        viewModelScope.launch {
            repository.ensureProfileExists().onFailure { err ->
                Log.w(TAG, "ensureProfileExists failed", err)
            }
        }
    }

    private fun currentProfileOrNull(): UserProfile? =
        (profileState.value as? UiState.Success)?.data

    private fun currentLevel(): String = currentProfileOrNull()?.level ?: "B1"
    private fun currentVoice(): String = currentProfileOrNull()?.preferredVoice ?: "Kore"

    // --- Profile & Preferences ---

    fun updatePreferences(level: String, dailyGoalMinutes: Int, preferredVoice: String, displayName: String? = null) {
        viewModelScope.launch {
            repository.updatePreferences(level, dailyGoalMinutes, preferredVoice, displayName)
                .onSuccess { _events.tryEmit("Preferences updated") }
                .onFailure { _events.tryEmit(it.message ?: "Could not update preferences") }
        }
    }

    // --- Vocabulary CRUD ---

    fun saveVocabCard(
        word: String,
        phonetic: String,
        partOfSpeech: String,
        definition: String,
        example: String,
        source: String
    ) {
        viewModelScope.launch {
            repository.saveVocabCard(word, phonetic, partOfSpeech, definition, example, source)
                .onSuccess { _events.tryEmit("Saved \"$word\" to your word bank") }
                .onFailure { _events.tryEmit(it.message ?: "Could not save word") }
        }
    }

    fun toggleVocabStatus(card: VocabCard) {
        viewModelScope.launch {
            repository.toggleVocabStatus(card.id, card.status)
                .onFailure { _events.tryEmit(it.message ?: "Could not update word status") }
        }
    }

    fun deleteVocabCard(card: VocabCard) {
        viewModelScope.launch {
            repository.deleteVocabCard(card.id)
                .onSuccess { _events.tryEmit("Removed \"${card.word}\"") }
                .onFailure { _events.tryEmit(it.message ?: "Could not remove word") }
        }
    }

    fun deleteSession(session: PracticeSession) {
        viewModelScope.launch {
            repository.deleteSession(session.id)
                .onSuccess { _events.tryEmit("Session deleted") }
                .onFailure { _events.tryEmit(it.message ?: "Could not delete session") }
        }
    }

    // --- Gemini Expressive TTS ---

    fun toggleSpeakText(key: String, text: String, expressive: Boolean = true) {
        if (playingTtsKey.value == key) {
            ttsPlayer.stop()
            return
        }
        viewModelScope.launch {
            _loadingTtsKey.value = key
            try {
                val audio = aiService.synthesizeSpeech(
                    text = text,
                    voiceName = currentVoice(),
                    expressive = expressive
                )
                ttsPlayer.playAudio(key, audio.bytes, audio.mimeType)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "TTS timed out", e)
                _events.tryEmit("Speech synthesis timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "TTS failed", e)
                _events.tryEmit(e.localizedMessage ?: "Could not generate speech audio.")
            } finally {
                if (_loadingTtsKey.value == key) {
                    _loadingTtsKey.value = null
                }
            }
        }
    }

    fun stopSpeech() {
        ttsPlayer.stop()
    }

    // --- Multi-Turn AI Chat Tutor ---

    private val _selectedScenario = MutableStateFlow(DEFAULT_SCENARIOS.first())
    val selectedScenario: StateFlow<TutorScenario> = _selectedScenario.asStateFlow()

    private val _chatMessages = MutableStateFlow(
        listOf(
            ChatMessage(
                id = UUID.randomUUID().toString(),
                fromUser = false,
                text = DEFAULT_SCENARIOS.first().starterMessage
            )
        )
    )
    val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages.asStateFlow()

    private val _isChatSending = MutableStateFlow(false)
    val isChatSending: StateFlow<Boolean> = _isChatSending.asStateFlow()

    private val _chatError = MutableStateFlow<String?>(null)
    val chatError: StateFlow<String?> = _chatError.asStateFlow()

    private val chatHistory = mutableListOf<Content>()
    private var chatStartedAtMs: Long = System.currentTimeMillis()

    fun selectScenario(scenario: TutorScenario) {
        _selectedScenario.value = scenario
        chatHistory.clear()
        chatStartedAtMs = System.currentTimeMillis()
        _chatError.value = null
        _chatMessages.value = listOf(
            ChatMessage(
                id = UUID.randomUUID().toString(),
                fromUser = false,
                text = scenario.starterMessage
            )
        )
    }

    fun sendChatMessage(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty() || _isChatSending.value) return
        _chatError.value = null
        _isChatSending.value = true

        val userMsg = ChatMessage(id = UUID.randomUUID().toString(), fromUser = true, text = text)
        val placeholderId = UUID.randomUUID().toString()
        _chatMessages.value = _chatMessages.value + userMsg + ChatMessage(
            id = placeholderId,
            fromUser = false,
            text = "",
            streaming = true
        )

        viewModelScope.launch {
            try {
                val reply = aiService.sendTutorChatTurn(
                    history = chatHistory.toList(),
                    userMessage = text,
                    scenario = _selectedScenario.value,
                    level = currentLevel()
                )
                chatHistory.add(content("user") { text(text) })
                chatHistory.add(content("model") { text(reply.reply) })

                _chatMessages.value = _chatMessages.value.map { msg ->
                    if (msg.id == placeholderId) {
                        msg.copy(
                            text = reply.reply,
                            streaming = false
                        )
                    } else if (msg.id == userMsg.id) {
                        msg.copy(
                            correction = reply.correction,
                            naturalUpgrade = reply.naturalUpgrade
                        )
                    } else msg
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Chat timed out", e)
                removeMessage(placeholderId)
                _chatError.value = "Tutor timed out. Please try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chat turn failed", e)
                removeMessage(placeholderId)
                _chatError.value = e.localizedMessage ?: "Failed to reach tutor."
            } finally {
                _isChatSending.value = false
            }
        }
    }

    private fun removeMessage(id: String) {
        _chatMessages.value = _chatMessages.value.filterNot { it.id == id }
    }

    fun saveCurrentChatSession() {
        val msgs = _chatMessages.value
        if (msgs.size <= 1) {
            _events.tryEmit("Send at least one message before saving this session.")
            return
        }
        val durationSec = ((System.currentTimeMillis() - chatStartedAtMs) / 1000L).toInt().coerceAtLeast(30)
        val transcript = msgs.joinToString("\n") {
            (if (it.fromUser) "You: " else "Tutor: ") + it.text
        }.take(3900)
        val tips = msgs.mapNotNull { it.correction }.take(4).joinToString(" • ").take(1400)
        viewModelScope.launch {
            repository.saveSession(
                mode = "chat",
                title = "${_selectedScenario.value.title} Chat",
                summary = "${msgs.count { it.fromUser }} speaking turns at ${currentLevel()} level.",
                transcript = transcript,
                feedback = tips.ifBlank { "Great natural conversation flow!" },
                durationSeconds = durationSec,
                score = 86
            ).onSuccess {
                _events.tryEmit("Chat session saved to your progress!")
            }.onFailure {
                _events.tryEmit(it.message ?: "Could not save session.")
            }
        }
    }

    // --- Quick Mic Transcription for Chat Composer ---

    private val _isChatMicRecording = MutableStateFlow(false)
    val isChatMicRecording: StateFlow<Boolean> = _isChatMicRecording.asStateFlow()

    private val _isChatTranscribing = MutableStateFlow(false)
    val isChatTranscribing: StateFlow<Boolean> = _isChatTranscribing.asStateFlow()

    fun toggleChatMicRecording(onTranscribed: (String) -> Unit) {
        if (_isChatMicRecording.value) {
            _isChatMicRecording.value = false
            val clipResult = voiceRecorder.stopAndReadBytes()
            clipResult.onSuccess { (bytes, mime) ->
                viewModelScope.launch {
                    _isChatTranscribing.value = true
                    try {
                        val transcript = aiService.transcribeOnly(bytes, mime)
                        if (transcript.isNotBlank()) {
                            onTranscribed(transcript)
                        } else {
                            _events.tryEmit("Could not hear clear English speech. Try again.")
                        }
                    } catch (e: TimeoutCancellationException) {
                        _events.tryEmit("Transcription timed out.")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(TAG, "Chat transcription failed", e)
                        _events.tryEmit(e.localizedMessage ?: "Audio transcription failed.")
                    } finally {
                        _isChatTranscribing.value = false
                    }
                }
            }.onFailure {
                _events.tryEmit(it.message ?: "Could not capture audio.")
            }
        } else {
            ttsPlayer.stop()
            voiceRecorder.startRecording()
                .onSuccess { _isChatMicRecording.value = true }
                .onFailure { _events.tryEmit(it.message ?: "Microphone unavailable.") }
        }
    }

    // --- Photo Learning (gemini-4-neon) ---

    private val _selectedPhotoBitmap = MutableStateFlow<Bitmap?>(null)
    val selectedPhotoBitmap: StateFlow<Bitmap?> = _selectedPhotoBitmap.asStateFlow()

    private val _photoAnalysisState = MutableStateFlow<UiState<PhotoAnalysisResult>?>(null)
    val photoAnalysisState: StateFlow<UiState<PhotoAnalysisResult>?> = _photoAnalysisState.asStateFlow()

    fun analyzeSelectedPhoto(context: Context, uri: Uri) {
        viewModelScope.launch {
            _photoAnalysisState.value = UiState.Loading
            try {
                val bitmap = loadBitmapFromUri(context, uri)
                _selectedPhotoBitmap.value = bitmap
                val result = aiService.analyzePhotoForEnglish(bitmap, currentLevel())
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
                Log.e(TAG, "Photo analysis timed out", e)
                _photoAnalysisState.value = UiState.Error("Photo analysis timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Photo analysis failed", e)
                _photoAnalysisState.value = UiState.Error(e.localizedMessage ?: "Could not analyze photo.")
            }
        }
    }

    fun clearPhotoAnalysis() {
        _selectedPhotoBitmap.value = null
        _photoAnalysisState.value = null
    }

    private fun loadBitmapFromUri(context: Context, uri: Uri): Bitmap {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val maxSide = maxOf(info.size.width, info.size.height)
                if (maxSide > 1280) {
                    val sample = (maxSide / 1024).coerceAtLeast(1)
                    decoder.setTargetSampleSize(sample)
                }
                decoder.isMutableRequired = true
            }
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
        }
    }

    // --- Speak & Transcribe Coaching Studio ---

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

    private var meteringJob: Job? = null

    fun selectSpeakingPrompt(prompt: SpeakingPrompt) {
        _selectedPrompt.value = prompt
        _coachingState.value = null
    }

    fun toggleSpeakStudioRecording() {
        if (_isRecordingClip.value) {
            stopAndAnalyzeClip()
        } else {
            ttsPlayer.stop()
            _coachingState.value = null
            voiceRecorder.startRecording()
                .onSuccess {
                    _isRecordingClip.value = true
                    _recordingSeconds.value = 0
                    meteringJob?.cancel()
                    meteringJob = viewModelScope.launch {
                        while (isActive && _isRecordingClip.value) {
                            _recordingSeconds.value = voiceRecorder.elapsedSeconds()
                            _recordingAmplitude.value = voiceRecorder.currentAmplitudeNormalized()
                            delay(100L)
                        }
                    }
                }
                .onFailure {
                    _events.tryEmit(it.message ?: "Unable to access microphone.")
                }
        }
    }

    private fun stopAndAnalyzeClip() {
        _isRecordingClip.value = false
        meteringJob?.cancel()
        val elapsed = _recordingSeconds.value.coerceAtLeast(1)
        val result = voiceRecorder.stopAndReadBytes()
        result.onSuccess { (bytes, mime) ->
            viewModelScope.launch {
                _coachingState.value = UiState.Loading
                try {
                    val coaching = aiService.transcribeAndCoachAudio(
                        audioBytes = bytes,
                        mimeType = mime,
                        targetPrompt = _selectedPrompt.value.promptText,
                        level = currentLevel()
                    )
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
                    Log.e(TAG, "Audio coaching timed out", e)
                    _coachingState.value = UiState.Error("Audio analysis timed out. Please try again.")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Audio coaching failed", e)
                    _coachingState.value = UiState.Error(e.localizedMessage ?: "Audio transcription failed.")
                }
            }
        }.onFailure { err ->
            _coachingState.value = UiState.Error(err.message ?: "Could not process recorded audio.")
        }
    }

    // --- Real-Time Live Voice Conversation (gemini-4-live) ---

    private val _liveState = MutableStateFlow(LiveConnectionState.IDLE)
    val liveState: StateFlow<LiveConnectionState> = _liveState.asStateFlow()

    private val _liveError = MutableStateFlow<String?>(null)
    val liveError: StateFlow<String?> = _liveError.asStateFlow()

    private val _liveSeconds = MutableStateFlow(0)
    val liveSeconds: StateFlow<Int> = _liveSeconds.asStateFlow()

    private val _liveScenario = MutableStateFlow(DEFAULT_SCENARIOS.first())
    val liveScenario: StateFlow<TutorScenario> = _liveScenario.asStateFlow()

    private var liveSession: LiveSession? = null
    private var liveTimerJob: Job? = null
    private var liveConnectJob: Job? = null

    fun selectLiveScenario(scenario: TutorScenario) {
        _liveScenario.value = scenario
    }

    fun startLiveVoiceCall() {
        if (_liveState.value == LiveConnectionState.CONNECTING || _liveState.value == LiveConnectionState.LIVE) return
        ttsPlayer.stop()
        _liveError.value = null
        _liveState.value = LiveConnectionState.CONNECTING
        _liveSeconds.value = 0

        liveConnectJob?.cancel()
        liveConnectJob = viewModelScope.launch {
            try {
                val session = aiService.connectLiveTutorSession(
                    voiceName = currentVoice(),
                    scenario = _liveScenario.value,
                    level = currentLevel()
                )
                liveSession = session
                _liveState.value = LiveConnectionState.LIVE

                liveTimerJob?.cancel()
                liveTimerJob = viewModelScope.launch {
                    while (isActive) {
                        delay(1000L)
                        _liveSeconds.value += 1
                    }
                }

                // Start bidirectional real-time audio conversation
                session.startAudioConversation()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Live API session error", e)
                _liveError.value = e.localizedMessage ?: "Could not connect to Live Voice Tutor."
                _liveState.value = LiveConnectionState.ERROR
                closeLiveSessionOnly()
            }
        }
    }

    fun endLiveVoiceCall(saveSummary: Boolean = true) {
        val elapsed = _liveSeconds.value
        val scenarioTitle = _liveScenario.value.title
        closeLiveSessionOnly()
        _liveState.value = LiveConnectionState.IDLE
        _liveSeconds.value = 0

        if (saveSummary && elapsed >= 5) {
            viewModelScope.launch {
                repository.saveSession(
                    mode = "voice",
                    title = "Live: $scenarioTitle",
                    summary = "Real-time voice conversation (${elapsed}s) with ${currentVoice()} voice.",
                    transcript = "Live audio dialogue completed on ${_liveScenario.value.title}.",
                    feedback = "Practiced live listening & speaking at ${currentLevel()} level.",
                    durationSeconds = elapsed,
                    score = 92
                ).onSuccess {
                    _events.tryEmit("Live conversation logged to your streak!")
                }
            }
        }
    }

    private fun closeLiveSessionOnly() {
        liveTimerJob?.cancel()
        liveTimerJob = null
        liveConnectJob?.cancel()
        liveConnectJob = null
        val session = liveSession
        liveSession = null
        if (session != null) {
            viewModelScope.launch {
                runCatching { session.stopAudioConversation() }
                runCatching { session.close() }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        ttsPlayer.stop()
        voiceRecorder.stopAndDiscard()
        closeLiveSessionOnly()
    }
}
