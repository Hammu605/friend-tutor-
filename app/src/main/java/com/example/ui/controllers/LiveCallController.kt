package com.example.ui.controllers

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.MediaRecorder
import android.util.Log
import com.example.audio.AudioRouteMode
import com.example.audio.AudioRouteStatus
import com.example.audio.BargeInDetector
import com.example.audio.CallAudioRouter
import com.example.audio.CallProximityManager
import com.example.audio.ScreenShareService
import com.example.audio.SpeakerProfileStore
import com.example.audio.VoiceClipRecorder
import com.example.data.CallHistoryMessage
import com.example.data.CallHistoryStore
import com.example.data.DEFAULT_SCENARIOS
import com.example.data.FriendMemoryStore
import com.example.data.GeminiTutorService
import com.example.data.LiveTranscriptLine
import com.example.data.LocalTutorPreferences
import com.example.data.SavedCallRecord
import com.example.data.TutorRepository
import com.example.data.TutorScenario
import com.example.ui.LiveConnectionState
import com.google.firebase.ai.type.InlineData
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.liveAudioConversationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

private const val TAG = "LiveCallController"
private const val FISH_VAD_POLL_MS = 100L
private const val FISH_SPEECH_ONSET_AMPLITUDE = 0.21f
private const val FISH_SILENCE_AMPLITUDE = 0.15f
private const val FISH_SPEECH_ONSET_TICKS = 2
private const val FISH_SILENCE_SUBMIT_MS = 700L
private const val FISH_MAX_UTTERANCE_MS = 22_000L
private const val FISH_IDLE_LISTEN_TIMEOUT_MS = 45_000L
private const val CAMERA_FRAME_FRESH_MS = 12_000L
private const val LIVE_CONNECT_TIMEOUT_MS = 15_000L
private const val LIVE_CLOSE_TIMEOUT_MS = 2_000L
// Gemini Live WebSocket sessions expire on the server around 10–15 minutes;
// refresh proactively at 9m30s with recent context so long calls never go silent.
private const val PROACTIVE_SESSION_REFRESH_MS = 9 * 60_000L + 30_000L

/**
 * Isolated Live Call module owning:
 * - Real-time Built-in Gemini Live call with quiet auto-reconnect (fixes ~11-min server drop)
 * - Fast single-trip Fish.audio call mode (Gemini audio+vision reply + forced Fish.audio voice)
 * - Live Camera frame caching so BOTH Built-in Live & Fish.audio see the camera continuously
 * - Audio routing (Ear Mode / Speaker / Headphones)
 * - Proximity sensor policy via [CallProximityManager.updatePolicy]
 * - Full-screen MediaProjection casting via [ScreenShareService]
 * - Local Call Chat History saving & multi-delete
 */
@OptIn(PublicPreviewAPI::class)
class LiveCallController(
    private val scope: CoroutineScope,
    private val aiService: GeminiTutorService,
    private val repository: TutorRepository,
    private val voiceRecorder: VoiceClipRecorder,
    private val callAudioRouter: CallAudioRouter,
    private val proximityManager: CallProximityManager,
    private val speakerStore: SpeakerProfileStore,
    private val callHistoryStore: CallHistoryStore,
    private val speechController: SpeechController,
    private val prefsProvider: () -> LocalTutorPreferences,
    private val levelProvider: () -> String,
    private val voiceProvider: () -> String,
    private val emitEvent: (String) -> Unit,
    private val friendMemoryStore: FriendMemoryStore? = null
) {
    val audioRouteStatus: StateFlow<AudioRouteStatus> = callAudioRouter.status
    val isNearEar: StateFlow<Boolean> = proximityManager.isNearEar
    val isSensorArmed: StateFlow<Boolean> = proximityManager.isSensorArmed
    val shouldBlackoutScreen: StateFlow<Boolean> = proximityManager.shouldBlackoutScreen
    val callHistory: StateFlow<List<SavedCallRecord>> = callHistoryStore.records
    val isScreenSharing: StateFlow<Boolean> = ScreenShareService.isSharing

    private val _liveState = MutableStateFlow(LiveConnectionState.IDLE)
    val liveState: StateFlow<LiveConnectionState> = _liveState.asStateFlow()

    private val _liveError = MutableStateFlow<String?>(null)
    val liveError: StateFlow<String?> = _liveError.asStateFlow()

    private val _liveActivityStatus = MutableStateFlow("")
    val liveActivityStatus: StateFlow<String> = _liveActivityStatus.asStateFlow()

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

    private val _useFishAudioCall = MutableStateFlow(prefsProvider().fishAudio.enabled)
    val useFishAudioCall: StateFlow<Boolean> = _useFishAudioCall.asStateFlow()

    private val _isFishCallRecording = MutableStateFlow(false)
    val isFishCallRecording: StateFlow<Boolean> = _isFishCallRecording.asStateFlow()

    private val _isFishCallProcessing = MutableStateFlow(false)
    val isFishCallProcessing: StateFlow<Boolean> = _isFishCallProcessing.asStateFlow()

    private val _isLiveNoteReplying = MutableStateFlow(false)
    val isLiveNoteReplying: StateFlow<Boolean> = _isLiveNoteReplying.asStateFlow()

    private val _liveInlineError = MutableStateFlow<String?>(null)
    val liveInlineError: StateFlow<String?> = _liveInlineError.asStateFlow()

    private var liveSession: LiveSession? = null
    private var liveTimerJob: Job? = null
    private var liveConnectJob: Job? = null
    private var fishCallJob: Job? = null
    private var fishVadJob: Job? = null
    private var fishStartJob: Job? = null
    private var fishListenStartJob: Job? = null
    private var liveNoteJob: Job? = null
    private var lastLiveStarter: String? = null
    private val bargeInDetector = BargeInDetector()
    private val isSendingVideoFrame = AtomicBoolean(false)
    private val liveSessionGeneration = AtomicInteger(0)

    @Volatile
    private var latestCameraFrameBytes: ByteArray? = null

    @Volatile
    private var latestCameraFrameAtMs: Long = 0L

    @Volatile
    private var latestScreenFrameBytes: ByteArray? = null

    init {
        scope.launch {
            callAudioRouter.status
                .map { Triple(it.selectedMode, it.isSpeakerOn, it.headphonesConnected) }
                .distinctUntilChanged()
                .collect { syncProximityPolicy() }
        }
    }

    fun selectLiveScenario(scenario: TutorScenario) {
        _liveScenario.value = scenario
    }

    fun setFishAudioCallFlag(enabled: Boolean) {
        _useFishAudioCall.value = enabled
    }

    fun refreshAudioDevices() {
        callAudioRouter.refreshDevices()
        syncProximityPolicy()
    }

    fun applyAudioRoute(mode: AudioRouteMode) {
        callAudioRouter.applyRoute(mode)
        syncProximityPolicy()
    }

    fun clearLiveCameraFrame() {
        latestCameraFrameBytes = null
        latestCameraFrameAtMs = 0L
    }

    private fun freshVisualFrameOrNull(): ByteArray? {
        if (ScreenShareService.isSharing.value) {
            latestScreenFrameBytes?.let { return it }
        }
        val bytes = latestCameraFrameBytes ?: return null
        return if (System.currentTimeMillis() - latestCameraFrameAtMs <= CAMERA_FRAME_FRESH_MS) bytes else null
    }

    /**
     * Single point ensuring the Ear Proximity Sensor is ALWAYS armed during a call
     * unless the user explicitly selected Speaker Mode or headphones are connected.
     */
    private fun syncProximityPolicy() {
        val active = _liveState.value == LiveConnectionState.LIVE || _liveState.value == LiveConnectionState.CONNECTING
        val status = callAudioRouter.status.value
        val isSpeakerExplicit = status.selectedMode == AudioRouteMode.SPEAKER || status.isSpeakerOn
        proximityManager.updatePolicy(
            callActive = active,
            isSpeakerSelected = isSpeakerExplicit,
            headphonesConnected = status.headphonesConnected
        )
    }

    fun toggleFishAudioCallMode() {
        setLiveVoiceEngine(useFish = !_useFishAudioCall.value)
    }

    /**
     * Hot-swaps Built-in Live ↔ Fish.audio WITHOUT ending the call, clearing chat history,
     * or popping up noisy bottom banners over End Call.
     */
    fun setLiveVoiceEngine(useFish: Boolean, targetBuiltInVoice: String? = null) {
        val switchingVoiceToo = targetBuiltInVoice != null
        if (_useFishAudioCall.value == useFish && !switchingVoiceToo) return
        val fishCfg = prefsProvider().fishAudio
        if (useFish && fishCfg.apiKey.isBlank()) {
            emitEvent("Add your Fish.audio API key in Settings → Voice & Audio first.")
            return
        }
        val wasActive = _liveState.value == LiveConnectionState.LIVE || _liveState.value == LiveConnectionState.CONNECTING
        _useFishAudioCall.value = useFish

        if (!wasActive) return

        if (useFish) {
            liveSessionGeneration.incrementAndGet()
            _liveState.value = LiveConnectionState.LIVE
            _liveActivityStatus.value = "Live"
            speechController.setCallAudioRouting(true)
            fishStartJob?.cancel()
            fishStartJob = scope.launch {
                closeLiveSessionAndAwait(keepTimer = true)
                delay(280L)
                if (_liveState.value != LiveConnectionState.LIVE || !_useFishAudioCall.value) return@launch
                val lastLine = _liveLines.value.lastOrNull()
                if (lastLine != null && lastLine.fromUser && lastLine.text.isNotBlank()) {
                    replyWithGeminiAndFishVoice(lastLine.text, appendUserLine = false)
                } else {
                    startFishAutoListen()
                }
            }
        } else {
            cancelFishLoops()
            speechController.stop()
            reconnectBuiltInLiveInSameChat(targetBuiltInVoice ?: voiceProvider())
        }
    }

    /**
     * Single-call switch to a Built-in voice (Kore ↔ Puck), avoiding double-reconnects
     * when jumping straight from Fish.audio to a specific Built-in voice.
     */
    fun onBuiltInVoiceSelected(voiceName: String) {
        val wasActive = _liveState.value == LiveConnectionState.LIVE || _liveState.value == LiveConnectionState.CONNECTING
        if (!wasActive) return
        if (_useFishAudioCall.value) {
            setLiveVoiceEngine(useFish = false, targetBuiltInVoice = voiceName)
        } else {
            reconnectBuiltInLiveInSameChat(voiceName)
        }
    }

    fun onStyleModeChanged() {
        if (_liveState.value == LiveConnectionState.LIVE && !_useFishAudioCall.value) {
            reconnectBuiltInLiveInSameChat(voiceProvider())
        }
    }

    private fun buildRecentContextSummary(): String? {
        val recent = _liveLines.value.filterNot { it.isSystemNote }.takeLast(14)
        if (recent.isEmpty()) return null
        return recent.joinToString("\n") { (if (it.fromUser) "Learner: " else "Tutor: ") + it.text }.take(2600)
    }

    private fun reconnectBuiltInLiveInSameChat(voiceName: String) {
        val generation = liveSessionGeneration.incrementAndGet()
        _liveState.value = LiveConnectionState.LIVE
        _liveActivityStatus.value = "Reconnecting..."
        syncProximityPolicy()
        liveConnectJob?.cancel()
        liveConnectJob = scope.launch {
            closeLiveSessionAndAwait(keepTimer = true)
            if (generation != liveSessionGeneration.get()) return@launch
            runBuiltInLiveLoop(
                generation = generation,
                voiceName = voiceName,
                initialContext = buildRecentContextSummary(),
                isInitialStart = false
            )
        }
    }

    fun deleteCallHistory(id: String) {
        callHistoryStore.deleteCall(id)
        emitEvent("Removed saved call from phone storage")
    }

    fun deleteCallHistoryItems(ids: Set<String>) {
        if (ids.isEmpty()) return
        callHistoryStore.deleteCalls(ids)
        emitEvent("Deleted ${ids.size} saved calls")
    }

    fun deleteAllCallHistory() {
        callHistoryStore.deleteAllCalls()
        emitEvent("All call chat history deleted")
    }

    /**
     * Caches the latest live camera frame for Fish.audio AND streams it immediately to
     * Gemini Live (without overlapping sends) when in Built-in Live mode.
     */
    fun sendLiveVideoFrame(jpegBytes: ByteArray) {
        latestCameraFrameBytes = jpegBytes
        latestCameraFrameAtMs = System.currentTimeMillis()
        dispatchVideoFrameToLiveSession(jpegBytes)
    }

    private fun sendScreenShareFrame(jpegBytes: ByteArray) {
        latestScreenFrameBytes = jpegBytes
        dispatchVideoFrameToLiveSession(jpegBytes)
    }

    private fun dispatchVideoFrameToLiveSession(jpegBytes: ByteArray) {
        val session = liveSession ?: return
        if (_liveState.value != LiveConnectionState.LIVE || _useFishAudioCall.value) return
        if (!isSendingVideoFrame.compareAndSet(false, true)) return
        scope.launch(Dispatchers.IO) {
            try {
                runCatching { session.sendVideoRealtime(InlineData(jpegBytes, "image/jpeg")) }
            } finally {
                isSendingVideoFrame.set(false)
            }
        }
    }

    fun startScreenCast(context: Context, resultCode: Int, data: Intent) {
        ScreenShareService.onFrameCaptured = { jpegBytes ->
            sendScreenShareFrame(jpegBytes)
        }
        ScreenShareService.onOverlayStopRequested = {
            latestScreenFrameBytes = null
            _liveLines.update {
                it + LiveTranscriptLine(
                    id = UUID.randomUUID().toString(),
                    fromUser = true,
                    text = "Screen sharing stopped",
                    isFinal = true,
                    isSystemNote = true
                )
            }
        }
        ScreenShareService.start(context, resultCode, data)
        _liveLines.update {
            it + LiveTranscriptLine(
                id = UUID.randomUUID().toString(),
                fromUser = true,
                text = "Live screen sharing started",
                isFinal = true,
                isSystemNote = true
            )
        }
    }

    fun stopScreenCast(context: Context) {
        ScreenShareService.onFrameCaptured = null
        ScreenShareService.onOverlayStopRequested = null
        latestScreenFrameBytes = null
        ScreenShareService.stop(context)
    }

    private fun appendLiveTranscriptChunk(fromUser: Boolean, chunk: String) {
        val cleaned = chunk.replace("**", "")
        if (cleaned.isBlank()) return
        _liveLines.update { current ->
            val last = current.lastOrNull()
            if (last != null && last.fromUser == fromUser && !last.isFinal) {
                current.dropLast(1) + last.copy(text = (last.text + cleaned).replace("  ", " "))
            } else {
                val finalized = if (last != null && !last.isFinal) {
                    current.dropLast(1) + last.copy(isFinal = true)
                } else current
                finalized + LiveTranscriptLine(
                    id = UUID.randomUUID().toString(),
                    fromUser = fromUser,
                    text = cleaned.trimStart(),
                    isFinal = false
                )
            }
        }
    }

    fun startLiveVoiceCall() {
        if (_liveState.value == LiveConnectionState.CONNECTING || _liveState.value == LiveConnectionState.LIVE) return
        speechController.stop()
        speechController.setCallAudioRouting(true)
        speakerStore.stopPlayback()
        callAudioRouter.startCallRouting(prefsProvider().audioRouteMode)

        _liveError.value = null
        _liveInlineError.value = null
        _isLiveNoteReplying.value = false
        _liveSeconds.value = 0
        _liveFullPunjabi.value = null
        _liveLines.value = emptyList()

        if (_useFishAudioCall.value && prefsProvider().fishAudio.apiKey.isNotBlank()) {
            _liveState.value = LiveConnectionState.LIVE
            _liveActivityStatus.value = "Live"
            syncProximityPolicy()
            val starter = _liveScenario.value.pickRandomStarter(exclude = lastLiveStarter)
            lastLiveStarter = starter
            _liveLines.value = listOf(
                LiveTranscriptLine(UUID.randomUUID().toString(), false, starter, isFinal = true)
            )
            startTimer()
            speakInFishCallMode(key = "fish_call_start", text = starter)
            return
        }

        val generation = liveSessionGeneration.incrementAndGet()
        _liveState.value = LiveConnectionState.CONNECTING
        _liveActivityStatus.value = "Calling..."
        syncProximityPolicy()
        liveConnectJob?.cancel()
        liveConnectJob = scope.launch {
            runBuiltInLiveLoop(
                generation = generation,
                voiceName = voiceProvider(),
                initialContext = null,
                isInitialStart = true
            )
        }
    }

    /**
     * Quiet, resilient Built-in Gemini Live session loop.
     * Automatically reconnects with recent transcript context whenever Gemini Live closes
     * after its server-side max session duration (~10–15 minutes) without blocking buttons.
     */
    private suspend fun runBuiltInLiveLoop(
        generation: Int,
        voiceName: String,
        initialContext: String?,
        isInitialStart: Boolean
    ) {
        var firstConnect = isInitialStart
        var connectRetries = 0

        while (
            generation == liveSessionGeneration.get() &&
            !_useFishAudioCall.value &&
            (_liveState.value == LiveConnectionState.CONNECTING || _liveState.value == LiveConnectionState.LIVE)
        ) {
            var activeSession: LiveSession? = null
            try {
                val contextToSend = buildRecentContextSummary() ?: initialContext
                val session = withTimeout(LIVE_CONNECT_TIMEOUT_MS) {
                    aiService.connectLiveTutorSession(
                        voiceName = voiceName,
                        scenario = _liveScenario.value,
                        level = levelProvider(),
                        priorContext = contextToSend,
                        styleMode = prefsProvider().tutorStyleMode
                    )
                }
                if (generation != liveSessionGeneration.get() || _useFishAudioCall.value) {
                    withTimeoutOrNull(LIVE_CLOSE_TIMEOUT_MS) { runCatching { session.close() } }
                    return
                }
                connectRetries = 0
                activeSession = session
                liveSession = session
                _liveState.value = LiveConnectionState.LIVE
                _liveActivityStatus.value = "Live"
                syncProximityPolicy()
                if (firstConnect) {
                    firstConnect = false
                    startTimer()
                }
                // startAudioConversation() is NON-BLOCKING in Firebase AI Logic — it runs audio
                // in the background and returns immediately! DO NOT close the session here.
                session.startAudioConversation(buildLiveAudioConfig())

                // Keep this healthy session alive until hang-up, voice switch, or proactive refresh
                // before Gemini Live's ~10–15 minute server-side session limit.
                delay(PROACTIVE_SESSION_REFRESH_MS)
                if (generation != liveSessionGeneration.get() || _useFishAudioCall.value) return
                Log.i(TAG, "Proactively refreshing long Live session after ${PROACTIVE_SESSION_REFRESH_MS / 1000}s")
                _liveActivityStatus.value = "Reconnecting..."
            } catch (e: TimeoutCancellationException) {
                if (generation != liveSessionGeneration.get() || _useFishAudioCall.value) return
                connectRetries += 1
                Log.w(TAG, "Live connect timed out after ${LIVE_CONNECT_TIMEOUT_MS}ms (attempt $connectRetries)", e)
                if (connectRetries >= 2) {
                    _liveError.value = "Could not connect to Live Call. Check internet and tap Start Live Call."
                    _liveActivityStatus.value = ""
                    _liveState.value = LiveConnectionState.ERROR
                    closeLiveSessionOnly()
                    speechController.setCallAudioRouting(false)
                    proximityManager.stop()
                    callAudioRouter.stopCallRouting()
                    return
                }
                _liveActivityStatus.value = "Reconnecting..."
                delay(800L)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation != liveSessionGeneration.get() || _useFishAudioCall.value) return
                Log.e(TAG, "Live API session error", e)
                val msg = e.localizedMessage.orEmpty()
                val isPermanent = msg.contains("401") || msg.contains("403") ||
                    msg.contains("permission", ignoreCase = true) ||
                    msg.contains("api key", ignoreCase = true) ||
                    msg.contains("quota", ignoreCase = true)
                connectRetries += 1
                if (isPermanent || connectRetries >= 2) {
                    _liveError.value = msg.ifBlank { "Live Voice Call disconnected." }
                    _liveActivityStatus.value = ""
                    _liveState.value = LiveConnectionState.ERROR
                    closeLiveSessionOnly()
                    speechController.setCallAudioRouting(false)
                    proximityManager.stop()
                    callAudioRouter.stopCallRouting()
                    return
                }
                _liveActivityStatus.value = "Reconnecting..."
                delay(800L)
            } finally {
                if (activeSession != null && liveSession === activeSession) {
                    liveSession = null
                }
                if (activeSession != null) {
                    withTimeoutOrNull(LIVE_CLOSE_TIMEOUT_MS) {
                        runCatching { activeSession.stopAudioConversation() }
                        runCatching { activeSession.close() }
                    }
                }
            }
        }
    }

    private fun buildLiveAudioConfig() = liveAudioConversationConfig {
        enableInterruptions = true
        initializationHandler = { recordBuilder, trackBuilder ->
            runCatching { recordBuilder.setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION) }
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
            inputTranscription?.text?.takeIf { it.isNotBlank() }?.let { appendLiveTranscriptChunk(true, it) }
            outputTranscription?.text?.takeIf { it.isNotBlank() }?.let { appendLiveTranscriptChunk(false, it) }
        }
    }

    private fun startTimer() {
        liveTimerJob?.cancel()
        liveTimerJob = scope.launch {
            while (isActive) {
                delay(1000L)
                _liveSeconds.value += 1
            }
        }
    }

    // --- Fast Hands-Free Fish.audio Live Call (single-trip Gemini audio+camera + Fish.audio voice) ---

    private fun speakInFishCallMode(key: String, text: String) {
        if (_liveState.value != LiveConnectionState.LIVE || !_useFishAudioCall.value) return
        _liveActivityStatus.value = "Live"
        // Listen with hardware echo cancellation; start() cancels & awaits any prior monitor safely.
        val isSpeaker = callAudioRouter.status.value.isSpeakerOn && !callAudioRouter.status.value.headphonesConnected
        bargeInDetector.start(
            scope = scope,
            isSpeakerOn = isSpeaker,
            onInterrupt = {
                scope.launch {
                    if (_liveState.value == LiveConnectionState.LIVE && _useFishAudioCall.value) {
                        speechController.stop()
                        delay(100L)
                        startFishAutoListen()
                    }
                }
            }
        )
        speechController.toggleSpeakText(
            key = key,
            text = text,
            expressive = false,
            forceFishAudio = true,
            fastFishLiveMode = true,
            onPlaybackFinished = {
                scope.launch {
                    bargeInDetector.stopAndAwait()
                    if (_liveState.value == LiveConnectionState.LIVE && _useFishAudioCall.value) {
                        startFishAutoListen()
                    }
                }
            }
        )
    }

    private fun startFishAutoListen() {
        if (_liveState.value != LiveConnectionState.LIVE || !_useFishAudioCall.value) return
        if (_isFishCallProcessing.value || _isFishCallRecording.value) return
        fishVadJob?.cancel()
        fishListenStartJob?.cancel()
        fishListenStartJob = scope.launch {
            bargeInDetector.stopAndAwait()
            if (_liveState.value != LiveConnectionState.LIVE || !_useFishAudioCall.value) return@launch
            if (_isFishCallProcessing.value || _isFishCallRecording.value) return@launch
            voiceRecorder.startRecording(useCallAudioSource = true)
                .onSuccess {
                    _isFishCallRecording.value = true
                    _liveActivityStatus.value = "Live"
                    launchFishVadMonitor()
                }
                .onFailure {
                    Log.w(TAG, "Fish auto-listen mic failed", it)
                    _isFishCallRecording.value = false
                    _liveInlineError.value = it.message ?: "Microphone unavailable."
                }
        }
    }

    private fun launchFishVadMonitor() {
        fishVadJob?.cancel()
        fishVadJob = scope.launch {
            var speechTicks = 0
            var heardSpeech = false
            var silenceStartMs = 0L
            val startedMs = System.currentTimeMillis()

            while (isActive && _isFishCallRecording.value && _useFishAudioCall.value && _liveState.value == LiveConnectionState.LIVE) {
                delay(FISH_VAD_POLL_MS)
                val now = System.currentTimeMillis()
                val amp = voiceRecorder.currentAmplitudeNormalized()

                if (!heardSpeech) {
                    if (amp >= FISH_SPEECH_ONSET_AMPLITUDE) {
                        speechTicks += 1
                        if (speechTicks >= FISH_SPEECH_ONSET_TICKS) {
                            heardSpeech = true
                            silenceStartMs = 0L
                        }
                    } else {
                        speechTicks = 0
                    }
                    // Restart silently after idle window so Fish.audio stays hands-free like Built-in Live
                    if (now - startedMs >= FISH_IDLE_LISTEN_TIMEOUT_MS && !heardSpeech) {
                        _isFishCallRecording.value = false
                        voiceRecorder.stopAndDiscard()
                        delay(200L)
                        startFishAutoListen()
                        return@launch
                    }
                } else {
                    if (amp < FISH_SILENCE_AMPLITUDE) {
                        if (silenceStartMs == 0L) silenceStartMs = now
                        if (now - silenceStartMs >= FISH_SILENCE_SUBMIT_MS) {
                            submitCurrentFishRecording()
                            return@launch
                        }
                    } else {
                        silenceStartMs = 0L
                    }
                }

                if (now - startedMs >= FISH_MAX_UTTERANCE_MS) {
                    submitCurrentFishRecording()
                    return@launch
                }
            }
        }
    }

    private fun submitCurrentFishRecording() {
        if (!_isFishCallRecording.value) return
        fishVadJob?.cancel()
        fishVadJob = null
        _isFishCallRecording.value = false
        voiceRecorder.stopAndReadBytes().onSuccess { (bytes, mime) ->
            fishCallJob?.cancel()
            fishCallJob = scope.launch {
                _isFishCallProcessing.value = true
                try {
                    val (userText, replyText) = aiService.replyToLiveAudioTurn(
                        audioBytes = bytes,
                        audioMimeType = mime,
                        cameraJpegBytes = freshVisualFrameOrNull(),
                        recentHistory = buildRecentContextSummary(),
                        scenario = _liveScenario.value,
                        level = levelProvider(),
                        styleMode = prefsProvider().tutorStyleMode
                    )
                    if (_liveState.value != LiveConnectionState.LIVE || !_useFishAudioCall.value) return@launch
                    if (userText.isBlank() || replyText.isBlank()) {
                        _isFishCallProcessing.value = false
                        delay(200L)
                        startFishAutoListen()
                        return@launch
                    }
                    // Show live reply text immediately before Fish.audio finishes downloading TTS audio.
                    friendMemoryStore?.recordTutorQuestionsFromText(replyText)
                    _liveLines.update { current ->
                        current +
                            LiveTranscriptLine(UUID.randomUUID().toString(), true, userText, isFinal = true) +
                            LiveTranscriptLine(UUID.randomUUID().toString(), false, replyText, isFinal = true)
                    }
                    val replyKey = "fish_call_${System.currentTimeMillis()}"
                    _liveInlineError.value = null
                    _isFishCallProcessing.value = false
                    speakInFishCallMode(key = replyKey, text = replyText)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Fast Fish turn failed", e)
                    _liveInlineError.value = e.localizedMessage?.take(120) ?: "Voice turn failed."
                    _isFishCallProcessing.value = false
                    delay(400L)
                    startFishAutoListen()
                } finally {
                    _isFishCallProcessing.value = false
                }
            }
        }.onFailure {
            scope.launch {
                delay(250L)
                startFishAutoListen()
            }
        }
    }

    private suspend fun replyWithGeminiAndFishVoice(userText: String, appendUserLine: Boolean) {
        if (_liveState.value != LiveConnectionState.LIVE || !_useFishAudioCall.value) return
        _isFishCallProcessing.value = true
        try {
            if (appendUserLine) {
                _liveLines.update { it + LiveTranscriptLine(UUID.randomUUID().toString(), true, userText, isFinal = true) }
            }
            val history = _liveLines.value.dropLast(1).filterNot { it.isSystemNote }.map {
                content(if (it.fromUser) "user" else "model") { text(it.text) }
            }
            val reply = aiService.sendTutorChatTurn(
                history = history,
                userMessage = userText,
                scenario = _liveScenario.value,
                level = levelProvider(),
                conciseVoiceReply = true,
                styleMode = prefsProvider().tutorStyleMode
            )
            if (_liveState.value != LiveConnectionState.LIVE || !_useFishAudioCall.value) return
            // Show live reply text immediately before Fish.audio finishes downloading TTS audio.
            val replyLine = LiveTranscriptLine(UUID.randomUUID().toString(), false, reply.reply, isFinal = true)
            _liveLines.update { it + replyLine }
            _liveInlineError.value = null
            _isFishCallProcessing.value = false
            speakInFishCallMode(key = "fish_call_${replyLine.id}", text = reply.reply)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _liveInlineError.value = e.localizedMessage?.take(120) ?: "Gemini reply failed."
        } finally {
            _isFishCallProcessing.value = false
        }
    }

    fun toggleFishCallSpeak() {
        if (_isFishCallProcessing.value) return
        if (_isFishCallRecording.value) {
            submitCurrentFishRecording()
        } else {
            speechController.stop()
            startFishAutoListen()
        }
    }

    private fun cancelFishLoops() {
        bargeInDetector.stop()
        fishListenStartJob?.cancel()
        fishListenStartJob = null
        fishStartJob?.cancel()
        fishStartJob = null
        fishVadJob?.cancel()
        fishVadJob = null
        fishCallJob?.cancel()
        fishCallJob = null
        _isFishCallProcessing.value = false
        if (_isFishCallRecording.value) {
            _isFishCallRecording.value = false
            voiceRecorder.stopAndDiscard()
        }
    }

    fun shareCameraFrameInLiveCall(bitmap: Bitmap) {
        scope.launch {
            try {
                val stream = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, 78, stream)
                val jpeg = stream.toByteArray()
                latestCameraFrameBytes = jpeg
                latestCameraFrameAtMs = System.currentTimeMillis()
                val session = liveSession
                if (session != null && _liveState.value == LiveConnectionState.LIVE && !_useFishAudioCall.value) {
                    session.sendVideoRealtime(InlineData(jpeg, "image/jpeg"))
                    session.send("Look at what I just showed you on my camera and talk about it naturally in 1-2 short sentences.")
                    _liveLines.update { it + LiveTranscriptLine(UUID.randomUUID().toString(), true, "Shared camera view", isFinal = true) }
                } else {
                    _liveLines.update { it + LiveTranscriptLine(UUID.randomUUID().toString(), true, "Shared camera view", isFinal = true) }
                    val analysis = aiService.analyzePhotoForEnglish(bitmap, levelProvider())
                    val responseText = "${analysis.description} ${analysis.conversationQuestion}".trim()
                    _liveLines.update { it + LiveTranscriptLine(UUID.randomUUID().toString(), false, responseText, isFinal = true) }
                    if (_useFishAudioCall.value && _liveState.value == LiveConnectionState.LIVE) {
                        speakInFishCallMode("live_cam_${System.currentTimeMillis()}", responseText)
                    } else {
                        speechController.toggleSpeakText("live_cam_${System.currentTimeMillis()}", responseText, expressive = false)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emitEvent(e.localizedMessage ?: "Could not share camera view.")
            }
        }
    }

    fun sendLiveTextNote(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty()) return
        _liveInlineError.value = null
        if (_useFishAudioCall.value && _liveState.value == LiveConnectionState.LIVE) {
            cancelFishLoops()
            speechController.stop()
            fishCallJob = scope.launch {
                replyWithGeminiAndFishVoice(text, appendUserLine = true)
            }
            return
        }

        val activeSession = liveSession
        if (activeSession != null && _liveState.value == LiveConnectionState.LIVE && !_useFishAudioCall.value) {
            _liveLines.update { it + LiveTranscriptLine(UUID.randomUUID().toString(), true, text, isFinal = true) }
            liveNoteJob?.cancel()
            liveNoteJob = scope.launch {
                _isLiveNoteReplying.value = true
                try {
                    activeSession.send(text)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _liveInlineError.value = e.localizedMessage?.take(120) ?: "Could not send message to live tutor."
                } finally {
                    _isLiveNoteReplying.value = false
                }
            }
            return
        }

        _liveLines.update { it + LiveTranscriptLine(UUID.randomUUID().toString(), true, text, isFinal = true) }
        liveNoteJob?.cancel()
        liveNoteJob = scope.launch {
            _isLiveNoteReplying.value = true
            try {
                val history = _liveLines.value.dropLast(1).filterNot { it.isSystemNote }.map {
                    content(if (it.fromUser) "user" else "model") { text(it.text) }
                }
                val reply = aiService.sendTutorChatTurn(
                    history = history,
                    userMessage = text,
                    scenario = _liveScenario.value,
                    level = levelProvider(),
                    styleMode = prefsProvider().tutorStyleMode
                )
                _liveLines.update { it + LiveTranscriptLine(UUID.randomUUID().toString(), false, reply.reply, isFinal = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _liveInlineError.value = e.localizedMessage?.take(120) ?: "Could not get tutor reply."
            } finally {
                _isLiveNoteReplying.value = false
            }
        }
    }

    fun translateLiveLine(line: LiveTranscriptLine) {
        if (!line.punjabiTranslation.isNullOrBlank()) {
            _liveLines.update { list -> list.map { if (it.id == line.id) it.copy(punjabiTranslation = null) else it } }
            return
        }
        scope.launch {
            try {
                val punjabi = aiService.translateToPunjabi(line.text, targetLanguage = prefsProvider().translationLanguage)
                _liveLines.update { list -> list.map { if (it.id == line.id) it.copy(punjabiTranslation = punjabi) else it } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emitEvent(e.localizedMessage ?: "Translation failed.")
            }
        }
    }

    fun toggleTranslateLiveFullChat() {
        if (_liveFullPunjabi.value != null) {
            _liveFullPunjabi.value = null
            return
        }
        val text = _liveLines.value.filterNot { it.isSystemNote }
            .joinToString("\n") { (if (it.fromUser) "You: " else "Tutor: ") + it.text }
        if (text.isBlank()) return
        scope.launch {
            _isTranslatingLive.value = true
            try {
                _liveFullPunjabi.value = aiService.translateToPunjabi(text, targetLanguage = prefsProvider().translationLanguage)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _liveInlineError.value = e.localizedMessage?.take(120) ?: "Translation failed."
            } finally {
                _isTranslatingLive.value = false
            }
        }
    }

    fun endLiveVoiceCall(saveSummary: Boolean = true) {
        val elapsed = _liveSeconds.value
        val scenarioTitle = _liveScenario.value.title
        val linesSnapshot = _liveLines.value.filterNot { it.isSystemNote }
        val engineLabel = if (_useFishAudioCall.value) "Fish.audio" else "Built-in Live"
        val transcriptText = linesSnapshot.joinToString("\n") { (if (it.fromUser) "You: " else "Tutor: ") + it.text }.take(3900)

        liveSessionGeneration.incrementAndGet()
        cancelFishLoops()
        clearLiveCameraFrame()
        latestScreenFrameBytes = null
        liveNoteJob?.cancel()
        liveNoteJob = null
        _isLiveNoteReplying.value = false
        _liveInlineError.value = null
        speechController.stop()
        speechController.setCallAudioRouting(false)
        ScreenShareService.onFrameCaptured = null
        ScreenShareService.onOverlayStopRequested = null

        closeLiveSessionOnly()
        proximityManager.stop()
        callAudioRouter.stopCallRouting()
        _liveState.value = LiveConnectionState.IDLE
        _liveActivityStatus.value = ""
        _liveSeconds.value = 0

        if (linesSnapshot.isNotEmpty()) {
            friendMemoryStore?.recordTutorQuestionsFromMessages(linesSnapshot.map { it.fromUser to it.text })
            if (friendMemoryStore != null && linesSnapshot.any { it.fromUser && it.text.length >= 4 }) {
                val memoryTranscript = transcriptText
                scope.launch {
                    runCatching {
                        val (facts, questions) = aiService.extractFriendMemory(
                            transcript = memoryTranscript,
                            existingFacts = friendMemoryStore.snapshot.value.facts
                        )
                        friendMemoryStore.mergeMemory(facts, questions)
                    }.onFailure { err ->
                        if (err is CancellationException) throw err
                        Log.w(TAG, "Background call memory extraction skipped", err)
                    }
                }
            }
            callHistoryStore.saveCall(
                scenarioTitle = scenarioTitle,
                voiceEngineLabel = engineLabel,
                durationSeconds = elapsed,
                messages = linesSnapshot.map {
                    CallHistoryMessage(it.fromUser, it.text, it.punjabiTranslation)
                }
            )
            emitEvent("Call saved to Call Chat History on your phone.")
        }

        if (saveSummary && (elapsed >= 5 || linesSnapshot.isNotEmpty())) {
            scope.launch {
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

    private suspend fun closeLiveSessionAndAwait(keepTimer: Boolean) {
        if (!keepTimer) {
            liveTimerJob?.cancel()
            liveTimerJob = null
        }
        liveConnectJob?.cancel()
        liveConnectJob = null
        val session = liveSession
        liveSession = null
        if (session != null) {
            withTimeoutOrNull(LIVE_CLOSE_TIMEOUT_MS) {
                runCatching { session.stopAudioConversation() }
                runCatching { session.close() }
            }
        }
    }

    fun closeLiveSessionOnly(keepTimer: Boolean = false) {
        bargeInDetector.stop()
        if (!keepTimer) {
            liveTimerJob?.cancel()
            liveTimerJob = null
        }
        liveConnectJob?.cancel()
        liveConnectJob = null
        val session = liveSession
        liveSession = null
        if (session != null) {
            scope.launch {
                withTimeoutOrNull(LIVE_CLOSE_TIMEOUT_MS) {
                    runCatching { session.stopAudioConversation() }
                    runCatching { session.close() }
                }
            }
        }
    }
}
