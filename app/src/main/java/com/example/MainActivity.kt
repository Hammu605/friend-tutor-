package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MicNone
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.RecordVoiceOver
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.appcheck.configureAppCheck
import com.example.audio.TtsAudioPlayer
import com.example.audio.VoiceClipRecorder
import com.example.auth.authStateFlow
import com.example.auth.signOut
import com.example.data.AppDestination
import com.example.data.GeminiTutorService
import com.example.data.TutorRepository
import com.example.data.UiState
import com.example.ui.TutorViewModel
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LiveVoiceScreen
import com.example.ui.screens.PhotoLearnScreen
import com.example.ui.screens.ProfileSettingsSheet
import com.example.ui.screens.TranscribeScreen
import com.example.ui.screens.VocabScreen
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

private val NAV_TABS = listOf(
    NavTab(AppDestination.HOME, Icons.Rounded.Home, Icons.Outlined.Home),
    NavTab(AppDestination.VOICE, Icons.Rounded.RecordVoiceOver, Icons.Outlined.RecordVoiceOver),
    NavTab(AppDestination.CHAT, Icons.Rounded.ChatBubble, Icons.Outlined.ChatBubbleOutline),
    NavTab(AppDestination.PHOTO, Icons.Rounded.PhotoCamera, Icons.Outlined.PhotoCamera),
    NavTab(AppDestination.SPEAK, Icons.Rounded.Mic, Icons.Outlined.MicNone),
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
                TutorViewModel(
                    repository = TutorRepository(db),
                    aiService = GeminiTutorService(),
                    ttsPlayer = TtsAudioPlayer(app.applicationContext),
                    voiceRecorder = VoiceClipRecorder(app.applicationContext),
                    currentUserId = currentUserId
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
    var showSettingsSheet by remember { mutableStateOf(false) }

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val vocabState by viewModel.vocabState.collectAsStateWithLifecycle()
    val sessionsState by viewModel.sessionsState.collectAsStateWithLifecycle()
    val playingTtsKey by viewModel.playingTtsKey.collectAsStateWithLifecycle()
    val loadingTtsKey by viewModel.loadingTtsKey.collectAsStateWithLifecycle()

    val selectedScenario by viewModel.selectedScenario.collectAsStateWithLifecycle()
    val chatMessages by viewModel.chatMessages.collectAsStateWithLifecycle()
    val isChatSending by viewModel.isChatSending.collectAsStateWithLifecycle()
    val chatError by viewModel.chatError.collectAsStateWithLifecycle()
    val isChatMicRecording by viewModel.isChatMicRecording.collectAsStateWithLifecycle()
    val isChatTranscribing by viewModel.isChatTranscribing.collectAsStateWithLifecycle()

    val liveState by viewModel.liveState.collectAsStateWithLifecycle()
    val liveError by viewModel.liveError.collectAsStateWithLifecycle()
    val liveSeconds by viewModel.liveSeconds.collectAsStateWithLifecycle()
    val liveScenario by viewModel.liveScenario.collectAsStateWithLifecycle()

    val selectedPhotoBitmap by viewModel.selectedPhotoBitmap.collectAsStateWithLifecycle()
    val photoAnalysisState by viewModel.photoAnalysisState.collectAsStateWithLifecycle()

    val selectedPrompt by viewModel.selectedPrompt.collectAsStateWithLifecycle()
    val isRecordingClip by viewModel.isRecordingClip.collectAsStateWithLifecycle()
    val recordingSeconds by viewModel.recordingSeconds.collectAsStateWithLifecycle()
    val recordingAmplitude by viewModel.recordingAmplitude.collectAsStateWithLifecycle()
    val coachingState by viewModel.coachingState.collectAsStateWithLifecycle()

    val profile = (profileState as? UiState.Success)?.data
    val vocabCount = (vocabState as? UiState.Success)?.data?.size ?: 0

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 3.dp
                    ) {
                        NAV_TABS.forEach { tab ->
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
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        NAV_TABS.forEach { tab ->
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
                        playingTtsKey = playingTtsKey,
                        loadingTtsKey = loadingTtsKey,
                        onNavigate = { currentDestination = it },
                        onPlayText = { k, t -> viewModel.toggleSpeakText(k, t, expressive = true) },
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
                        onOpenSettings = { showSettingsSheet = true },
                        onDeleteSession = { viewModel.deleteSession(it) }
                    )

                    AppDestination.VOICE -> LiveVoiceScreen(
                        liveState = liveState,
                        liveError = liveError,
                        elapsedSeconds = liveSeconds,
                        selectedScenario = liveScenario,
                        preferredVoice = profile?.preferredVoice ?: "Kore",
                        level = profile?.level ?: "B1",
                        onSelectScenario = { viewModel.selectLiveScenario(it) },
                        onSelectVoice = { v ->
                            viewModel.updatePreferences(
                                level = profile?.level ?: "B1",
                                dailyGoalMinutes = profile?.dailyGoalMinutes?.toInt() ?: 15,
                                preferredVoice = v
                            )
                        },
                        onStartCall = { viewModel.startLiveVoiceCall() },
                        onEndCall = { viewModel.endLiveVoiceCall(saveSummary = true) },
                        onBackHome = goHome
                    )

                    AppDestination.CHAT -> ChatScreen(
                        selectedScenario = selectedScenario,
                        messages = chatMessages,
                        isSending = isChatSending,
                        errorText = chatError,
                        isMicRecording = isChatMicRecording,
                        isTranscribing = isChatTranscribing,
                        playingTtsKey = playingTtsKey,
                        loadingTtsKey = loadingTtsKey,
                        onSelectScenario = { viewModel.selectScenario(it) },
                        onSendMessage = { viewModel.sendChatMessage(it) },
                        onSaveSession = { viewModel.saveCurrentChatSession() },
                        onToggleMic = { cb -> viewModel.toggleChatMicRecording(cb) },
                        onPlayTts = { k, t -> viewModel.toggleSpeakText(k, t, expressive = true) },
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
                        playingTtsKey = playingTtsKey,
                        loadingTtsKey = loadingTtsKey,
                        onSelectPrompt = { viewModel.selectSpeakingPrompt(it) },
                        onToggleRecord = { viewModel.toggleSpeakStudioRecording() },
                        onPlayTts = { k, t -> viewModel.toggleSpeakText(k, t, expressive = true) },
                        onBackHome = goHome
                    )

                    AppDestination.VOCAB -> VocabScreen(
                        vocabState = vocabState,
                        playingTtsKey = playingTtsKey,
                        loadingTtsKey = loadingTtsKey,
                        onPlayTts = { k, t -> viewModel.toggleSpeakText(k, t, expressive = false) },
                        onToggleStatus = { viewModel.toggleVocabStatus(it) },
                        onDeleteCard = { viewModel.deleteVocabCard(it) },
                        onAddWord = { w, ph, pos, def, ex ->
                            viewModel.saveVocabCard(w, ph, pos, def, ex, source = "manual")
                        },
                        onBackHome = goHome
                    )
                }
            }
        }
    }

    if (showSettingsSheet) {
        ProfileSettingsSheet(
            profile = profile,
            onDismiss = { showSettingsSheet = false },
            onSave = { level, goal, voice ->
                viewModel.updatePreferences(level, goal, voice)
            },
            onSignOut = {
                viewModel.stopSpeech()
                viewModel.endLiveVoiceCall(saveSummary = false)
                signOut(credentialManager = credentialManager, scope = scope)
            }
        )
    }
}
