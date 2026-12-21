package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AudioRouteMode
import com.example.audio.AudioRouteStatus
import com.example.audio.CallAudioRouter
import com.example.audio.SpeakerMatchOutcome
import com.example.audio.SpeakerProfileStore
import com.example.audio.SpeakerSample
import com.example.audio.TtsAudioPlayer
import com.example.audio.VoiceClipRecorder
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaRecorder
import com.example.audio.CallProximityManager
import com.example.audio.DeviceTtsFallback
import com.example.audio.FishAudioClient
import com.example.audio.FishAudioConfig
import com.example.audio.FishVoiceModel
import com.example.audio.ScreenShareService
import com.example.data.AiApiKeyEntry
import com.example.data.AiApiPoolStore
import com.example.data.AiPoolSnapshot
import com.example.data.CallHistoryMessage
import com.example.data.CallHistoryStore
import com.example.data.DictationMode
import com.example.data.ExternalAiClient
import com.example.data.AudioCoachingResult
import com.example.data.ChatMessage
import com.example.data.SavedCallRecord
import com.example.data.DAILY_WORDS
import com.example.data.DEFAULT_DICTATION_PASSAGES
import com.example.data.DEFAULT_SCENARIOS
import com.example.data.DailyWord
import com.example.data.DictationCheckResult
import com.example.data.DictationPassage
import com.example.data.GeminiTutorService
import com.example.data.LiveTranscriptLine
import com.example.data.LocalTutorPreferences
import com.example.data.PhotoAnalysisResult
import com.example.data.PracticeSession
import com.example.data.SPEAKING_PROMPTS
import com.example.data.SpeakingPrompt
import com.example.data.TutorDataSource
import com.example.data.TutorScenario
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.data.UserSettingsStore
import com.example.data.VocabCard
import com.example.data.WordLookupResult
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.InlineData
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.liveAudioConversationConfig
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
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
    private val repository: TutorDataSource,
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
    private val externalAiClient: ExternalAiClient = ExternalAiClient(),
    private val fishAudioClient: FishAudioClient = FishAudioClient(),
) : ViewModel() {

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 6)
    val events: SharedFlow<String> = _events.asSharedFlow()

    val isNearEar: StateFlow<Boolean> = proximityManager.isNearEar
    val callHistory: StateFlow<List<SavedCallRecord>> = callHistoryStore.records
    val isScreenSharing: StateFlow<Boolean> = ScreenShareService.isSharing
    val aiPoolSnapshot: StateFlow<AiPoolSnapshot> = apiPoolStore.snapshot

    private val _testingAiKeyId = MutableStateFlow<String?>(null)
    val testingAiKeyId: StateFlow<String?> = _testingAiKeyId.asStateFlow()

    private val _aiKeyStatusMessage = MutableStateFlow<String?>(null)
    val aiKeyStatusMessage: StateFlow<String?> = _aiKeyStatusMessage.asStateFlow()

    val isBuiltInAiAvailable: Boolean = aiService.isBuiltInAvailable()

    private val _loadedAiModels = MutableStateFlow<List<String>>(emptyList())
    val loadedAiModels: StateFlow<List<String>> = _loadedAiModels.asStateFlow()

    private val _isLoadingAiModels = MutableStateFlow(false)
    val isLoadingAiModels: StateFlow<Boolean> = _isLoadingAiModels.asStateFlow()

    private val _isLiveNoteSending = MutableStateFlow(false)
    val isLiveNoteSending: StateFlow<Boolean> = _isLiveNoteSending.asStateFlow()

    private val _liveNoteError = MutableStateFlow<String?>(null)
    val liveNoteError: StateFlow<String?> = _liveNoteError.asStateFlow()

    private val isSendingScreenFrame = AtomicBoolean(false)

    private var ttsJob: Job? = null
    private var fishCallJob: Job? = null
    private var liveNoteJob: Job? = null

    val playingTtsKey: StateFlow<String?> = combine(
        ttsPlayer.playingKey,
        deviceTtsFallback.playingKey
    ) { cloudKey, localKey -> cloudKey ?: localKey }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val _loadingTtsKey = MutableStateFlow<String?>(null)
    val loadingTtsKey: StateFlow<String?> = _loadingTtsKey.asStateFlow()

    // Fish.audio settings state
    private val _fishVoices = MutableStateFlow<List<FishVoiceModel>>(emptyList())
    val fishVoices: StateFlow<List<FishVoiceModel>> = _fishVoices.asStateFlow()

    private val _isLoadingFishVoices = MutableStateFlow(false)
    val isLoadingFishVoices: StateFlow<Boolean> = _isLoadingFishVoices.asStateFlow()

    private val _isTestingFishVoice = MutableStateFlow(false)
    val isTestingFishVoice: StateFlow<Boolean> = _isTestingFishVoice.asStateFlow()

    private val _fishStatusMessage = MutableStateFlow<String?>(null)
    val fishStatusMessage: StateFlow<String?> = _fishStatusMessage.asStateFlow()

    val localPrefs: StateFlow<LocalTutorPreferences> = settingsStore.preferences
    val audioRouteStatus: StateFlow<AudioRouteStatus> = callAudioRouter.status
    val savedSpeakerSamples: StateFlow<List<SpeakerSample>> = speakerStore.samples
    val playingSpeakerSampleId: StateFlow<String?> = speakerStore.playingSampleId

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
            if (!settingsStore.preferences.value.starterWordsSeeded) {
                repository.seedStarterVocabPack(onlyIfEmpty = true).onSuccess {
                    settingsStore.markStarterWordsSeeded()
                }
            }
        }
    }

    private fun currentProfileOrNull(): UserProfile? =
        (profileState.value as? UiState.Success)?.data

    private fun currentLevel(): String = currentProfileOrNull()?.level ?: "B1"
    private fun currentVoice(): String = currentProfileOrNull()?.preferredVoice ?: "Kore"
    private fun currentTtsSpeed(): Float = localPrefs.value.ttsSpeed

    // --- Profile & Local Preferences ---

    fun updatePreferences(level: String, dailyGoalMinutes: Int, preferredVoice: String, displayName: String? = null) {
        viewModelScope.launch {
            repository.updatePreferences(level, dailyGoalMinutes, preferredVoice, displayName)
                .onSuccess { _events.tryEmit("Preferences updated") }
                .onFailure { _events.tryEmit(it.message ?: "Could not update preferences") }
        }
    }

    fun setAutoReadTutorReplies(enabled: Boolean) {
        settingsStore.setAutoReadTutorReplies(enabled)
        if (!enabled) stopSpeech()
        _events.tryEmit(if (enabled) "Auto-read speaker turned ON" else "Auto-read speaker turned OFF")
    }

    fun setShowChatSpeakerButtons(show: Boolean) {
        settingsStore.setShowChatSpeakerButtons(show)
        if (!show) stopSpeech()
    }

    fun setShowChatTranslateButtons(show: Boolean) {
        settingsStore.setShowChatTranslateButtons(show)
    }

    fun setTtsSpeed(speed: Float) {
        val safe = speed.coerceIn(0.6f, 1.75f)
        settingsStore.setTtsSpeed(safe)
        ttsPlayer.updateSpeed(safe)
        deviceTtsFallback.updateSpeed(safe)
    }

    fun setAudioRouteMode(mode: AudioRouteMode) {
        settingsStore.setAudioRouteMode(mode)
        callAudioRouter.applyRoute(mode)
        val headset = audioRouteStatus.value.headphonesConnected
        proximityManager.setScreenOffEnabled(!headset && mode != AudioRouteMode.SPEAKER)
    }

    // --- Multi-Provider AI API Pool & Quota Controls ---

    fun setAiAutoRotate(enabled: Boolean) = apiPoolStore.setAutoRotateEnabled(enabled)
    fun setBuiltInAiEnabled(enabled: Boolean) = apiPoolStore.setBuiltInEnabled(enabled)
    fun resetBuiltInAiQuota() = apiPoolStore.resetBuiltInQuota()
    fun addOrUpdateAiKey(entry: AiApiKeyEntry) {
        apiPoolStore.addOrUpdateKey(entry)
        _aiKeyStatusMessage.value = "Saved \"${entry.label}\" to rotation pool"
    }
    fun deleteAiKey(id: String) = apiPoolStore.deleteKey(id)
    fun toggleAiKeyEnabled(id: String, enabled: Boolean) = apiPoolStore.toggleKeyEnabled(id, enabled)
    fun moveAiKey(id: String, moveUp: Boolean) = apiPoolStore.moveKey(id, moveUp)
    fun makeAiKeyPrimary(id: String) {
        apiPoolStore.makeKeyPrimary(id)
        _aiKeyStatusMessage.value = "Switched active API key to #1"
    }
    fun resetAiKeyQuota(id: String) = apiPoolStore.resetKeyQuota(id)
    fun clearLoadedAiModels() {
        _loadedAiModels.value = emptyList()
    }

    fun loadAiModels(provider: com.example.data.AiProvider, apiKey: String, baseUrl: String) {
        viewModelScope.launch {
            _isLoadingAiModels.value = true
            _aiKeyStatusMessage.value = "Loading models from ${provider.displayName}..."
            val res = externalAiClient.listModels(provider, apiKey, baseUrl)
            _isLoadingAiModels.value = false
            res.onSuccess { list ->
                _loadedAiModels.value = list
                _aiKeyStatusMessage.value = if (list.isEmpty()) {
                    "No models returned by ${provider.displayName}."
                } else {
                    "Loaded ${list.size} models — tap a chip to select!"
                }
            }.onFailure { err ->
                _aiKeyStatusMessage.value = err.message ?: "Failed to load models."
            }
        }
    }

    fun testAiKey(entry: AiApiKeyEntry) {
        viewModelScope.launch {
            _testingAiKeyId.value = entry.id
            _aiKeyStatusMessage.value = "Testing ${entry.label}..."
            try {
                val msg = externalAiClient.testConnection(entry)
                apiPoolStore.recordKeySuccess(entry.id)
                _aiKeyStatusMessage.value = msg
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _aiKeyStatusMessage.value = e.localizedMessage ?: "Test failed for ${entry.label}"
            } finally {
                _testingAiKeyId.value = null
            }
        }
    }

    fun checkOpenRouterCredits(entry: AiApiKeyEntry) {
        viewModelScope.launch {
            _testingAiKeyId.value = entry.id
            try {
                val credits = externalAiClient.fetchOpenRouterCredits(entry.apiKey)
                apiPoolStore.updateKeyCredits(entry.id, credits)
                _aiKeyStatusMessage.value = "${entry.label}: $credits"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _aiKeyStatusMessage.value = e.localizedMessage ?: "Could not fetch OpenRouter credits"
            } finally {
                _testingAiKeyId.value = null
            }
        }
    }

    fun refreshAudioDevices() {
        callAudioRouter.refreshDevices()
        if (_liveState.value == LiveConnectionState.LIVE) {
            callAudioRouter.reapplyCurrentRoute()
        }
    }

    fun setUseFishAudioGlobal(enabled: Boolean) {
        val current = localPrefs.value.fishAudio
        if (enabled && current.apiKey.isBlank()) {
            _events.tryEmit("Please paste your Fish.audio API key in Voice & Audio first.")
            return
        }
        settingsStore.saveFishAudioConfig(current.copy(enabled = enabled))
        _useFishAudioCall.value = enabled && current.apiKey.isNotBlank()
        _events.tryEmit(
            if (enabled) "Whole app switched to Fish.audio (${current.model})"
            else "Whole app switched to Built-in Voice"
        )
    }

    fun saveFishAudioConfig(config: FishAudioConfig, speed: Float) {
        settingsStore.saveFishAudioConfig(config)
        _useFishAudioCall.value = config.enabled && config.apiKey.isNotBlank()
        setTtsSpeed(speed)
        _events.tryEmit(
            if (config.enabled && config.apiKey.isNotBlank()) {
                "Fish.audio enabled (${config.model})"
            } else {
                "Voice & Audio settings saved"
            }
        )
    }

    fun loadFishVoices(apiKey: String, language: String) {
        viewModelScope.launch {
            _isLoadingFishVoices.value = true
            _fishStatusMessage.value = "Loading $language voices..."
            try {
                val voices = fishAudioClient.loadVoices(apiKey, language)
                _fishVoices.value = voices
                _fishStatusMessage.value = if (voices.isEmpty()) {
                    "No voices returned for $language."
                } else {
                    "Loaded ${voices.size} voices. Tap one to select!"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _fishStatusMessage.value = e.message ?: "Could not load Fish.audio voices."
            } finally {
                _isLoadingFishVoices.value = false
            }
        }
    }

    fun testFishVoice(config: FishAudioConfig, speed: Float) {
        viewModelScope.launch {
            _isTestingFishVoice.value = true
            _fishStatusMessage.value = "Connecting to Fish.audio (${config.model})..."
            try {
                val (bytes, mime) = fishAudioClient.synthesizeSpeech(
                    text = "Hello! This is a test of your Fish Audio English tutor voice.",
                    config = config
                )
                deviceTtsFallback.stop()
                ttsPlayer.playAudio("fish_test", bytes, mime, speed = speed)
                _fishStatusMessage.value = "Playing Fish Audio • ${config.model} @ ${config.bitrateKbps}kbps"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _fishStatusMessage.value = e.message ?: "Fish.audio test failed."
            } finally {
                _isTestingFishVoice.value = false
            }
        }
    }

    fun previewVoice(voiceName: String) {
        val key = "preview_$voiceName"
        if (playingTtsKey.value == key) {
            stopSpeech()
            return
        }
        toggleSpeakText(
            key = key,
            text = "Hello! I am $voiceName, your English tutor. Let's practice together.",
            expressive = false,
            voiceOverride = voiceName
        )
    }

    fun saveOptionalCustomKeys(audioKey: String, visionKey: String, audioEndpoint: String) {
        settingsStore.saveOptionalCustomKeys(audioKey, visionKey, audioEndpoint)
        _events.tryEmit("Local API key settings saved on this device")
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

    fun loadStarterWords() {
        viewModelScope.launch {
            repository.seedStarterVocabPack(onlyIfEmpty = false)
                .onSuccess { count ->
                    settingsStore.markStarterWordsSeeded()
                    _events.tryEmit("Added $count starter words to your Word Bank!")
                }
                .onFailure { _events.tryEmit(it.message ?: "Could not add starter words") }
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

    // --- Fast Cached Gemini TTS with Speed Control ---

    fun toggleSpeakText(
        key: String,
        text: String,
        expressive: Boolean = false,
        speedOverride: Float? = null,
        voiceOverride: String? = null,
        inCall: Boolean = false
    ) {
        if (playingTtsKey.value == key) {
            stopSpeech()
            return
        }
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return
        val speed = speedOverride ?: currentTtsSpeed()
        val fishConfig = localPrefs.value.fishAudio
        val useFish = fishConfig.enabled && fishConfig.apiKey.isNotBlank() && voiceOverride == null

        ttsJob?.cancel()
        ttsJob = viewModelScope.launch {
            _loadingTtsKey.value = key
            try {
                if (useFish) {
                    val (bytes, mime) = fishAudioClient.synthesizeSpeech(cleanText, fishConfig)
                    deviceTtsFallback.stop()
                    ttsPlayer.playAudio(
                        key = key,
                        bytes = bytes,
                        mimeType = mime,
                        speed = speed,
                        useVoiceCommunication = inCall
                    )
                } else {
                    val audio = aiService.synthesizeSpeech(
                        text = cleanText,
                        voiceName = voiceOverride ?: currentVoice(),
                        expressive = expressive
                    )
                    deviceTtsFallback.stop()
                    ttsPlayer.playAudio(
                        key = key,
                        bytes = audio.bytes,
                        mimeType = audio.mimeType,
                        speed = speed,
                        useVoiceCommunication = inCall
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "TTS timed out", e)
                deviceTtsFallback.speak(key, cleanText, speed)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.localizedMessage.orEmpty()
                val isQuota = msg.contains("quota", ignoreCase = true) ||
                    msg.contains("rate", ignoreCase = true) ||
                    msg.contains("429")
                Log.w(TAG, "Cloud TTS failed (quota=$isQuota), falling back to device TTS", e)
                ttsPlayer.stop()
                deviceTtsFallback.speak(key, cleanText, speed)
                if (useFish) {
                    _events.tryEmit("Fish.audio unavailable — using device voice.")
                } else if (isQuota) {
                    _events.tryEmit("Daily cloud voice limit reached — using device voice. Add Fish.audio key in Settings for studio voice.")
                }
            } finally {
                if (_loadingTtsKey.value == key) {
                    _loadingTtsKey.value = null
                }
            }
        }
    }

    fun stopSpeech() {
        ttsJob?.cancel()
        ttsJob = null
        _loadingTtsKey.value = null
        ttsPlayer.stop()
        deviceTtsFallback.stop()
    }

    // --- Word Tap Dictionary Popup (English + Punjabi) ---

    private val _wordLookupState = MutableStateFlow<UiState<WordLookupResult>?>(null)
    val wordLookupState: StateFlow<UiState<WordLookupResult>?> = _wordLookupState.asStateFlow()

    fun lookupWord(word: String, contextSentence: String) {
        val cleaned = word.trim().trim { !it.isLetterOrDigit() && it != '\'' && it != '-' }
        if (cleaned.isEmpty()) return
        _wordLookupState.value = UiState.Loading
        viewModelScope.launch {
            try {
                val result = aiService.lookupWordDetails(cleaned, contextSentence, currentLevel())
                _wordLookupState.value = UiState.Success(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Word lookup failed", e)
                _wordLookupState.value = UiState.Error(e.localizedMessage ?: "Could not look up \"$cleaned\".")
            }
        }
    }

    fun dismissWordLookup() {
        _wordLookupState.value = null
    }

    // --- Multi-Turn AI Chat Tutor with Punjabi Translation ---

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

    private val _translatingChatId = MutableStateFlow<String?>(null)
    val translatingChatId: StateFlow<String?> = _translatingChatId.asStateFlow()

    private val _fullChatTranslation = MutableStateFlow<String?>(null)
    val fullChatTranslation: StateFlow<String?> = _fullChatTranslation.asStateFlow()

    private val _isTranslatingFullChat = MutableStateFlow(false)
    val isTranslatingFullChat: StateFlow<Boolean> = _isTranslatingFullChat.asStateFlow()

    private val chatHistory = mutableListOf<Content>()
    private var chatStartedAtMs: Long = System.currentTimeMillis()

    fun selectScenario(scenario: TutorScenario) {
        _selectedScenario.value = scenario
        chatHistory.clear()
        chatStartedAtMs = System.currentTimeMillis()
        _chatError.value = null
        _fullChatTranslation.value = null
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
                val plainHist = _chatMessages.value
                    .filter { it.id != userMsg.id && it.id != placeholderId && it.text.isNotBlank() && !it.streaming }
                    .map { it.fromUser to it.text }
                val reply = aiService.sendTutorChatTurn(
                    history = chatHistory.toList(),
                    userMessage = text,
                    scenario = _selectedScenario.value,
                    level = currentLevel(),
                    plainHistory = plainHist
                )
                chatHistory.add(content("user") { text(text) })
                chatHistory.add(content("model") { text(reply.reply) })

                _chatMessages.value = _chatMessages.value.map { msg ->
                    if (msg.id == placeholderId) {
                        msg.copy(text = reply.reply, streaming = false)
                    } else if (msg.id == userMsg.id) {
                        msg.copy(
                            correction = reply.correction,
                            naturalUpgrade = reply.naturalUpgrade
                        )
                    } else msg
                }

                // Auto-speak reply if speaker toggle is ON
                if (localPrefs.value.autoReadTutorReplies && reply.reply.isNotBlank()) {
                    toggleSpeakText("chat_$placeholderId", reply.reply, expressive = false)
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

    fun translateChatMessage(msg: ChatMessage) {
        if (!msg.punjabiTranslation.isNullOrBlank()) {
            // Toggle hide
            _chatMessages.value = _chatMessages.value.map {
                if (it.id == msg.id) it.copy(punjabiTranslation = null) else it
            }
            return
        }
        viewModelScope.launch {
            _translatingChatId.value = msg.id
            try {
                val punjabi = aiService.translateToPunjabi(msg.text)
                _chatMessages.value = _chatMessages.value.map {
                    if (it.id == msg.id) it.copy(punjabiTranslation = punjabi) else it
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.tryEmit(e.localizedMessage ?: "Translation failed.")
            } finally {
                if (_translatingChatId.value == msg.id) _translatingChatId.value = null
            }
        }
    }

    fun toggleTranslateFullChat() {
        if (_fullChatTranslation.value != null) {
            _fullChatTranslation.value = null
            return
        }
        val conversation = _chatMessages.value
            .filter { it.text.isNotBlank() && !it.streaming }
            .joinToString("\n") { (if (it.fromUser) "You: " else "Tutor: ") + it.text }
        if (conversation.isBlank()) return

        viewModelScope.launch {
            _isTranslatingFullChat.value = true
            try {
                _fullChatTranslation.value = aiService.translateToPunjabi(conversation)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.tryEmit(e.localizedMessage ?: "Could not translate conversation.")
            } finally {
                _isTranslatingFullChat.value = false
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
                _events.tryEmit("Saved to Home → Recent Sessions!")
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

    fun toggleChatMicAndAutoSend() {
        if (_isChatMicRecording.value) {
            _isChatMicRecording.value = false
            val clipResult = voiceRecorder.stopAndReadBytes()
            clipResult.onSuccess { (bytes, mime) ->
                viewModelScope.launch {
                    _isChatTranscribing.value = true
                    try {
                        val transcript = aiService.transcribeOnly(bytes, mime)
                        if (transcript.isNotBlank()) {
                            sendChatMessage(transcript)
                        } else {
                            _events.tryEmit("Could not hear clear English speech. Try speaking closer to the mic.")
                        }
                    } catch (e: TimeoutCancellationException) {
                        _events.tryEmit("Voice transcription timed out.")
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
                _events.tryEmit(it.message ?: "Could not capture voice message.")
            }
        } else {
            ttsPlayer.stop()
            voiceRecorder.startRecording()
                .onSuccess { _isChatMicRecording.value = true }
                .onFailure { _events.tryEmit(it.message ?: "Microphone unavailable.") }
        }
    }

    fun cancelChatMicRecording() {
        _isChatMicRecording.value = false
        voiceRecorder.stopAndDiscard()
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

    // --- Dictation & Handwritten Notebook Checker ---

    private val _selectedDictationPassage = MutableStateFlow(DEFAULT_DICTATION_PASSAGES.first())
    val selectedDictationPassage: StateFlow<DictationPassage> = _selectedDictationPassage.asStateFlow()

    private val _dictationLineIndex = MutableStateFlow(0)
    val dictationLineIndex: StateFlow<Int> = _dictationLineIndex.asStateFlow()

    private val _dictationBitmap = MutableStateFlow<Bitmap?>(null)
    val dictationBitmap: StateFlow<Bitmap?> = _dictationBitmap.asStateFlow()

    private val _dictationCheckState = MutableStateFlow<UiState<DictationCheckResult>?>(null)
    val dictationCheckState: StateFlow<UiState<DictationCheckResult>?> = _dictationCheckState.asStateFlow()

    private val _isGeneratingDictation = MutableStateFlow(false)
    val isGeneratingDictation: StateFlow<Boolean> = _isGeneratingDictation.asStateFlow()

    fun selectDictationPassage(passage: DictationPassage) {
        _selectedDictationPassage.value = passage
        _dictationLineIndex.value = 0
        _dictationCheckState.value = null
        _dictationBitmap.value = null
    }

    fun stepDictationLine(delta: Int) {
        val maxIdx = (_selectedDictationPassage.value.lines.size - 1).coerceAtLeast(0)
        _dictationLineIndex.value = (_dictationLineIndex.value + delta).coerceIn(0, maxIdx)
    }

    fun generateFreshDictation(topic: String, mode: DictationMode, wordCount: Int) {
        viewModelScope.launch {
            _isGeneratingDictation.value = true
            try {
                val safeTopic = topic.ifBlank { "everyday English" }
                val passage = if (mode == DictationMode.WORDS) {
                    aiService.generateDictationWords(safeTopic, wordCount, currentLevel())
                } else {
                    aiService.generateDictationPassage(safeTopic, currentLevel())
                }
                selectDictationPassage(passage)
                _events.tryEmit("New dictation ready: ${passage.title}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.tryEmit(e.localizedMessage ?: "Could not generate dictation.")
            } finally {
                _isGeneratingDictation.value = false
            }
        }
    }

    fun checkHandwrittenDictationPhoto(context: Context, uri: Uri) {
        viewModelScope.launch {
            _dictationCheckState.value = UiState.Loading
            try {
                val bitmap = loadBitmapFromUri(context, uri)
                _dictationBitmap.value = bitmap
                val result = aiService.checkDictationCopy(
                    expectedLines = _selectedDictationPassage.value.lines,
                    handwritingBitmap = bitmap,
                    typedText = null
                )
                _dictationCheckState.value = UiState.Success(result)
                repository.saveSession(
                    mode = "photo",
                    title = "Dictation: ${_selectedDictationPassage.value.title}",
                    summary = result.summaryFeedback.ifBlank { "Spelling check completed." },
                    transcript = result.transcribedHandwriting,
                    feedback = "Found ${result.mistakes.size} items to polish.",
                    durationSeconds = 120,
                    score = result.accuracyScore
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Dictation photo check failed", e)
                _dictationCheckState.value = UiState.Error(e.localizedMessage ?: "Could not check notebook photo.")
            }
        }
    }

    fun checkHandwrittenDictationBitmap(bitmap: Bitmap) {
        viewModelScope.launch {
            _dictationCheckState.value = UiState.Loading
            _dictationBitmap.value = bitmap
            try {
                val result = aiService.checkDictationCopy(
                    expectedLines = _selectedDictationPassage.value.lines,
                    handwritingBitmap = bitmap,
                    typedText = null
                )
                _dictationCheckState.value = UiState.Success(result)
                repository.saveSession(
                    mode = "photo",
                    title = "Dictation: ${_selectedDictationPassage.value.title}",
                    summary = result.summaryFeedback.ifBlank { "Spelling check completed." },
                    transcript = result.transcribedHandwriting,
                    feedback = "Found ${result.mistakes.size} items to polish.",
                    durationSeconds = 120,
                    score = result.accuracyScore
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _dictationCheckState.value = UiState.Error(e.localizedMessage ?: "Could not check notebook photo.")
            }
        }
    }

    fun checkTypedDictation(typedText: String) {
        if (typedText.isBlank()) return
        viewModelScope.launch {
            _dictationCheckState.value = UiState.Loading
            try {
                val result = aiService.checkDictationCopy(
                    expectedLines = _selectedDictationPassage.value.lines,
                    handwritingBitmap = null,
                    typedText = typedText.trim()
                )
                _dictationCheckState.value = UiState.Success(result)
                repository.saveSession(
                    mode = "transcribe",
                    title = "Dictation: ${_selectedDictationPassage.value.title}",
                    summary = result.summaryFeedback,
                    transcript = typedText.trim(),
                    feedback = "Found ${result.mistakes.size} spelling items.",
                    durationSeconds = 90,
                    score = result.accuracyScore
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _dictationCheckState.value = UiState.Error(e.localizedMessage ?: "Could not check your writing.")
            }
        }
    }

    // --- Speak & Transcribe Coaching Studio + Automatic Speaker Recognition ---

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

    private val _recognizedSpeakerBanner = MutableStateFlow<String?>(null)
    val recognizedSpeakerBanner: StateFlow<String?> = _recognizedSpeakerBanner.asStateFlow()

    private val _pendingUnknownSpeaker = MutableStateFlow<SpeakerMatchOutcome?>(null)
    val pendingUnknownSpeaker: StateFlow<SpeakerMatchOutcome?> = _pendingUnknownSpeaker.asStateFlow()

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
            speakerStore.stopPlayback()
            _coachingState.value = null
            _recognizedSpeakerBanner.value = null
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
                // Check speaker voiceprint in parallel while fast Gemini transcription runs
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

    // --- Speaker Library Recording & Management ---

    private val _isRecordingSpeakerEnroll = MutableStateFlow(false)
    val isRecordingSpeakerEnroll: StateFlow<Boolean> = _isRecordingSpeakerEnroll.asStateFlow()

    fun toggleEnrollSpeakerRecording() {
        if (_isRecordingSpeakerEnroll.value) {
            _isRecordingSpeakerEnroll.value = false
            val elapsed = voiceRecorder.elapsedSeconds().coerceAtLeast(1)
            voiceRecorder.stopAndReadBytes().onSuccess { (bytes, _) ->
                viewModelScope.launch {
                    val outcome = speakerStore.evaluateClip(bytes, elapsed)
                    if (outcome.isNewVoice) {
                        _pendingUnknownSpeaker.value = outcome
                    } else {
                        _recognizedSpeakerBanner.value = "Recognized voice: ${outcome.matchedSpeakerName}"
                        _events.tryEmit("Welcome back, ${outcome.matchedSpeakerName}! Voice matched.")
                    }
                }
            }.onFailure {
                _events.tryEmit(it.message ?: "Recording failed.")
            }
        } else {
            ttsPlayer.stop()
            speakerStore.stopPlayback()
            voiceRecorder.startRecording()
                .onSuccess { _isRecordingSpeakerEnroll.value = true }
                .onFailure { _events.tryEmit(it.message ?: "Microphone unavailable.") }
        }
    }

    fun savePendingSpeakerSample(name: String) {
        val pending = _pendingUnknownSpeaker.value ?: return
        _pendingUnknownSpeaker.value = null
        viewModelScope.launch {
            val saved = speakerStore.saveNamedSample(
                name = name,
                audioBytes = pending.pendingSampleBytes,
                fingerprint = pending.pendingFingerprint,
                durationSec = pending.pendingDurationSec
            )
            _recognizedSpeakerBanner.value = "Saved voice sample for ${saved.speakerName}"
            _events.tryEmit("Saved ${saved.speakerName}'s voice sample!")
        }
    }

    fun dismissPendingSpeaker() {
        _pendingUnknownSpeaker.value = null
    }

    fun togglePlaySpeakerSample(sample: SpeakerSample) {
        ttsPlayer.stop()
        speakerStore.togglePlayback(sample)
    }

    fun renameSpeaker(speakerId: String, newName: String) {
        speakerStore.renameSpeaker(speakerId, newName)
        _events.tryEmit("Speaker renamed to $newName")
    }

    fun deleteSpeakerSample(sample: SpeakerSample) {
        speakerStore.deleteSample(sample.id)
        _events.tryEmit("Deleted audio sample")
    }

    // --- Real-Time Live Voice Conversation (gemini-4-live) + Audio Routing + Punjabi Captions ---

    private val _liveState = MutableStateFlow(LiveConnectionState.IDLE)
    val liveState: StateFlow<LiveConnectionState> = _liveState.asStateFlow()

    private val _liveError = MutableStateFlow<String?>(null)
    val liveError: StateFlow<String?> = _liveError.asStateFlow()

    private val _liveSeconds = MutableStateFlow(0)
    val liveSeconds: StateFlow<Int> = _liveSeconds.asStateFlow()

    private val _liveScenario = MutableStateFlow(DEFAULT_SCENARIOS.first())
    val liveScenario: StateFlow<TutorScenario> = _liveScenario.asStateFlow()

    private val _liveLines = MutableStateFlow<List<LiveTranscriptLine>>(emptyList())
    val liveLines: StateFlow<List<LiveTranscriptLine>> = _liveLines.asStateFlow()

    private val _liveFullPunjabi = MutableStateFlow<String?>(null)
    val liveFullPunjabi: StateFlow<String?> = _liveFullPunjabi.asStateFlow()

    private val _isTranslatingLive = MutableStateFlow(false)
    val isTranslatingLive: StateFlow<Boolean> = _isTranslatingLive.asStateFlow()

    private val _isLiveCaptionRecording = MutableStateFlow(false)
    val isLiveCaptionRecording: StateFlow<Boolean> = _isLiveCaptionRecording.asStateFlow()

    private val _useFishAudioCall = MutableStateFlow(settingsStore.preferences.value.fishAudio.enabled)
    val useFishAudioCall: StateFlow<Boolean> = _useFishAudioCall.asStateFlow()

    private val _isFishCallRecording = MutableStateFlow(false)
    val isFishCallRecording: StateFlow<Boolean> = _isFishCallRecording.asStateFlow()

    private val _isFishCallProcessing = MutableStateFlow(false)
    val isFishCallProcessing: StateFlow<Boolean> = _isFishCallProcessing.asStateFlow()

    private var liveSession: LiveSession? = null
    private var liveTimerJob: Job? = null
    private var liveConnectJob: Job? = null

    fun selectLiveScenario(scenario: TutorScenario) {
        _liveScenario.value = scenario
    }

    fun toggleFishAudioCallMode() {
        val fishCfg = localPrefs.value.fishAudio
        if (!_useFishAudioCall.value && fishCfg.apiKey.isBlank()) {
            _events.tryEmit("Add your Fish.audio API key in Settings → Voice & Audio first.")
            return
        }
        val wasActive = _liveState.value == LiveConnectionState.LIVE || _liveState.value == LiveConnectionState.CONNECTING
        if (wasActive) endLiveVoiceCall(saveSummary = false)
        _useFishAudioCall.value = !_useFishAudioCall.value
        _events.tryEmit(
            if (_useFishAudioCall.value) "Live Call switched to Fish.audio (${fishCfg.model})"
            else "Live Call switched to Built-in Live"
        )
    }

    fun deleteCallHistory(id: String) {
        callHistoryStore.deleteCall(id)
        _events.tryEmit("Removed saved call from phone storage")
    }

    fun deleteCallHistoryItems(ids: Set<String>) {
        if (ids.isEmpty()) return
        callHistoryStore.deleteCalls(ids)
        _events.tryEmit("Deleted ${ids.size} saved calls")
    }

    fun deleteAllCallHistory() {
        callHistoryStore.deleteAllCalls()
        _events.tryEmit("All call chat history deleted")
    }

    private fun decodeLatestScreenBitmap(): Bitmap? {
        if (!ScreenShareService.isSharing.value) return null
        val bytes = ScreenShareService.latestFrameBytes.value ?: return null
        return runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
    }

    fun startScreenCast(context: Context, resultCode: Int, data: Intent) {
        ScreenShareService.onFrameCaptured = { jpegBytes ->
            val session = liveSession
            if (session != null && _liveState.value == LiveConnectionState.LIVE && !_useFishAudioCall.value) {
                // Backpressure guard: never flood the WebSocket if the previous frame is still uploading
                if (isSendingScreenFrame.compareAndSet(false, true)) {
                    viewModelScope.launch(Dispatchers.IO) {
                        try {
                            runCatching { session.sendVideoRealtime(InlineData(jpegBytes, "image/jpeg")) }
                        } finally {
                            isSendingScreenFrame.set(false)
                        }
                    }
                }
            }
        }
        ScreenShareService.start(context, resultCode, data)
        callAudioRouter.reapplyCurrentRoute()
        _liveLines.update {
            it + LiveTranscriptLine(
                id = UUID.randomUUID().toString(),
                fromUser = true,
                text = "Screen sharing is ON — you can keep talking",
                isFinal = true,
                isSystemNote = true
            )
        }
        _events.tryEmit("Screen sharing started — switch to any app and keep talking!")
    }

    fun stopScreenCast(context: Context) {
        ScreenShareService.onFrameCaptured = null
        ScreenShareService.stop(context)
        _events.tryEmit("Screen sharing stopped")
    }

    private fun appendLiveTranscriptChunk(fromUser: Boolean, chunk: String) {
        if (chunk.isBlank()) return
        _liveLines.update { current ->
            val last = current.lastOrNull()
            if (last != null && last.fromUser == fromUser && !last.isFinal) {
                current.dropLast(1) + last.copy(text = (last.text + chunk).replace("  ", " "))
            } else {
                val finalized = if (last != null && !last.isFinal) {
                    current.dropLast(1) + last.copy(isFinal = true)
                } else current
                finalized + LiveTranscriptLine(
                    id = UUID.randomUUID().toString(),
                    fromUser = fromUser,
                    text = chunk.trimStart(),
                    isFinal = false
                )
            }
        }
    }

    fun startLiveVoiceCall() {
        if (_liveState.value == LiveConnectionState.CONNECTING || _liveState.value == LiveConnectionState.LIVE) return
        stopSpeech()
        speakerStore.stopPlayback()
        callAudioRouter.startCallRouting(localPrefs.value.audioRouteMode)
        val headsetConnected = audioRouteStatus.value.headphonesConnected
        proximityManager.start(enableScreenOff = !headsetConnected && localPrefs.value.audioRouteMode != AudioRouteMode.SPEAKER)

        _liveError.value = null
        _liveSeconds.value = 0
        _liveFullPunjabi.value = null
        _liveLines.value = emptyList()

        // Fish.audio / API Call Mode (works with or without Firebase!)
        val useApiCallMode = (_useFishAudioCall.value && localPrefs.value.fishAudio.apiKey.isNotBlank()) || !isBuiltInAiAvailable
        if (useApiCallMode) {
            if (!_useFishAudioCall.value) _useFishAudioCall.value = true
            _liveState.value = LiveConnectionState.LIVE
            val starter = _liveScenario.value.starterMessage
            _liveLines.value = listOf(
                LiveTranscriptLine(id = UUID.randomUUID().toString(), fromUser = false, text = starter, isFinal = true)
            )
            liveTimerJob?.cancel()
            liveTimerJob = viewModelScope.launch {
                while (isActive) {
                    delay(1000L)
                    _liveSeconds.value += 1
                }
            }
            toggleSpeakText("fish_call_start", starter, expressive = false, inCall = true)
            return
        }

        _liveState.value = LiveConnectionState.CONNECTING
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

                val config = liveAudioConversationConfig {
                    enableInterruptions = true
                    initializationHandler = { recordBuilder, trackBuilder ->
                        runCatching {
                            recordBuilder.setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
                        }
                        runCatching {
                            trackBuilder.setAudioAttributes(
                                AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                    .build()
                            )
                        }
                    }
                    transcriptHandler = { inputTranscription, outputTranscription ->
                        inputTranscription?.text?.takeIf { it.isNotBlank() }?.let { txt ->
                            appendLiveTranscriptChunk(fromUser = true, chunk = txt)
                        }
                        outputTranscription?.text?.takeIf { it.isNotBlank() }?.let { txt ->
                            appendLiveTranscriptChunk(fromUser = false, chunk = txt)
                        }
                    }
                }
                session.startAudioConversation(config)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Live API session error", e)
                _liveError.value = e.localizedMessage ?: "Could not connect to Live Voice Call."
                _liveState.value = LiveConnectionState.ERROR
                closeLiveSessionOnly()
                proximityManager.stop()
                callAudioRouter.stopCallRouting()
            }
        }
    }

    fun toggleFishCallSpeak() {
        if (_isFishCallRecording.value) {
            _isFishCallRecording.value = false
            voiceRecorder.stopAndReadBytes().onSuccess { (bytes, mime) ->
                fishCallJob?.cancel()
                fishCallJob = viewModelScope.launch {
                    _isFishCallProcessing.value = true
                    try {
                        val userText = aiService.transcribeOnly(bytes, mime).trim()
                        if (userText.isBlank()) {
                            _events.tryEmit("Didn't catch clear speech — please try again.")
                            return@launch
                        }
                        if (_liveState.value != LiveConnectionState.LIVE) return@launch
                        _liveLines.update { it + LiveTranscriptLine(UUID.randomUUID().toString(), true, userText, isFinal = true) }
                        val filtered = _liveLines.value.dropLast(1).filter { !it.isSystemNote && it.text.isNotBlank() }
                        val history = filtered.map {
                            content(if (it.fromUser) "user" else "model") { text(it.text) }
                        }
                        val plainHist = filtered.map { it.fromUser to it.text }
                        val screenBmp = decodeLatestScreenBitmap()
                        val reply = aiService.sendTutorChatTurn(
                            history = history,
                            userMessage = userText,
                            scenario = _liveScenario.value,
                            level = currentLevel(),
                            imageBitmap = screenBmp,
                            plainHistory = plainHist
                        )
                        if (_liveState.value != LiveConnectionState.LIVE) return@launch
                        val replyLine = LiveTranscriptLine(UUID.randomUUID().toString(), false, reply.reply, isFinal = true)
                        _liveLines.update { it + replyLine }
                        toggleSpeakText("fish_call_${replyLine.id}", reply.reply, expressive = false, inCall = true)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        _events.tryEmit(e.localizedMessage ?: "Voice turn failed.")
                    } finally {
                        _isFishCallProcessing.value = false
                    }
                }
            }.onFailure {
                _events.tryEmit(it.message ?: "Could not record voice turn.")
            }
        } else {
            stopSpeech()
            voiceRecorder.startRecording()
                .onSuccess { _isFishCallRecording.value = true }
                .onFailure { _events.tryEmit(it.message ?: "Microphone unavailable.") }
        }
    }

    fun shareCameraFrameInLiveCall(bitmap: Bitmap) {
        viewModelScope.launch {
            try {
                val stream = java.io.ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, 78, stream)
                val jpeg = stream.toByteArray()
                val session = liveSession
                if (session != null && _liveState.value == LiveConnectionState.LIVE && !_useFishAudioCall.value) {
                    session.sendVideoRealtime(InlineData(jpeg, "image/jpeg"))
                    session.send("Look at what I just showed you on my camera and talk about it naturally in 1-2 short sentences.")
                    _liveLines.update {
                        it + LiveTranscriptLine(UUID.randomUUID().toString(), true, "Shared camera view", isFinal = true)
                    }
                } else {
                    _liveLines.update {
                        it + LiveTranscriptLine(UUID.randomUUID().toString(), true, "Shared image / screen view", isFinal = true)
                    }
                    val analysis = aiService.analyzePhotoForEnglish(bitmap, currentLevel())
                    val responseText = "${analysis.description} ${analysis.conversationQuestion}".trim()
                    _liveLines.update {
                        it + LiveTranscriptLine(UUID.randomUUID().toString(), false, responseText, isFinal = true)
                    }
                    toggleSpeakText("live_cam_${System.currentTimeMillis()}", responseText, expressive = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.tryEmit(e.localizedMessage ?: "Could not share camera/screen view.")
            }
        }
    }

    fun shareScreenUriInLiveCall(context: Context, uri: Uri) {
        viewModelScope.launch {
            try {
                val bitmap = loadBitmapFromUri(context, uri)
                shareCameraFrameInLiveCall(bitmap)
            } catch (e: Exception) {
                _events.tryEmit("Could not load selected screenshot/image.")
            }
        }
    }

    fun sendLiveTextNote(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty()) return
        _liveNoteError.value = null
        val userLine = LiveTranscriptLine(id = UUID.randomUUID().toString(), fromUser = true, text = text, isFinal = true)
        _liveLines.update { it + userLine }

        // If Built-in Gemini Live session is active, send directly into the real-time voice stream!
        val activeLive = liveSession
        if (activeLive != null && _liveState.value == LiveConnectionState.LIVE && !_useFishAudioCall.value) {
            liveNoteJob?.cancel()
            liveNoteJob = viewModelScope.launch(Dispatchers.IO) {
                runCatching {
                    activeLive.send(text)
                }.onFailure { err ->
                    _liveNoteError.value = err.localizedMessage ?: "Failed sending message to live call."
                }
            }
            return
        }

        // Fast REST turn with full history + optional active screen-share frame + visible spinner
        liveNoteJob?.cancel()
        liveNoteJob = viewModelScope.launch {
            _isLiveNoteSending.value = true
            try {
                val filtered = _liveLines.value
                    .dropLast(1)
                    .filter { !it.isSystemNote && it.text.isNotBlank() }
                val history = filtered.map {
                    content(if (it.fromUser) "user" else "model") { text(it.text) }
                }
                val plainHist = filtered.map { it.fromUser to it.text }
                val screenBmp = decodeLatestScreenBitmap()
                val reply = aiService.sendTutorChatTurn(
                    history = history,
                    userMessage = text,
                    scenario = _liveScenario.value,
                    level = currentLevel(),
                    imageBitmap = screenBmp,
                    plainHistory = plainHist
                )
                val replyLine = LiveTranscriptLine(
                    id = UUID.randomUUID().toString(),
                    fromUser = false,
                    text = reply.reply,
                    isFinal = true
                )
                _liveLines.update { it + replyLine }
                if (_liveState.value == LiveConnectionState.LIVE && _useFishAudioCall.value) {
                    toggleSpeakText("live_reply_${replyLine.id}", reply.reply, inCall = true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: TimeoutCancellationException) {
                val msg = "Reply timed out. Check internet or API key in Settings."
                _liveNoteError.value = msg
                _events.tryEmit(msg)
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Could not get reply. Check your API key."
                _liveNoteError.value = msg
                _events.tryEmit(msg)
            } finally {
                _isLiveNoteSending.value = false
            }
        }
    }

    fun translateLiveLine(line: LiveTranscriptLine) {
        if (!line.punjabiTranslation.isNullOrBlank()) {
            _liveLines.update { list -> list.map { if (it.id == line.id) it.copy(punjabiTranslation = null) else it } }
            return
        }
        viewModelScope.launch {
            try {
                val punjabi = aiService.translateToPunjabi(line.text)
                _liveLines.update { list -> list.map { if (it.id == line.id) it.copy(punjabiTranslation = punjabi) else it } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.tryEmit(e.localizedMessage ?: "Translation failed.")
            }
        }
    }

    fun toggleTranslateLiveFullChat() {
        if (_liveFullPunjabi.value != null) {
            _liveFullPunjabi.value = null
            return
        }
        val text = _liveLines.value.joinToString("\n") {
            (if (it.fromUser) "You: " else "Tutor: ") + it.text
        }
        if (text.isBlank()) return
        viewModelScope.launch {
            _isTranslatingLive.value = true
            try {
                _liveFullPunjabi.value = aiService.translateToPunjabi(text)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.tryEmit(e.localizedMessage ?: "Translation failed.")
            } finally {
                _isTranslatingLive.value = false
            }
        }
    }

    fun endLiveVoiceCall(saveSummary: Boolean = true) {
        val elapsed = _liveSeconds.value
        val scenarioTitle = _liveScenario.value.title
        val linesSnapshot = _liveLines.value.filter { !it.isSystemNote }
        val engineLabel = if (_useFishAudioCall.value) "Fish.audio" else "Built-in Live"
        val transcriptText = linesSnapshot.joinToString("\n") {
            (if (it.fromUser) "You: " else "Tutor: ") + it.text
        }.take(3900)
        // Immediately halt ALL speech, in-flight AI turns, Fish.audio recording, and live screen cast!
        fishCallJob?.cancel()
        fishCallJob = null
        liveNoteJob?.cancel()
        liveNoteJob = null
        _isLiveNoteSending.value = false
        _liveNoteError.value = null
        _isFishCallProcessing.value = false
        stopSpeech()
        ScreenShareService.onFrameCaptured = null

        if (_isFishCallRecording.value) {
            _isFishCallRecording.value = false
            voiceRecorder.stopAndDiscard()
        }
        closeLiveSessionOnly()
        proximityManager.stop()
        callAudioRouter.stopCallRouting()
        _liveState.value = LiveConnectionState.IDLE
        _liveSeconds.value = 0

        // ALWAYS save full call chat transcript to local phone storage immediately on hang-up!
        if (linesSnapshot.isNotEmpty()) {
            callHistoryStore.saveCall(
                scenarioTitle = scenarioTitle,
                voiceEngineLabel = engineLabel,
                durationSeconds = elapsed,
                messages = linesSnapshot.map {
                    CallHistoryMessage(
                        fromUser = it.fromUser,
                        text = it.text,
                        punjabiTranslation = it.punjabiTranslation
                    )
                }
            )
            _events.tryEmit("Call saved to Call Chat History on your phone.")
        }

        if (saveSummary && (elapsed >= 5 || linesSnapshot.isNotEmpty())) {
            viewModelScope.launch {
                repository.saveSession(
                    mode = "voice",
                    title = "Live: $scenarioTitle",
                    summary = "Call (${elapsed}s) · $engineLabel",
                    transcript = transcriptText.ifBlank { "Live audio dialogue completed on $scenarioTitle." },
                    feedback = "Practiced live listening & speaking.",
                    durationSeconds = elapsed.coerceAtLeast(15),
                    score = 92
                )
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
        deviceTtsFallback.shutdown()
        speakerStore.stopPlayback()
        voiceRecorder.stopAndDiscard()
        proximityManager.stop()
        callAudioRouter.stopCallRouting()
        closeLiveSessionOnly()
    }
}
