package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.audio.AudioRouteMode
import com.example.audio.AudioRouteStatus
import com.example.data.LiveTranscriptLine
import com.example.data.TutorScenario
import com.example.data.TutorStyleMode
import com.example.ui.LiveConnectionState
import com.example.ui.components.VoicePickerSheet
import com.example.ui.screens.live.LiveCallControls
import com.example.ui.screens.live.LiveCallHeader
import com.example.ui.screens.live.LiveCameraPreview
import com.example.ui.screens.live.LiveCaptionsPanel

/**
 * Real-time Live Voice Call screen supporting:
 * - Built-in Gemini Live audio (gemini-4-live) OR Fish.audio voice (Gemini replies + Fish TTS)
 * - Identical clean 4-button dock: Audio Output Picker · Camera · Screen · Voice
 * - Real-time CameraX feed working in BOTH Built-in Live AND Fish.audio modes
 * - Pure-black proximity shield whenever held near the ear during an active call
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveVoiceScreen(
    liveState: LiveConnectionState,
    liveError: String?,
    liveActivityStatus: String = "",
    elapsedSeconds: Int,
    selectedScenario: TutorScenario,
    preferredVoice: String,
    audioRouteStatus: AudioRouteStatus,
    isNearEar: Boolean,
    isSensorArmed: Boolean,
    shouldBlackoutScreen: Boolean,
    useFishAudioCall: Boolean,
    fishAudioAvailable: Boolean,
    isScreenSharing: Boolean,
    isFishCallRecording: Boolean,
    isFishCallProcessing: Boolean,
    liveLines: List<LiveTranscriptLine>,
    liveFullPunjabi: String?,
    isTranslatingLive: Boolean,
    preferredLanguage: String = "Punjabi",
    isLiveNoteReplying: Boolean = false,
    liveInlineError: String? = null,
    playingTtsKey: String?,
    loadingTtsKey: String?,
    onSelectScenario: (TutorScenario) -> Unit,
    styleMode: TutorStyleMode = TutorStyleMode.FRIEND,
    onSelectStyleMode: (TutorStyleMode) -> Unit = {},
    onSelectVoice: (String) -> Unit,
    onSelectVoiceEngine: (Boolean) -> Unit,
    onPreviewVoice: (String) -> Unit,
    onSelectAudioRoute: (AudioRouteMode) -> Unit,
    onToggleFishCallSpeak: () -> Unit,
    onShareCameraBitmap: (Bitmap) -> Unit,
    onSendLiveCameraFrame: (ByteArray) -> Unit,
    onClearLiveCameraFrame: () -> Unit = {},
    onStartScreenCast: (Int, Intent) -> Unit,
    onStopScreenCast: () -> Unit,
    onOpenCallHistory: () -> Unit,
    onRefreshAudioDevices: () -> Unit,
    onSendLiveNote: (String) -> Unit,
    onTranslateLine: (LiveTranscriptLine) -> Unit,
    onWordTap: (word: String, contextSentence: String) -> Unit = { _, _ -> },
    onSaveLine: (LiveTranscriptLine) -> Unit = {},
    onToggleTranslateAll: () -> Unit,
    onStartCall: () -> Unit,
    onEndCall: () -> Unit,
    onBackHome: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? Activity

    BackHandler {
        if (isScreenSharing) {
            activity?.moveTaskToBack(true)
            return@BackHandler
        }
        if (liveState == LiveConnectionState.LIVE || liveState == LiveConnectionState.CONNECTING) {
            onEndCall()
        }
        onBackHome()
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) { onRefreshAudioDevices() }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshAudioDevices()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var showVoicePicker by remember { mutableStateOf(false) }
    var showAudioPicker by remember { mutableStateOf(false) }
    var isCameraSharing by remember { mutableStateOf(false) }
    var useFrontCamera by remember { mutableStateOf(false) }

    LaunchedEffect(isScreenSharing) {
        if (isScreenSharing) {
            isCameraSharing = false
            onClearLiveCameraFrame()
        }
    }
    LaunchedEffect(liveState) {
        if (liveState == LiveConnectionState.IDLE || liveState == LiveConnectionState.ERROR) {
            isCameraSharing = false
            onClearLiveCameraFrame()
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onStartCall()
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) isCameraSharing = true
    }

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            onStartScreenCast(result.resultCode, data)
        }
    }

    val overlayPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjectionLauncher.launch(mgr.createScreenCaptureIntent())
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
            overlayPermissionLauncher.launch(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
            )
        } else {
            val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            mediaProjectionLauncher.launch(mgr.createScreenCaptureIntent())
        }
    }

    val isActive = liveState == LiveConnectionState.LIVE
    val isInCall = isActive || liveState == LiveConnectionState.CONNECTING
    val showNearEarBlackout = isInCall && shouldBlackoutScreen

    Box(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .background(Color.Black)
    ) {
        if (isCameraSharing && !isScreenSharing) {
            LiveCameraPreview(
                useFrontCamera = useFrontCamera,
                onFrameCaptured = onSendLiveCameraFrame,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Image(
                painter = painterResource(id = R.drawable.img_voice_studio),
                contentDescription = "Live call background wallpaper",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(if (isActive) 0.94f else 0.82f)
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = if (isCameraSharing) 0.45f else 0.40f),
                            Color.Transparent,
                            Color.Black.copy(alpha = if (isCameraSharing) 0.60f else 0.50f)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LiveCallHeader(
                liveState = liveState,
                liveActivityStatus = liveActivityStatus,
                elapsedSeconds = elapsedSeconds,
                selectedScenario = selectedScenario,
                styleMode = styleMode,
                onSelectStyleMode = onSelectStyleMode,
                onOpenCallHistory = onOpenCallHistory,
                onBack = {
                    if (isScreenSharing) {
                        activity?.moveTaskToBack(true)
                        return@LiveCallHeader
                    }
                    if (liveState == LiveConnectionState.LIVE || liveState == LiveConnectionState.CONNECTING) {
                        onEndCall()
                    }
                    onBackHome()
                },
                onSelectScenario = onSelectScenario
            )

            if (liveState == LiveConnectionState.ERROR && !liveError.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.92f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = liveError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            LiveCaptionsPanel(
                liveLines = liveLines,
                liveFullPunjabi = liveFullPunjabi,
                isTranslatingLive = isTranslatingLive,
                preferredLanguage = preferredLanguage,
                isReplying = isLiveNoteReplying || isFishCallProcessing,
                inlineError = liveInlineError,
                onTranslateLine = onTranslateLine,
                onWordTap = onWordTap,
                onSaveLine = onSaveLine,
                onToggleTranslateAll = onToggleTranslateAll,
                onSendLiveNote = onSendLiveNote,
                isCameraSharing = isCameraSharing,
                onFlipCamera = { useFrontCamera = !useFrontCamera },
                modifier = Modifier.weight(1f)
            )

            LiveCallControls(
                liveState = liveState,
                audioRouteStatus = audioRouteStatus,
                preferredVoice = preferredVoice,
                useFishAudioCall = useFishAudioCall,
                isScreenSharing = isScreenSharing,
                isCameraSharing = isCameraSharing,
                onOpenAudioOutputPicker = {
                    onRefreshAudioDevices()
                    showAudioPicker = true
                },
                onToggleLiveCamera = {
                    if (isCameraSharing) {
                        isCameraSharing = false
                        onClearLiveCameraFrame()
                    } else {
                        if (isScreenSharing) onStopScreenCast()
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.CAMERA
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted) isCameraSharing = true
                        else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    }
                },
                onToggleScreenShare = {
                    if (isScreenSharing) {
                        onStopScreenCast()
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
                        overlayPermissionLauncher.launch(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                        )
                    } else {
                        val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                        mediaProjectionLauncher.launch(mgr.createScreenCaptureIntent())
                    }
                },
                onOpenVoicePicker = { showVoicePicker = true },
                onStartCall = {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (granted) onStartCall()
                    else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                },
                onEndCall = {
                    isCameraSharing = false
                    onClearLiveCameraFrame()
                    onEndCall()
                }
            )
        }

        if (showNearEarBlackout) {
            val blockTouches = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable(interactionSource = blockTouches, indication = null) {}
            )
        }
    }

    if (showAudioPicker) {
        ModalBottomSheet(onDismissRequest = { showAudioPicker = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Audio Output",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                AudioRouteOptionRow(
                    icon = Icons.Rounded.Hearing,
                    title = "Ear Mode",
                    subtitle = "Top phone earpiece",
                    selected = !audioRouteStatus.isSpeakerOn &&
                        !(audioRouteStatus.headphonesConnected && audioRouteStatus.selectedMode != AudioRouteMode.EARPIECE),
                    testTag = "audio_option_earpiece",
                    onClick = {
                        onSelectAudioRoute(AudioRouteMode.EARPIECE)
                        showAudioPicker = false
                    }
                )
                AudioRouteOptionRow(
                    icon = Icons.AutoMirrored.Rounded.VolumeUp,
                    title = "Speaker",
                    subtitle = "Phone loudspeaker",
                    selected = audioRouteStatus.isSpeakerOn,
                    testTag = "audio_option_speaker",
                    onClick = {
                        onSelectAudioRoute(AudioRouteMode.SPEAKER)
                        showAudioPicker = false
                    }
                )
                if (audioRouteStatus.headphonesConnected) {
                    AudioRouteOptionRow(
                        icon = Icons.Rounded.Headphones,
                        title = "Headphones",
                        subtitle = audioRouteStatus.headphoneName ?: "Connected headset",
                        selected = !audioRouteStatus.isSpeakerOn && audioRouteStatus.selectedMode != AudioRouteMode.EARPIECE,
                        testTag = "audio_option_headphones",
                        onClick = {
                            onSelectAudioRoute(AudioRouteMode.HEADPHONES)
                            showAudioPicker = false
                        }
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showVoicePicker) {
        VoicePickerSheet(
            selectedVoice = preferredVoice,
            useFishAudioCall = useFishAudioCall,
            fishAudioAvailable = fishAudioAvailable,
            showEngineSwitch = true,
            playingTtsKey = playingTtsKey,
            loadingTtsKey = loadingTtsKey,
            onSelectVoiceEngine = onSelectVoiceEngine,
            onSelectVoice = onSelectVoice,
            onPreviewVoice = onPreviewVoice,
            onDismiss = { showVoicePicker = false }
        )
    }
}

@Composable
private fun AudioRouteOptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
