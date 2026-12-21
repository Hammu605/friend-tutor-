package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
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
 * Slim coordinator screen for real-time phone-call style English tutoring.
 * Sub-views live in ui/screens/live/ for clean modularity.
 */
@Composable
fun LiveVoiceScreen(
    liveState: LiveConnectionState,
    liveError: String?,
    elapsedSeconds: Int,
    selectedScenario: TutorScenario,
    preferredVoice: String,
    audioRouteStatus: AudioRouteStatus,
    liveLines: List<LiveTranscriptLine>,
    liveFullPunjabi: String?,
    isTranslatingLive: Boolean,
    playingTtsKey: String?,
    loadingTtsKey: String?,
    onSelectScenario: (TutorScenario) -> Unit,
    onSelectVoice: (String) -> Unit,
    onPreviewVoice: (String) -> Unit,
    onSelectAudioRoute: (AudioRouteMode) -> Unit,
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

    val context = LocalContext.current
    var showVoicePicker by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onStartCall()
    }

    val isActive = liveState == LiveConnectionState.LIVE
    val showNearEarBlackout = isActive && audioRouteStatus.isNearEar && !audioRouteStatus.headphonesConnected && !audioRouteStatus.isSpeakerOn

    Box(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .background(Color.Black)
    ) {
        // Wallpaper clearly visible across the screen (dark surface lives only inside LiveCaptionsPanel)
        Image(
            painter = painterResource(id = R.drawable.img_voice_studio),
            contentDescription = "Acoustic harmony background",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .alpha(if (isActive) 0.92f else 0.78f)
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.42f),
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.56f)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            LiveCallHeader(
                liveState = liveState,
                elapsedSeconds = elapsedSeconds,
                selectedScenario = selectedScenario,
                audioRouteStatus = audioRouteStatus,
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

            // Large, generous real-time subtitle feed (only this card has dark background)
            LiveCaptionsPanel(
                liveLines = liveLines,
                liveFullPunjabi = liveFullPunjabi,
                isTranslatingLive = isTranslatingLive,
                onTranslateLine = onTranslateLine,
                onToggleTranslateAll = onToggleTranslateAll,
                onSendLiveNote = onSendLiveNote,
                modifier = Modifier.weight(1f)
            )

            LiveCallControls(
                liveState = liveState,
                audioRouteStatus = audioRouteStatus,
                preferredVoice = preferredVoice,
                onSelectAudioRoute = onSelectAudioRoute,
                onOpenVoicePicker = { showVoicePicker = true },
                onStartCall = {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (granted) onStartCall()
                    else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                },
                onEndCall = onEndCall
            )
        }

        // Software proximity screen-off backup strictly during an active ear-mode call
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
