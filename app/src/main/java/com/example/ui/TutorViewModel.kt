package com.example.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AudioRouteMode
import com.example.audio.AudioRouteStatus
import com.example.audio.CallAudioRouter
import com.example.audio.CallProximityManager
import com.example.audio.DeviceTtsFallback
import com.example.audio.FishAudioClient
import com.example.audio.FishAudioConfig
import com.example.audio.FishVoiceModel
import com.example.audio.SpeakerMatchOutcome
import com.example.audio.SpeakerProfileStore
import com.example.audio.SpeakerSample
import com.example.audio.TtsAudioPlayer
import com.example.audio.VoiceClipRecorder
import com.example.data.AiApiKeyEntry
import com.example.data.AiApiPoolStore
import com.example.data.AiPoolSnapshot
import com.example.data.AudioCoachingResult
import com.example.data.CallHistoryStore
import com.example.data.ChatMessage
import com.example.data.DAILY_WORDS
import com.example.data.DailyWord
import com.example.data.DictationCheckResult
import com.example.data.DictationMode
import com.example.data.DictationPassage
import com.example.data.ExternalAiClient
import com.example.data.FriendMemorySnapshot
import com.example.data.FriendMemoryStore
import com.example.data.GeminiTutorService
import com.example.data.LiveTranscriptLine
import com.example.data.LocalTutorPreferences
import com.example.data.PhotoAnalysisResult
import com.example.data.PracticeSession
import com.example.data.SavedCallRecord
import com.example.data.SpeakingPrompt
import com.example.data.TutorRepository
import com.example.data.TutorScenario
import com.example.data.TutorStyleMode
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.data.UserSettingsStore
import com.example.data.VocabCard
import com.example.data.WordLookupResult
import com.example.ui.controllers.ChatController
import com.example.ui.controllers.DictationController
import com.example.ui.controllers.LiveCallController
import com.example.ui.controllers.SettingsAndApiController
import com.example.ui.controllers.SpeechController
import com.example.ui.controllers.StudyToolsController
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

private const val TAG = "TutorViewModel"
private const val STOP_TIMEOUT_MILLIS = 5000L

enum class LiveConnectionState {
    IDLE,
    CONNECTING,
    LIVE,
    MUTED,
    ERROR
}

/**
 * Thin coordinator ViewModel delegating every feature domain to its own isolated controller:
 * - [SpeechController] — Cloud TTS, Fish.audio synthesis, Device TTS fallback
 * - [ChatController] — Tutor chat, streaming replies, translations, word dictionary
 * - [LiveCallController] — Built-in Live & Fish.audio call, audio route, proximity, screen cast, history
 * - [DictationController] — Passages, AI generator, handwriting & typed checks
 * - [StudyToolsController] — Photo Tutor, Speak & Transcribe, Speaker Voice Library
 * - [SettingsAndApiController] — Fish.audio voices & Multi-Provider AI API rotation pool
 */
class TutorViewModel(
    private val repository: TutorRepository,
    private val aiService: GeminiTutorService,
    private val ttsPlayer: TtsAudioPlayer,
    private val voiceRecorder: VoiceClipRecorder,
    private val callAudioRouter: CallAudioRouter,
    private val proximityManager: CallProximityManager,
    private val speakerStore: SpeakerProfileStore,
    private val settingsStore: UserSettingsStore,
    private val currentUserId: String,
    private val deviceTtsFallback: DeviceTtsFallback,
    private val callHistoryStore: CallHistoryStore,
    private val apiPoolStore: AiApiPoolStore,
    private val friendMemoryStore: FriendMemoryStore? = null,
    private val externalAiClient: ExternalAiClient = ExternalAiClient(),
    private val fishAudioClient: FishAudioClient = FishAudioClient(),
) : ViewModel() {

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 6)
    val events: SharedFlow<String> = _events.asSharedFlow()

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
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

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
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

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
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

    val dailyWord: DailyWord = DAILY_WORDS[Calendar.getInstance().get(Calendar.DAY_OF_YEAR) % DAILY_WORDS.size]

    private fun currentProfileOrNull(): UserProfile? = (profileState.value as? UiState.Success)?.data
    private fun currentLevel(): String = currentProfileOrNull()?.level ?: "B1"
    private fun currentVoice(): String = currentProfileOrNull()?.preferredVoice ?: "Kore"
    private fun emitEvent(msg: String) { _events.tryEmit(msg) }

    // --- Isolated Feature Controllers ---

    private val speechController = SpeechController(
        scope = viewModelScope,
        aiService = aiService,
        ttsPlayer = ttsPlayer,
        deviceTtsFallback = deviceTtsFallback,
        fishAudioClient = fishAudioClient,
        prefsProvider = { settingsStore.preferences.value },
        voiceProvider = ::currentVoice,
        emitEvent = ::emitEvent
    )

    private val chatController = ChatController(
        scope = viewModelScope,
        aiService = aiService,
        repository = repository,
        voiceRecorder = voiceRecorder,
        speechController = speechController,
        prefsProvider = { settingsStore.preferences.value },
        levelProvider = ::currentLevel,
        emitEvent = ::emitEvent,
        friendMemoryStore = friendMemoryStore
    )

    private val liveCallController = LiveCallController(
        scope = viewModelScope,
        aiService = aiService,
        repository = repository,
        voiceRecorder = voiceRecorder,
        callAudioRouter = callAudioRouter,
        proximityManager = proximityManager,
        speakerStore = speakerStore,
        callHistoryStore = callHistoryStore,
        speechController = speechController,
        prefsProvider = { settingsStore.preferences.value },
        levelProvider = ::currentLevel,
        voiceProvider = ::currentVoice,
        emitEvent = ::emitEvent,
        friendMemoryStore = friendMemoryStore
    )

    private val dictationController = DictationController(
        scope = viewModelScope,
        aiService = aiService,
        repository = repository,
        levelProvider = ::currentLevel,
        emitEvent = ::emitEvent
    )

    private val studyToolsController = StudyToolsController(
        scope = viewModelScope,
        aiService = aiService,
        repository = repository,
        voiceRecorder = voiceRecorder,
        speakerStore = speakerStore,
        speechController = speechController,
        levelProvider = ::currentLevel,
        emitEvent = ::emitEvent
    )

    private val settingsApiController = SettingsAndApiController(
        scope = viewModelScope,
        settingsStore = settingsStore,
        apiPoolStore = apiPoolStore,
        externalAiClient = externalAiClient,
        fishAudioClient = fishAudioClient,
        ttsPlayer = ttsPlayer,
        deviceTtsFallback = deviceTtsFallback,
        emitEvent = ::emitEvent
    )

    // --- Exposed StateFlows ---

    val localPrefs: StateFlow<LocalTutorPreferences> = settingsApiController.localPrefs
    val aiPoolSnapshot: StateFlow<AiPoolSnapshot> = settingsApiController.aiPoolSnapshot
    val friendMemorySnapshot: StateFlow<FriendMemorySnapshot> =
        friendMemoryStore?.snapshot ?: kotlinx.coroutines.flow.MutableStateFlow(FriendMemorySnapshot())
    val testingAiKeyId: StateFlow<String?> = settingsApiController.testingAiKeyId
    val aiKeyStatusMessage: StateFlow<String?> = settingsApiController.aiKeyStatusMessage
    val loadedAiModels: StateFlow<List<String>> = settingsApiController.loadedAiModels
    val isLoadingAiModels: StateFlow<Boolean> = settingsApiController.isLoadingAiModels
    val isTestingAiDraft: StateFlow<Boolean> = settingsApiController.isTestingAiDraft
    val aiModelsStatus: StateFlow<String?> = settingsApiController.aiModelsStatus
    val fishVoices: StateFlow<List<FishVoiceModel>> = settingsApiController.fishVoices
    val isLoadingFishVoices: StateFlow<Boolean> = settingsApiController.isLoadingFishVoices
    val isTestingFishVoice: StateFlow<Boolean> = settingsApiController.isTestingFishVoice
    val fishStatusMessage: StateFlow<String?> = settingsApiController.fishStatusMessage

    val playingTtsKey: StateFlow<String?> = speechController.playingTtsKey
    val loadingTtsKey: StateFlow<String?> = speechController.loadingTtsKey

    val isNearEar: StateFlow<Boolean> = liveCallController.isNearEar
    val isSensorArmed: StateFlow<Boolean> = liveCallController.isSensorArmed
    val shouldBlackoutScreen: StateFlow<Boolean> = liveCallController.shouldBlackoutScreen
    val audioRouteStatus: StateFlow<AudioRouteStatus> = liveCallController.audioRouteStatus
    val callHistory: StateFlow<List<SavedCallRecord>> = liveCallController.callHistory
    val isScreenSharing: StateFlow<Boolean> = liveCallController.isScreenSharing
    val liveState: StateFlow<LiveConnectionState> = liveCallController.liveState
    val liveError: StateFlow<String?> = liveCallController.liveError
    val liveActivityStatus: StateFlow<String> = liveCallController.liveActivityStatus
    val liveSeconds: StateFlow<Int> = liveCallController.liveSeconds
    val liveScenario: StateFlow<TutorScenario> = liveCallController.liveScenario
    val liveLines: StateFlow<List<LiveTranscriptLine>> = liveCallController.liveLines
    val liveFullPunjabi: StateFlow<String?> = liveCallController.liveFullPunjabi
    val isTranslatingLive: StateFlow<Boolean> = liveCallController.isTranslatingLive
    val useFishAudioCall: StateFlow<Boolean> = liveCallController.useFishAudioCall
    val isFishCallRecording: StateFlow<Boolean> = liveCallController.isFishCallRecording
    val isFishCallProcessing: StateFlow<Boolean> = liveCallController.isFishCallProcessing
    val isLiveNoteReplying: StateFlow<Boolean> = liveCallController.isLiveNoteReplying
    val liveInlineError: StateFlow<String?> = liveCallController.liveInlineError

    val chatMessages: StateFlow<List<ChatMessage>> = chatController.chatMessages
    val isChatSending: StateFlow<Boolean> = chatController.isChatSending
    val chatError: StateFlow<String?> = chatController.chatError
    val isChatMicRecording: StateFlow<Boolean> = chatController.isChatMicRecording
    val isChatTranscribing: StateFlow<Boolean> = chatController.isChatTranscribing
    val translatingChatId: StateFlow<String?> = chatController.translatingChatId
    val fullChatTranslation: StateFlow<String?> = chatController.fullChatTranslation
    val isTranslatingFullChat: StateFlow<Boolean> = chatController.isTranslatingFullChat
    val wordLookupState: StateFlow<UiState<WordLookupResult>?> = chatController.wordLookupState
    val wordLookupContext: StateFlow<String> = chatController.wordLookupContext

    val selectedDictationPassage: StateFlow<DictationPassage> = dictationController.selectedDictationPassage
    val dictationLineIndex: StateFlow<Int> = dictationController.dictationLineIndex
    val dictationBitmap: StateFlow<Bitmap?> = dictationController.dictationBitmap
    val dictationCheckState: StateFlow<UiState<DictationCheckResult>?> = dictationController.dictationCheckState
    val isGeneratingDictation: StateFlow<Boolean> = dictationController.isGeneratingDictation

    val selectedPhotoBitmap: StateFlow<Bitmap?> = studyToolsController.selectedPhotoBitmap
    val photoAnalysisState: StateFlow<UiState<PhotoAnalysisResult>?> = studyToolsController.photoAnalysisState
    val selectedPrompt: StateFlow<SpeakingPrompt> = studyToolsController.selectedPrompt
    val isRecordingClip: StateFlow<Boolean> = studyToolsController.isRecordingClip
    val recordingSeconds: StateFlow<Int> = studyToolsController.recordingSeconds
    val recordingAmplitude: StateFlow<Float> = studyToolsController.recordingAmplitude
    val coachingState: StateFlow<UiState<AudioCoachingResult>?> = studyToolsController.coachingState
    val savedSpeakerSamples: StateFlow<List<SpeakerSample>> = studyToolsController.savedSpeakerSamples
    val playingSpeakerSampleId: StateFlow<String?> = studyToolsController.playingSpeakerSampleId
    val recognizedSpeakerBanner: StateFlow<String?> = studyToolsController.recognizedSpeakerBanner
    val pendingUnknownSpeaker: StateFlow<SpeakerMatchOutcome?> = studyToolsController.pendingUnknownSpeaker
    val isRecordingSpeakerEnroll: StateFlow<Boolean> = studyToolsController.isRecordingSpeakerEnroll

    init {
        viewModelScope.launch {
            repository.ensureProfileExists().onFailure { Log.w(TAG, "ensureProfileExists failed", it) }
            if (!settingsStore.preferences.value.starterWordsSeeded) {
                repository.seedStarterVocabPack(onlyIfEmpty = true).onSuccess {
                    settingsStore.markStarterWordsSeeded()
                }
            }
        }
    }

    // --- Profile, Preferences & Vocabulary ---

    fun updatePreferences(
        level: String,
        dailyGoalMinutes: Int,
        preferredVoice: String,
        displayName: String? = null,
        showToast: Boolean = true
    ) {
        viewModelScope.launch {
            repository.updatePreferences(level, dailyGoalMinutes, preferredVoice, displayName)
                .onSuccess { if (showToast) emitEvent("Preferences updated") }
                .onFailure { emitEvent(it.message ?: "Could not update preferences") }
        }
    }

    fun setAutoReadTutorReplies(enabled: Boolean) {
        settingsStore.setAutoReadTutorReplies(enabled)
        if (!enabled) speechController.stop()
        emitEvent(if (enabled) "Auto-read speaker turned ON" else "Auto-read speaker turned OFF")
    }

    fun setShowChatSpeakerButtons(show: Boolean) {
        settingsStore.setShowChatSpeakerButtons(show)
        if (!show) speechController.stop()
    }

    fun setShowChatTranslateButtons(show: Boolean) = settingsStore.setShowChatTranslateButtons(show)

    fun setTutorStyleMode(mode: TutorStyleMode) {
        if (localPrefs.value.tutorStyleMode == mode) return
        settingsStore.setTutorStyleMode(mode)
        liveCallController.onStyleModeChanged()
    }

    fun setPreferredLanguage(language: String) {
        settingsStore.setPreferredLanguage(language)
        val saved = settingsStore.preferences.value.preferredLanguage
        emitEvent("Translation language set to $saved")
    }

    fun refreshWordLookupForLanguage(language: String) {
        settingsStore.setPreferredLanguage(language)
        val saved = settingsStore.preferences.value.preferredLanguage
        chatController.refreshLastWordLookup(saved)
    }

    fun clearFriendMemory() {
        friendMemoryStore?.clear()
        emitEvent("Friend memory cleared")
    }

    fun setTtsSpeed(speed: Float) {
        val safe = speed.coerceIn(0.6f, 1.75f)
        settingsStore.setTtsSpeed(safe)
        speechController.updateSpeed(safe)
    }

    fun setAudioRouteMode(mode: AudioRouteMode) {
        settingsStore.setAudioRouteMode(mode)
        liveCallController.applyAudioRoute(mode)
    }

    fun refreshAudioDevices() = liveCallController.refreshAudioDevices()

    fun setUseFishAudioGlobal(enabled: Boolean) {
        val current = localPrefs.value.fishAudio
        if (enabled && current.apiKey.isBlank()) {
            emitEvent("Please paste your Fish.audio API key in Voice & Audio first.")
            return
        }
        settingsStore.saveFishAudioConfig(current.copy(enabled = enabled))
        liveCallController.setFishAudioCallFlag(enabled && current.apiKey.isNotBlank())
        emitEvent(if (enabled) "Whole app switched to Fish.audio (${current.model})" else "Whole app switched to Built-in Voice")
    }

    fun saveFishAudioConfig(config: FishAudioConfig, speed: Float) {
        settingsStore.saveFishAudioConfig(config)
        liveCallController.setFishAudioCallFlag(config.enabled && config.apiKey.isNotBlank())
        setTtsSpeed(speed)
        emitEvent(if (config.enabled && config.apiKey.isNotBlank()) "Fish.audio enabled (${config.model})" else "Voice & Audio settings saved")
    }

    fun saveVocabCard(word: String, phonetic: String, partOfSpeech: String, definition: String, example: String, source: String) {
        viewModelScope.launch {
            repository.saveVocabCard(word, phonetic, partOfSpeech, definition, example, source)
                .onSuccess { emitEvent("Saved \"$word\" to your word bank") }
                .onFailure { emitEvent(it.message ?: "Could not save word") }
        }
    }

    fun saveSentenceCard(sentence: String, translation: String = "", source: String = "chat") {
        viewModelScope.launch {
            repository.saveSentenceCard(sentence, translation, source)
                .onSuccess { emitEvent("Saved sentence to Word Bank") }
                .onFailure { emitEvent(it.message ?: "Could not save sentence") }
        }
    }

    fun loadStarterWords() {
        viewModelScope.launch {
            repository.seedStarterVocabPack(onlyIfEmpty = false)
                .onSuccess { count ->
                    settingsStore.markStarterWordsSeeded()
                    emitEvent("Added $count starter words to your Word Bank!")
                }
                .onFailure { emitEvent(it.message ?: "Could not add starter words") }
        }
    }

    fun toggleVocabStatus(card: VocabCard) {
        viewModelScope.launch {
            repository.toggleVocabStatus(card.id, card.status)
                .onFailure { emitEvent(it.message ?: "Could not update word status") }
        }
    }

    fun deleteVocabCard(card: VocabCard) {
        viewModelScope.launch {
            repository.deleteVocabCard(card.id)
                .onSuccess { emitEvent("Removed \"${card.word}\"") }
                .onFailure { emitEvent(it.message ?: "Could not remove word") }
        }
    }

    fun deleteSession(session: PracticeSession) {
        viewModelScope.launch {
            repository.deleteSession(session.id)
                .onSuccess { emitEvent("Session deleted") }
                .onFailure { emitEvent(it.message ?: "Could not delete session") }
        }
    }

    // --- Delegated Feature Actions ---

    fun toggleSpeakText(key: String, text: String, expressive: Boolean = false) = speechController.toggleSpeakText(key, text, expressive)
    fun previewVoice(voiceName: String) = speechController.previewVoice(voiceName)
    fun stopSpeech() = speechController.stop()

    fun sendChatMessage(rawText: String) = chatController.sendChatMessage(rawText)
    fun translateChatMessage(msg: ChatMessage) = chatController.translateChatMessage(msg)
    fun toggleTranslateFullChat() = chatController.toggleTranslateFullChat()
    fun lookupWord(word: String, contextSentence: String) = chatController.lookupWord(word, contextSentence)
    fun dismissWordLookup() = chatController.dismissWordLookup()

    suspend fun translateSongLine(lineText: String): String =
        aiService.translateText(lineText, targetLanguage = settingsStore.preferences.value.preferredLanguage)

    suspend fun askAboutSongLyrics(songTitle: String, lyrics: String, question: String): String =
        aiService.askAboutSongLyrics(
            songTitle = songTitle,
            lyrics = lyrics,
            question = question,
            targetLanguage = settingsStore.preferences.value.preferredLanguage,
            level = currentLevel()
        )
    fun toggleChatMicAndAutoSend() = chatController.toggleChatMicAndAutoSend()
    fun cancelChatMicRecording() = chatController.cancelChatMicRecording()

    fun selectLiveScenario(scenario: TutorScenario) = liveCallController.selectLiveScenario(scenario)
    fun toggleFishAudioCallMode() = liveCallController.toggleFishAudioCallMode()
    fun setLiveVoiceEngine(useFish: Boolean) = liveCallController.setLiveVoiceEngine(useFish)
    fun onBuiltInVoiceSelectedInCall(voiceName: String) = liveCallController.onBuiltInVoiceSelected(voiceName)
    fun toggleFishCallSpeak() = liveCallController.toggleFishCallSpeak()
    fun shareCameraFrameInLiveCall(bitmap: Bitmap) = liveCallController.shareCameraFrameInLiveCall(bitmap)
    fun sendLiveVideoFrame(jpegBytes: ByteArray) = liveCallController.sendLiveVideoFrame(jpegBytes)
    fun clearLiveCameraFrame() = liveCallController.clearLiveCameraFrame()
    fun startScreenCast(context: Context, resultCode: Int, data: Intent) = liveCallController.startScreenCast(context, resultCode, data)
    fun stopScreenCast(context: Context) = liveCallController.stopScreenCast(context)
    fun startLiveVoiceCall() = liveCallController.startLiveVoiceCall()
    fun sendLiveTextNote(rawText: String) = liveCallController.sendLiveTextNote(rawText)
    fun translateLiveLine(line: LiveTranscriptLine) = liveCallController.translateLiveLine(line)
    fun toggleTranslateLiveFullChat() = liveCallController.toggleTranslateLiveFullChat()
    fun endLiveVoiceCall(saveSummary: Boolean = true) = liveCallController.endLiveVoiceCall(saveSummary)
    fun deleteCallHistory(id: String) = liveCallController.deleteCallHistory(id)
    fun deleteCallHistoryItems(ids: Set<String>) = liveCallController.deleteCallHistoryItems(ids)
    fun deleteAllCallHistory() = liveCallController.deleteAllCallHistory()

    fun selectDictationPassage(passage: DictationPassage) = dictationController.selectPassage(passage)
    fun stepDictationLine(delta: Int) = dictationController.stepLine(delta)
    fun generateFreshDictation(topic: String, mode: DictationMode, wordCount: Int) = dictationController.generateFresh(topic, mode, wordCount)
    fun checkHandwrittenDictationPhoto(context: Context, uri: Uri) = dictationController.checkHandwrittenPhoto(context, uri)
    fun checkHandwrittenDictationBitmap(bitmap: Bitmap) = dictationController.checkHandwrittenBitmap(bitmap)
    fun checkTypedDictation(typedText: String) = dictationController.checkTypedText(typedText)

    fun analyzeSelectedPhoto(context: Context, uri: Uri) = studyToolsController.analyzePhoto(context, uri)
    fun clearPhotoAnalysis() = studyToolsController.clearPhoto()
    fun selectSpeakingPrompt(prompt: SpeakingPrompt) = studyToolsController.selectPrompt(prompt)
    fun toggleSpeakStudioRecording() = studyToolsController.toggleSpeakStudioRecording()
    fun toggleEnrollSpeakerRecording() = studyToolsController.toggleEnrollSpeakerRecording()
    fun savePendingSpeakerSample(name: String) = studyToolsController.savePendingSpeakerSample(name)
    fun dismissPendingSpeaker() = studyToolsController.dismissPendingSpeaker()
    fun togglePlaySpeakerSample(sample: SpeakerSample) = studyToolsController.togglePlaySpeakerSample(sample)
    fun renameSpeaker(speakerId: String, newName: String) = studyToolsController.renameSpeaker(speakerId, newName)
    fun deleteSpeakerSample(sample: SpeakerSample) = studyToolsController.deleteSpeakerSample(sample)

    fun loadFishVoices(apiKey: String, language: String) = settingsApiController.loadFishVoices(apiKey, language)
    fun testFishVoice(config: FishAudioConfig, speed: Float) = settingsApiController.testFishVoice(config, speed)
    fun setAiAutoRotate(enabled: Boolean) = settingsApiController.setAiAutoRotate(enabled)
    fun setBuiltInAiEnabled(enabled: Boolean) = settingsApiController.setBuiltInAiEnabled(enabled)
    fun resetBuiltInAiQuota() = settingsApiController.resetBuiltInAiQuota()
    fun addOrUpdateAiKey(entry: AiApiKeyEntry) = settingsApiController.addOrUpdateAiKey(entry)
    fun deleteAiKey(id: String) = settingsApiController.deleteAiKey(id)
    fun toggleAiKeyEnabled(id: String, enabled: Boolean) = settingsApiController.toggleAiKeyEnabled(id, enabled)
    fun moveAiKey(id: String, moveUp: Boolean) = settingsApiController.moveAiKey(id, moveUp)
    fun resetAiKeyQuota(id: String) = settingsApiController.resetAiKeyQuota(id)
    fun loadAiModels(entry: AiApiKeyEntry) = settingsApiController.loadAiModels(entry)
    fun testAiKeyDraft(entry: AiApiKeyEntry) = settingsApiController.testAiKeyDraft(entry)
    fun clearLoadedAiModels() = settingsApiController.clearLoadedAiModels()
    fun testAiKey(entry: AiApiKeyEntry) = settingsApiController.testAiKey(entry)
    fun checkOpenRouterCredits(entry: AiApiKeyEntry) = settingsApiController.checkOpenRouterCredits(entry)

    override fun onCleared() {
        super.onCleared()
        speechController.shutdown()
        speakerStore.stopPlayback()
        voiceRecorder.stopAndDiscard()
        proximityManager.stop()
        callAudioRouter.stopCallRouting()
        liveCallController.closeLiveSessionOnly()
    }
}
