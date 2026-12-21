package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.projection.MediaProjectionManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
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
import com.example.ui.LiveConnectionState
import com.example.ui.components.VoicePickerSheet
import com.example.ui.screens.live.LiveCallControls
import com.example.ui.screens.live.LiveCallHeader
import com.example.ui.screens.live.LiveCaptionsPanel

/**
 * Real-time Live Voice Call screen supporting:
 * - Built-in Gemini Live audio (gemini-4-live) OR Fish.audio API Call Mode switch
 * - Camera Share & Screen/Image Share right inside the call
 * - Visible wallpaper with dark glass ONLY behind subtitles
 * - Instant pure-black proximity shield whenever held near the ear during an active call
 */
@Composable
fun LiveVoiceScreen(
    liveState: LiveConnectionState,
    liveError: String?,
    elapsedSeconds: Int,
    selectedScenario: TutorScenario,
    preferredVoice: String,
    audioRouteStatus: AudioRouteStatus,
    isNearEar: Boolean,
    useFishAudioCall: Boolean,
    fishAudioAvailable: Boolean,
    isScreenSharing: Boolean,
    isFishCallRecording: Boolean,
    isFishCallProcessing: Boolean,
    liveLines: List<LiveTranscriptLine>,
    liveFullPunjabi: String?,
    isTranslatingLive: Boolean,
    isLiveNoteSending: Boolean = false,
    liveNoteError: String? = null,
    playingTtsKey: String?,
    loadingTtsKey: String?,
    onSelectScenario: (TutorScenario) -> Unit,
    onSelectVoice: (String) -> Unit,
    onPreviewVoice: (String) -> Unit,
    onSelectAudioRoute: (AudioRouteMode) -> Unit,
    onToggleFishAudioCall: () -> Unit,
    onToggleFishCallSpeak: () -> Unit,
    onShareCameraBitmap: (Bitmap) -> Unit,
    onStartScreenCast: (Int, Intent) -> Unit,
    onStopScreenCast: () -> Unit,
    onOpenCallHistory: () -> Unit,
    onRefreshAudioDevices: () -> Unit,
    onSendLiveNote: (String) -> Unit,
    onTranslateLine: (LiveTranscriptLine) -> Unit,
    onToggleTranslateAll: () -> Unit,
    onStartCall: () -> Unit,
    onEndCall: () -> Unit,
    onBackHome: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler {
        if (liveState == LiveConnectionState.LIVE || liveState == LiveConnectionState.CONNECTING) {
            onEndCall()
        }
        onBackHome()
    }

    LaunchedEffect(Unit) { onRefreshAudioDevices() }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshAudioDevices()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val context = LocalContext.current
    var showVoicePicker by remember { mutableStateOf(false) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onStartCall()
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bmp ->
        if (bmp != null) onShareCameraBitmap(bmp)
    }

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            onStartScreenCast(result.resultCode, data)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjectionLauncher.launch(mgr.createScreenCaptureIntent())
    }

    val isActive = liveState == LiveConnectionState.LIVE
    val showNearEarBlackout = isActive &&
        isNearEar &&
        !audioRouteStatus.headphonesConnected &&
        !audioRouteStatus.isSpeakerOn &&
        audioRouteStatus.selectedMode != AudioRouteMode.SPEAKER

    Box(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .background(Color.Black)
    ) {
        // Wallpaper clearly visible across the screen (dark surface lives only inside LiveCaptionsPanel)
        Image(
            painter = painterResource(id = R.drawable.img_voice_studio),
            contentDescription = "Live call background wallpaper",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .alpha(if (isActive) 0.94f else 0.82f)
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.40f),
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.50f)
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
                elapsedSeconds = elapsedSeconds,
                selectedScenario = selectedScenario,
                audioRouteStatus = audioRouteStatus,
                useFishAudioCall = useFishAudioCall,
                fishAudioAvailable = fishAudioAvailable,
                onToggleFishAudioCall = onToggleFishAudioCall,
                onOpenCallHistory = onOpenCallHistory,
                onBack = {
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
                isSendingNote = isLiveNoteSending,
                noteError = liveNoteError,
                onTranslateLine = onTranslateLine,
                onToggleTranslateAll = onToggleTranslateAll,
                onSendLiveNote = onSendLiveNote,
                modifier = Modifier.weight(1f)
            )

            LiveCallControls(
                liveState = liveState,
                audioRouteStatus = audioRouteStatus,
                preferredVoice = preferredVoice,
                useFishAudioCall = useFishAudioCall,
                isScreenSharing = isScreenSharing,
                isFishCallRecording = isFishCallRecording,
                isFishCallProcessing = isFishCallProcessing,
                onSelectAudioRoute = onSelectAudioRoute,
                onShareCameraFrame = { cameraLauncher.launch(null) },
                onToggleScreenShare = {
                    if (isScreenSharing) {
                        onStopScreenCast()
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                        mediaProjectionLauncher.launch(mgr.createScreenCaptureIntent())
                    }
                },
                onOpenVoicePicker = { showVoicePicker = true },
                onToggleFishCallSpeak = onToggleFishCallSpeak,
                onStartCall = {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (granted) onStartCall()
                    else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                },
                onEndCall = onEndCall
            )
        }

        // Instant pure-black proximity shield strictly while phone is near ear during an active call
        if (showNearEarBlackout) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            )
        }
    }

    if (showVoicePicker) {
        VoicePickerSheet(
            selectedVoice = preferredVoice,
            playingTtsKey = playingTtsKey,
            loadingTtsKey = loadingTtsKey,
            onSelectVoice = onSelectVoice,
            onPreviewVoice = onPreviewVoice,
            onDismiss = { showVoicePicker = false }
        )
    }
}
