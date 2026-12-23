package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MicNone
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.SpatialAudioOff
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.SpatialAudioOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.appcheck.configureAppCheck
import com.example.audio.CallAudioRouter
import com.example.audio.CallProximityManager
import com.example.audio.DeviceTtsFallback
import com.example.audio.SpeakerProfileStore
import com.example.audio.TtsAudioPlayer
import com.example.audio.VoiceClipRecorder
import com.example.auth.authStateFlow
import com.example.auth.signOut
import com.example.data.AiApiPoolStore
import com.example.data.AppDestination
import com.example.data.CallHistoryStore
import com.example.data.FriendMemoryStore
import com.example.data.GeminiTutorService
import com.example.data.Humanizer
import com.example.data.TutorRepository
import com.example.data.UiState
import com.example.data.UserSettingsStore
import com.example.ui.TutorViewModel
import com.example.ui.components.NewSpeakerNameDialog
import com.example.ui.components.WordDetailSheet
import com.example.ui.screens.AiKeysScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CallHistoryScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.DictationScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LevelCheckScreen
import com.example.ui.screens.LiveVoiceScreen
import com.example.ui.screens.PhotoLearnScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SongsScreen
import com.example.ui.screens.SpeakerVoicesScreen
import com.example.ui.screens.TranscribeScreen
import com.example.ui.screens.VocabScreen
import com.example.ui.screens.VoiceAudioSettingsScreen
import com.example.ui.theme.LinguaSparkTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI, ViewModels, or Firebase ops
        configureAppCheck(this, intent)

        // STEP 2: Enable edge-to-edge display and mount Compose UI
        enableEdgeToEdge()
        setContent {
            LinguaSparkTheme {
                AppContent()
            }
        }
    }
}

@Composable
private fun AppContent() {
    val auth = Firebase.auth
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            AuthenticatedTutorApp(currentUserId = user.uid)
        }
    }
}

private data class NavTab(
    val destination: AppDestination,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val BOTTOM_NAV_TABS = listOf(
    NavTab(AppDestination.HOME, Icons.Rounded.Home, Icons.Outlined.Home),
    NavTab(AppDestination.VOICE, Icons.Rounded.RecordVoiceOver, Icons.Outlined.RecordVoiceOver),
    NavTab(AppDestination.CHAT, Icons.Rounded.ChatBubble, Icons.Outlined.ChatBubbleOutline),
    NavTab(AppDestination.DICTATE, Icons.Rounded.EditNote, Icons.Outlined.EditNote),
    NavTab(AppDestination.VOCAB, Icons.Rounded.Book, Icons.Outlined.Book)
)

private val RAIL_NAV_TABS = listOf(
    NavTab(AppDestination.HOME, Icons.Rounded.Home, Icons.Outlined.Home),
    NavTab(AppDestination.VOICE, Icons.Rounded.RecordVoiceOver, Icons.Outlined.RecordVoiceOver),
    NavTab(AppDestination.CHAT, Icons.Rounded.ChatBubble, Icons.Outlined.ChatBubbleOutline),
    NavTab(AppDestination.DICTATE, Icons.Rounded.EditNote, Icons.Outlined.EditNote),
    NavTab(AppDestination.PHOTO, Icons.Rounded.PhotoCamera, Icons.Outlined.PhotoCamera),
    NavTab(AppDestination.SPEAK, Icons.Rounded.Mic, Icons.Outlined.MicNone),
    NavTab(AppDestination.SPEAKERS, Icons.Rounded.SpatialAudioOff, Icons.Outlined.SpatialAudioOff),
    NavTab(AppDestination.SONGS, Icons.Rounded.MusicNote, Icons.Outlined.MusicNote),
    NavTab(AppDestination.VOCAB, Icons.Rounded.Book, Icons.Outlined.Book)
)

@Composable
private fun AuthenticatedTutorApp(currentUserId: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    val viewModel: TutorViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val callAudioRouter = CallAudioRouter(app.applicationContext)
                val proximityManager = CallProximityManager(app.applicationContext) { nearEar ->
                    callAudioRouter.onProximityChanged(nearEar)
                }
                val apiPoolStore = AiApiPoolStore(app.applicationContext)
                val friendMemoryStore = FriendMemoryStore(app.applicationContext)
                Humanizer.loadStylePack(app.applicationContext)
                TutorViewModel(
                    repository = TutorRepository(db),
                    aiService = GeminiTutorService(
                        apiPoolStore = apiPoolStore,
                        friendMemoryStore = friendMemoryStore
                    ),
                    ttsPlayer = TtsAudioPlayer(app.applicationContext),
                    voiceRecorder = VoiceClipRecorder(app.applicationContext),
                    callAudioRouter = callAudioRouter,
                    proximityManager = proximityManager,
                    speakerStore = SpeakerProfileStore(app.applicationContext),
                    settingsStore = UserSettingsStore(app.applicationContext),
                    currentUserId = currentUserId,
                    deviceTtsFallback = DeviceTtsFallback(app.applicationContext),
                    callHistoryStore = CallHistoryStore(app.applicationContext),
                    apiPoolStore = apiPoolStore,
                    friendMemoryStore = friendMemoryStore
                )
            }
        }
    )

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    var currentDestination by remember { mutableStateOf(AppDestination.HOME) }
    var previousDestination by remember { mutableStateOf(AppDestination.HOME) }

    fun navigateTo(dest: AppDestination) {
        if (dest != currentDestination) {
            previousDestination = currentDestination
            currentDestination = dest
        }
    }

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val vocabState by viewModel.vocabState.collectAsStateWithLifecycle()
    val sessionsState by viewModel.sessionsState.collectAsStateWithLifecycle()
    val playingTtsKey by viewModel.playingTtsKey.collectAsStateWithLifecycle()
    val loadingTtsKey by viewModel.loadingTtsKey.collectAsStateWithLifecycle()
    val localPrefs by viewModel.localPrefs.collectAsStateWithLifecycle()
    val fishVoices by viewModel.fishVoices.collectAsStateWithLifecycle()
    val isLoadingFishVoices by viewModel.isLoadingFishVoices.collectAsStateWithLifecycle()
    val isTestingFishVoice by viewModel.isTestingFishVoice.collectAsStateWithLifecycle()
    val fishStatusMessage by viewModel.fishStatusMessage.collectAsStateWithLifecycle()
    val audioRouteStatus by viewModel.audioRouteStatus.collectAsStateWithLifecycle()
    val isNearEar by viewModel.isNearEar.collectAsStateWithLifecycle()
    val isSensorArmed by viewModel.isSensorArmed.collectAsStateWithLifecycle()
    val shouldBlackoutScreen by viewModel.shouldBlackoutScreen.collectAsStateWithLifecycle()
    val callHistory by viewModel.callHistory.collectAsStateWithLifecycle()
    val isScreenSharing by viewModel.isScreenSharing.collectAsStateWithLifecycle()
    val aiPoolSnapshot by viewModel.aiPoolSnapshot.collectAsStateWithLifecycle()
    val friendMemorySnapshot by viewModel.friendMemorySnapshot.collectAsStateWithLifecycle()
    val testingAiKeyId by viewModel.testingAiKeyId.collectAsStateWithLifecycle()
    val aiKeyStatusMessage by viewModel.aiKeyStatusMessage.collectAsStateWithLifecycle()
    val loadedAiModels by viewModel.loadedAiModels.collectAsStateWithLifecycle()
    val isLoadingAiModels by viewModel.isLoadingAiModels.collectAsStateWithLifecycle()
    val isTestingAiDraft by viewModel.isTestingAiDraft.collectAsStateWithLifecycle()
    val aiModelsStatus by viewModel.aiModelsStatus.collectAsStateWithLifecycle()
    val savedSpeakerSamples by viewModel.savedSpeakerSamples.collectAsStateWithLifecycle()
    val playingSpeakerSampleId by viewModel.playingSpeakerSampleId.collectAsStateWithLifecycle()
    val wordLookupState by viewModel.wordLookupState.collectAsStateWithLifecycle()
    val wordLookupContext by viewModel.wordLookupContext.collectAsStateWithLifecycle()

    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val isChatSending by viewModel.isChatSending.collectAsStateWithLifecycle()
    val chatError by viewModel.chatError.collectAsStateWithLifecycle()
    val isChatMicRecording by viewModel.isChatMicRecording.collectAsStateWithLifecycle()
    val isChatTranscribing by viewModel.isChatTranscribing.collectAsStateWithLifecycle()
    val translatingChatId by viewModel.translatingChatId.collectAsStateWithLifecycle()
    val fullChatTranslation by viewModel.fullChatTranslation.collectAsStateWithLifecycle()
    val isTranslatingFullChat by viewModel.isTranslatingFullChat.collectAsStateWithLifecycle()

    val liveState by viewModel.liveState.collectAsStateWithLifecycle()
    val liveError by viewModel.liveError.collectAsStateWithLifecycle()
    val liveActivityStatus by viewModel.liveActivityStatus.collectAsStateWithLifecycle()
    val liveSeconds by viewModel.liveSeconds.collectAsStateWithLifecycle()
    val liveScenario by viewModel.liveScenario.collectAsStateWithLifecycle()
    val liveLines by viewModel.liveLines.collectAsStateWithLifecycle()
    val liveFullPunjabi by viewModel.liveFullPunjabi.collectAsStateWithLifecycle()
    val isTranslatingLive by viewModel.isTranslatingLive.collectAsStateWithLifecycle()
    val useFishAudioCall by viewModel.useFishAudioCall.collectAsStateWithLifecycle()
    val isFishCallRecording by viewModel.isFishCallRecording.collectAsStateWithLifecycle()
    val isFishCallProcessing by viewModel.isFishCallProcessing.collectAsStateWithLifecycle()
    val isLiveNoteReplying by viewModel.isLiveNoteReplying.collectAsStateWithLifecycle()
    val liveInlineError by viewModel.liveInlineError.collectAsStateWithLifecycle()

    val selectedPhotoBitmap by viewModel.selectedPhotoBitmap.collectAsStateWithLifecycle()
    val photoAnalysisState by viewModel.photoAnalysisState.collectAsStateWithLifecycle()

    val selectedDictationPassage by viewModel.selectedDictationPassage.collectAsStateWithLifecycle()
    val dictationLineIndex by viewModel.dictationLineIndex.collectAsStateWithLifecycle()
    val dictationBitmap by viewModel.dictationBitmap.collectAsStateWithLifecycle()
    val dictationCheckState by viewModel.dictationCheckState.collectAsStateWithLifecycle()
    val isGeneratingDictation by viewModel.isGeneratingDictation.collectAsStateWithLifecycle()

    val selectedPrompt by viewModel.selectedPrompt.collectAsStateWithLifecycle()
    val isRecordingClip by viewModel.isRecordingClip.collectAsStateWithLifecycle()
    val recordingSeconds by viewModel.recordingSeconds.collectAsStateWithLifecycle()
    val recordingAmplitude by viewModel.recordingAmplitude.collectAsStateWithLifecycle()
    val coachingState by viewModel.coachingState.collectAsStateWithLifecycle()
    val recognizedSpeakerBanner by viewModel.recognizedSpeakerBanner.collectAsStateWithLifecycle()
    val pendingUnknownSpeaker by viewModel.pendingUnknownSpeaker.collectAsStateWithLifecycle()
    val isRecordingSpeakerEnroll by viewModel.isRecordingSpeakerEnroll.collectAsStateWithLifecycle()

    val profile = (profileState as? UiState.Success)?.data
    val vocabCount = (vocabState as? UiState.Success)?.data?.size ?: 0

    val isKeyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val isSubPageFullScreen = currentDestination in setOf(
        AppDestination.SETTINGS,
        AppDestination.VOICE_AUDIO,
        AppDestination.CALL_HISTORY,
        AppDestination.LEVEL_CHECK,
        AppDestination.AI_KEYS
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            // Exclude IME here so active screens apply .imePadding() exactly ONCE (no huge gap!)
            contentWindowInsets = WindowInsets.safeDrawing.exclude(WindowInsets.ime),
            snackbarHost = {
                if (currentDestination != AppDestination.VOICE) {
                    SnackbarHost(snackbarHostState)
                }
            },
            bottomBar = {
                if (!useNavRail && !isKeyboardOpen && !isSubPageFullScreen) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 3.dp
                    ) {
                        BOTTOM_NAV_TABS.forEach { tab ->
                            val selected = currentDestination == tab.destination
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentDestination = tab.destination },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.destination.label
                                    )
                                },
                                label = {
                                    Text(
                                        text = tab.destination.label,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                alwaysShowLabel = true,
                                modifier = Modifier.testTag("nav_${tab.destination.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        RAIL_NAV_TABS.forEach { tab ->
                            val selected = currentDestination == tab.destination
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentDestination = tab.destination },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.destination.label
                                    )
                                },
                                label = { Text(tab.destination.label) },
                                modifier = Modifier.testTag("rail_${tab.destination.name.lowercase()}")
                            )
                        }
                    }
                }

                val goHome = { currentDestination = AppDestination.HOME }

                when (currentDestination) {
                    AppDestination.HOME -> HomeScreen(
                        profileState = profileState,
                        sessionsState = sessionsState,
                        dailyWord = viewModel.dailyWord,
                        vocabCount = vocabCount,
                        savedSpeakersCount = savedSpeakerSamples.size,
                        playingTtsKey = playingTtsKey,
                        loadingTtsKey = loadingTtsKey,
                        onNavigate = { currentDestination = it },
                        onPlayText = { k, t -> viewModel.toggleSpeakText(k, t, expressive = false) },
                        onSaveDailyWord = {
                            val w = viewModel.dailyWord
                            viewModel.saveVocabCard(
                                word = w.word,
                                phonetic = w.phonetic,
                                partOfSpeech = w.partOfSpeech,
                                definition = w.definition,
                                example = w.example,
                                source = "daily"
                            )
                        },
                        onDeleteSession = { viewModel.deleteSession(it) },
                        onOpenSettings = { navigateTo(AppDestination.SETTINGS) }
                    )

                    AppDestination.VOICE -> LiveVoiceScreen(
                        liveState = liveState,
                        liveError = liveError,
                        liveActivityStatus = liveActivityStatus,
                        elapsedSeconds = liveSeconds,
                        selectedScenario = liveScenario,
                        preferredVoice = profile?.preferredVoice ?: "Kore",
                        audioRouteStatus = audioRouteStatus,
                        isNearEar = isNearEar,
                        isSensorArmed = isSensorArmed,
                        shouldBlackoutScreen = shouldBlackoutScreen,
                        useFishAudioCall = useFishAudioCall,
                        fishAudioAvailable = localPrefs.fishAudio.apiKey.isNotBlank(),
                        isScreenSharing = isScreenSharing,
                        isFishCallRecording = isFishCallRecording,
                        isFishCallProcessing = isFishCallProcessing,
                        liveLines = liveLines,
                        liveFullPunjabi = liveFullPunjabi,
                        isTranslatingLive = isTranslatingLive,
                        preferredLanguage = localPrefs.preferredLanguage,
                        isLiveNoteReplying = isLiveNoteReplying,
                        liveInlineError = liveInlineError,
                        playingTtsKey = playingTtsKey,
                        loadingTtsKey = loadingTtsKey,
                        onSelectScenario = { viewModel.selectLiveScenario(it) },
                        styleMode = localPrefs.tutorStyleMode,
                        onSelectStyleMode = { viewModel.setTutorStyleMode(it) },
                        onSelectVoice = { v ->
                            viewModel.updatePreferences(
                                level = profile?.level ?: "B1",
                                dailyGoalMinutes = profile?.dailyGoalMinutes?.toInt() ?: 15,
                                preferredVoice = v,
                                showToast = false
                            )
                            viewModel.onBuiltInVoiceSelectedInCall(v)
                        },
                        onSelectVoiceEngine = { useFish -> viewModel.setLiveVoiceEngine(useFish) },
                        onPreviewVoice = { viewModel.previewVoice(it) },
                        onSelectAudioRoute = { viewModel.setAudioRouteMode(it) },
                        onToggleFishCallSpeak = { viewModel.toggleFishCallSpeak() },
                        onShareCameraBitmap = { viewModel.shareCameraFrameInLiveCall(it) },
                        onSendLiveCameraFrame = { viewModel.sendLiveVideoFrame(it) },
                        onClearLiveCameraFrame = { viewModel.clearLiveCameraFrame() },
                        onStartScreenCast = { code, data -> viewModel.startScreenCast(context, code, data) },
                        onStopScreenCast = { viewModel.stopScreenCast(context) },
                        onOpenCallHistory = { navigateTo(AppDestination.CALL_HISTORY) },
                        onRefreshAudioDevices = { viewModel.refreshAudioDevices() },
                        onSendLiveNote = { viewModel.sendLiveTextNote(it) },
                        onTranslateLine = { viewModel.translateLiveLine(it) },
                        onWordTap = { word, ctx -> viewModel.lookupWord(word, ctx) },
                        onSaveLine = { line ->
                            viewModel.saveSentenceCard(
                                sentence = line.text,
                                translation = line.punjabiTranslation.orEmpty(),
                                source = "voice"
                            )
                        },
                        onToggleTranslateAll = { viewModel.toggleTranslateLiveFullChat() },
                        onStartCall = { viewModel.startLiveVoiceCall() },
                        onEndCall = {
                            viewModel.stopScreenCast(context)
                            viewModel.endLiveVoiceCall(saveSummary = true)
                        },
                        onBackHome = goHome
                    )

                    AppDestination.CHAT -> ChatScreen(
                        messages = chatMessages,
                        isSending = isChatSending,
                        errorText = chatError,
                        isMicRecording = isChatMicRecording,
                        isTranscribing = isChatTranscribing,
                        autoReadEnabled = localPrefs.autoReadTutorReplies,
                        styleMode = localPrefs.tutorStyleMode,
                        onSelectStyleMode = { viewModel.setTutorStyleMode(it) },
                        showSpeakerButtons = localPrefs.showChatSpeakerButtons,
                        showTranslateButtons = localPrefs.showChatTranslateButtons,
                        preferredLanguage = localPrefs.preferredLanguage,
                        playingTtsKey = playingTtsKey,
                        loadingTtsKey = loadingTtsKey,
                        translatingChatId = translatingChatId,
                        fullChatTranslation = fullChatTranslation,
                        isTranslatingFullChat = isTranslatingFullChat,
                        onSendMessage = { viewModel.sendChatMessage(it) },
                        onToggleAutoRead = { viewModel.setAutoReadTutorReplies(it) },
                        onTranslateMessage = { viewModel.translateChatMessage(it) },
                        onToggleTranslateAll = { viewModel.toggleTranslateFullChat() },
                        onWordTap = { word, ctx -> viewModel.lookupWord(word, ctx) },
                        onSaveSentence = { msg ->
                            viewModel.saveSentenceCard(
                                sentence = msg.text,
                                translation = msg.punjabiTranslation.orEmpty(),
                                source = "chat"
                            )
                        },
                        onToggleMicAndAutoSend = { viewModel.toggleChatMicAndAutoSend() },
                        onCancelMic = { viewModel.cancelChatMicRecording() },
                        onPlayTts = { k, t -> viewModel.toggleSpeakText(k, t, expressive = false) },
                        onOpenSettings = { navigateTo(AppDestination.SETTINGS) },
                        onBackHome = goHome
                    )

                    AppDestination.DICTATE -> DictationScreen(
                        selectedPassage = selectedDictationPassage,
                        lineIndex = dictationLineIndex,
                        playbackSpeed = localPrefs.ttsSpeed,
                        handwritingBitmap = dictationBitmap,
                        checkState = dictationCheckState,
                        isGeneratingPassage = isGeneratingDictation,
                        playingTtsKey = playingTtsKey,
                        loadingTtsKey = loadingTtsKey,
                        onSelectPassage = { viewModel.selectDictationPassage(it) },
                        onSelectSpeed = { viewModel.setTtsSpeed(it) },
                        onStepLine = { viewModel.stepDictationLine(it) },
                        onGeneratePassage = { topic, mode, count ->
                            viewModel.generateFreshDictation(topic, mode, count)
                        },
                        onPlayLine = { k, t ->
                            viewModel.toggleSpeakText(k, t, expressive = false)
                        },
                        onPickPhotoUri = { uri -> viewModel.checkHandwrittenDictationPhoto(context, uri) },
                        onCapturedBitmap = { bmp -> viewModel.checkHandwrittenDictationBitmap(bmp) },
                        onCheckTypedText = { viewModel.checkTypedDictation(it) },
                        onSaveMistakeWord = { word, tip ->
                            viewModel.saveVocabCard(
                                word = word,
                                phonetic = "",
                                partOfSpeech = "spelling",
                                definition = tip.ifBlank { "Practice word from dictation." },
                                example = "",
                                source = "photo"
                            )
                        },
                        onBackHome = goHome
                    )

                    AppDestination.PHOTO -> PhotoLearnScreen(
                        selectedBitmap = selectedPhotoBitmap,
                        analysisState = photoAnalysisState,
                        playingTtsKey = playingTtsKey,
                        loadingTtsKey = loadingTtsKey,
                        onPickPhotoUri = { uri -> viewModel.analyzeSelectedPhoto(context, uri) },
                        onClearPhoto = { viewModel.clearPhotoAnalysis() },
                        onPlayTts = { k, t -> viewModel.toggleSpeakText(k, t, expressive = false) },
                        onSaveVocab = { item ->
                            viewModel.saveVocabCard(
                                word = item.word,
                                phonetic = item.phonetic,
                                partOfSpeech = item.partOfSpeech,
                                definition = item.definition,
                                example = item.example,
                                source = "photo"
                            )
                        },
                        onBackHome = goHome
                    )

                    AppDestination.SPEAK -> TranscribeScreen(
                        selectedPrompt = selectedPrompt,
                        isRecording = isRecordingClip,
                        recordingSeconds = recordingSeconds,
                        amplitude = recordingAmplitude,
                        coachingState = coachingState,
                        recognizedSpeakerBanner = recognizedSpeakerBanner,
                        playingTtsKey = playingTtsKey,
                        loadingTtsKey = loadingTtsKey,
                        onSelectPrompt = { viewModel.selectSpeakingPrompt(it) },
                        onToggleRecord = { viewModel.toggleSpeakStudioRecording() },
                        onPlayTts = { k, t -> viewModel.toggleSpeakText(k, t, expressive = false) },
                        onOpenSpeakerVoices = { currentDestination = AppDestination.SPEAKERS },
                        onBackHome = goHome
                    )

                    AppDestination.SPEAKERS -> SpeakerVoicesScreen(
                        samples = savedSpeakerSamples,
                        isRecordingEnroll = isRecordingSpeakerEnroll,
                        recognizedBanner = recognizedSpeakerBanner,
                        playingSampleId = playingSpeakerSampleId,
                        onToggleRecordEnroll = { viewModel.toggleEnrollSpeakerRecording() },
                        onTogglePlaySample = { viewModel.togglePlaySpeakerSample(it) },
                        onRenameSpeaker = { id, name -> viewModel.renameSpeaker(id, name) },
                        onDeleteSample = { viewModel.deleteSpeakerSample(it) },
                        onBackHome = goHome
                    )

                    AppDestination.SONGS -> SongsScreen(
                        preferredLanguage = localPrefs.preferredLanguage,
                        onTranslateLine = { line -> viewModel.translateSongLine(line) },
                        onAskAiAboutLyrics = { title, lyrics, q ->
                            viewModel.askAboutSongLyrics(title, lyrics, q)
                        },
                        onSaveLyricLine = { lineText, translation ->
                            viewModel.saveSentenceCard(
                                sentence = lineText,
                                translation = translation,
                                source = "manual"
                            )
                        },
                        onWordTap = { word, ctx -> viewModel.lookupWord(word, ctx) },
                        onBackHome = goHome
                    )

                    AppDestination.VOCAB -> VocabScreen(
                        vocabState = vocabState,
                        playingTtsKey = playingTtsKey,
                        loadingTtsKey = loadingTtsKey,
                        onPlayTts = { k, t -> viewModel.toggleSpeakText(k, t, expressive = false) },
                        onToggleStatus = { viewModel.toggleVocabStatus(it) },
                        onDeleteCard = { viewModel.deleteVocabCard(it) },
                        onLoadStarterWords = { viewModel.loadStarterWords() },
                        onAddWord = { w, ph, pos, def, ex ->
                            viewModel.saveVocabCard(w, ph, pos, def, ex, source = "manual")
                        },
                        onOpenSettings = { navigateTo(AppDestination.SETTINGS) },
                        onBackHome = goHome
                    )

                    AppDestination.SETTINGS -> {
                        val remPct = aiPoolSnapshot.totalRemainingPercent
                        val usedPct = aiPoolSnapshot.totalUsedPercent
                        val summary = if (remPct != null && usedPct != null) {
                            "AI API Keys ($remPct% left · $usedPct% used)"
                        } else {
                            "AI API Keys (${aiPoolSnapshot.totalUsedToday} calls · ${aiPoolSnapshot.readySourcesCount}/${aiPoolSnapshot.totalEnabledSources} ready)"
                        }
                        SettingsScreen(
                            profile = profile,
                            localPrefs = localPrefs,
                            aiQuotaSummary = summary,
                            onBack = { currentDestination = if (previousDestination == AppDestination.SETTINGS) AppDestination.HOME else previousDestination },
                        onSave = { level, goal, voice ->
                            viewModel.updatePreferences(level, goal, voice)
                        },
                        onToggleAutoRead = { viewModel.setAutoReadTutorReplies(it) },
                        onToggleChatSpeakerButtons = { viewModel.setShowChatSpeakerButtons(it) },
                        onToggleChatTranslateButtons = { viewModel.setShowChatTranslateButtons(it) },
                        onToggleUseFishAudio = { viewModel.setUseFishAudioGlobal(it) },
                        onSelectTtsSpeed = { viewModel.setTtsSpeed(it) },
                        onSelectAudioRoute = { viewModel.setAudioRouteMode(it) },
                        onSelectStyleMode = { viewModel.setTutorStyleMode(it) },
                        onSelectPreferredLanguage = { viewModel.setPreferredLanguage(it) },
                        onOpenAiKeys = { navigateTo(AppDestination.AI_KEYS) },
                        onOpenVoiceAudio = { navigateTo(AppDestination.VOICE_AUDIO) },
                        onOpenLevelCheck = { navigateTo(AppDestination.LEVEL_CHECK) },
                        onOpenCallHistory = { navigateTo(AppDestination.CALL_HISTORY) },
                        onOpenSpeakerVoices = { navigateTo(AppDestination.SPEAKERS) },
                        friendMemoryCount = friendMemorySnapshot.totalCount,
                        friendMemoryFactsCount = friendMemorySnapshot.facts.size,
                        friendMemoryQuestionsCount = friendMemorySnapshot.recentQuestions.size,
                        onClearFriendMemory = { viewModel.clearFriendMemory() },
                        onSignOut = {
                                viewModel.stopSpeech()
                                viewModel.stopScreenCast(context)
                                viewModel.endLiveVoiceCall(saveSummary = false)
                                signOut(credentialManager = credentialManager, scope = scope)
                            }
                        )
                    }

                    AppDestination.VOICE_AUDIO -> VoiceAudioSettingsScreen(
                        currentConfig = localPrefs.fishAudio,
                        currentSpeed = localPrefs.ttsSpeed,
                        loadedVoices = fishVoices,
                        isLoadingVoices = isLoadingFishVoices,
                        isTestingVoice = isTestingFishVoice,
                        statusMessage = fishStatusMessage,
                        onLoadVoices = { key, lang -> viewModel.loadFishVoices(key, lang) },
                        onTestVoice = { cfg, spd -> viewModel.testFishVoice(cfg, spd) },
                        onSave = { cfg, spd -> viewModel.saveFishAudioConfig(cfg, spd) },
                        onBack = { currentDestination = AppDestination.SETTINGS }
                    )

                    AppDestination.CALL_HISTORY -> CallHistoryScreen(
                        records = callHistory,
                        playingTtsKey = playingTtsKey,
                        onPlayLine = { k, t -> viewModel.toggleSpeakText(k, t, expressive = false) },
                        onDeleteRecord = { viewModel.deleteCallHistory(it) },
                        onDeleteRecords = { viewModel.deleteCallHistoryItems(it) },
                        onDeleteAllRecords = { viewModel.deleteAllCallHistory() },
                        onBack = {
                            currentDestination = if (previousDestination == AppDestination.CALL_HISTORY) AppDestination.VOICE else previousDestination
                        }
                    )

                    AppDestination.LEVEL_CHECK -> LevelCheckScreen(
                        currentLevel = profile?.level ?: "B1",
                        onApplyLevel = { detected ->
                            viewModel.updatePreferences(
                                level = detected,
                                dailyGoalMinutes = profile?.dailyGoalMinutes?.toInt() ?: 15,
                                preferredVoice = profile?.preferredVoice ?: "Kore"
                            )
                        },
                        onBack = {
                            currentDestination = if (previousDestination == AppDestination.LEVEL_CHECK) AppDestination.SETTINGS else previousDestination
                        }
                    )

                    AppDestination.AI_KEYS -> AiKeysScreen(
                        snapshot = aiPoolSnapshot,
                        testingKeyId = testingAiKeyId,
                        testStatusMessage = aiKeyStatusMessage,
                        loadedModels = loadedAiModels,
                        isLoadingModels = isLoadingAiModels,
                        isTestingDraft = isTestingAiDraft,
                        modelsStatus = aiModelsStatus,
                        onLoadModels = { viewModel.loadAiModels(it) },
                        onTestDraft = { viewModel.testAiKeyDraft(it) },
                        onClearModels = { viewModel.clearLoadedAiModels() },
                        onToggleAutoRotate = { viewModel.setAiAutoRotate(it) },
                        onToggleBuiltInEnabled = { viewModel.setBuiltInAiEnabled(it) },
                        onResetBuiltInQuota = { viewModel.resetBuiltInAiQuota() },
                        onAddKey = { viewModel.addOrUpdateAiKey(it) },
                        onDeleteKey = { viewModel.deleteAiKey(it) },
                        onToggleKeyEnabled = { id, en -> viewModel.toggleAiKeyEnabled(id, en) },
                        onMoveKey = { id, up -> viewModel.moveAiKey(id, up) },
                        onResetKeyQuota = { viewModel.resetAiKeyQuota(it) },
                        onTestKey = { viewModel.testAiKey(it) },
                        onCheckOpenRouterCredits = { viewModel.checkOpenRouterCredits(it) },
                        onBack = { currentDestination = AppDestination.SETTINGS }
                    )
                }
            }
        }

        // During Live Call, show snackbars at the top so the red End Call button is ALWAYS unobstructed
        if (currentDestination == AppDestination.VOICE) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing.exclude(WindowInsets.ime))
                    .padding(top = 56.dp, start = 12.dp, end = 12.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                SnackbarHost(snackbarHostState)
            }
        }
    }

    wordLookupState?.let { lookup ->
        WordDetailSheet(
            state = lookup,
            playingTtsKey = playingTtsKey,
            loadingTtsKey = loadingTtsKey,
            preferredLanguage = localPrefs.preferredLanguage,
            contextSentence = wordLookupContext,
            onSelectLanguage = { viewModel.refreshWordLookupForLanguage(it) },
            onPlayTts = { k, t -> viewModel.toggleSpeakText(k, t, expressive = false) },
            onSaveWord = { item ->
                viewModel.saveVocabCard(
                    word = item.word,
                    phonetic = item.phonetic,
                    partOfSpeech = item.partOfSpeech,
                    definition = if (item.translatedMeaning.isNotBlank()) {
                        "${item.englishDefinition} (${item.translatedMeaning})"
                    } else {
                        item.englishDefinition
                    },
                    example = item.example,
                    source = "chat"
                )
            },
            onSaveSentence = { sentence, translation ->
                viewModel.saveSentenceCard(
                    sentence = sentence,
                    translation = translation,
                    source = "manual"
                )
            },
            onDismiss = { viewModel.dismissWordLookup() }
        )
    }

    if (pendingUnknownSpeaker != null) {
        NewSpeakerNameDialog(
            onSave = { name -> viewModel.savePendingSpeakerSample(name) },
            onDismiss = { viewModel.dismissPendingSpeaker() }
        )
    }
}
