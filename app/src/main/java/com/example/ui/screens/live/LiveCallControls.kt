package com.example.ui.screens.live

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.audio.AudioRouteMode
import com.example.audio.AudioRouteStatus
import com.example.ui.LiveConnectionState

/**
 * Phone-call dock with Ear Mode, Speaker, Camera Share, Screen/Image Share, Voice Picker,
 * and (in Fish.audio call mode) a dedicated Tap-to-Speak turn button.
 */
@Composable
fun LiveCallControls(
    liveState: LiveConnectionState,
    audioRouteStatus: AudioRouteStatus,
    preferredVoice: String,
    useFishAudioCall: Boolean,
    isScreenSharing: Boolean,
    isFishCallRecording: Boolean,
    isFishCallProcessing: Boolean,
    onSelectAudioRoute: (AudioRouteMode) -> Unit,
    onShareCameraFrame: () -> Unit,
    onToggleScreenShare: () -> Unit,
    onOpenVoicePicker: () -> Unit,
    onToggleFishCallSpeak: () -> Unit,
    onStartCall: () -> Unit,
    onEndCall: () -> Unit
) {
    val isActive = liveState == LiveConnectionState.LIVE || liveState == LiveConnectionState.CONNECTING

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Real phone-call + Gemini-style Camera & full-screen Cast row (no extra button above End Call)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CallActionCircle(
                icon = Icons.Rounded.Hearing,
                label = "Ear Mode",
                active = !audioRouteStatus.isSpeakerOn && !audioRouteStatus.headphonesConnected,
                activeColor = MaterialTheme.colorScheme.secondary,
                testTag = "live_route_earpiece",
                onClick = { onSelectAudioRoute(AudioRouteMode.EARPIECE) }
            )
            CallActionCircle(
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                label = "Speaker",
                active = audioRouteStatus.isSpeakerOn,
                activeColor = MaterialTheme.colorScheme.primary,
                testTag = "live_route_speaker",
                onClick = {
                    val next = if (audioRouteStatus.isSpeakerOn) AudioRouteMode.EARPIECE else AudioRouteMode.SPEAKER
                    onSelectAudioRoute(next)
                }
            )
            CallActionCircle(
                icon = Icons.Rounded.PhotoCamera,
                label = "Camera",
                active = false,
                activeColor = MaterialTheme.colorScheme.tertiary,
                testTag = "live_share_camera",
                onClick = onShareCameraFrame
            )
            CallActionCircle(
                icon = if (isScreenSharing) Icons.Rounded.Stop else Icons.Rounded.ScreenShare,
                label = if (isScreenSharing) "Sharing" else "Screen",
                active = isScreenSharing,
                activeColor = Color(0xFFDC2626),
                testTag = "live_share_screen",
                onClick = onToggleScreenShare
            )
            if (isActive && useFishAudioCall) {
                CallActionCircle(
                    icon = if (isFishCallRecording) Icons.Rounded.Stop else Icons.Rounded.Mic,
                    label = when {
                        isFishCallProcessing -> "Thinking"
                        isFishCallRecording -> "Send"
                        else -> "Speak"
                    },
                    active = isFishCallRecording,
                    activeColor = Color(0xFFEA580C),
                    testTag = "live_fish_speak_button",
                    onClick = { if (!isFishCallProcessing) onToggleFishCallSpeak() }
                )
            } else {
                CallActionCircle(
                    icon = Icons.Rounded.RecordVoiceOver,
                    label = preferredVoice,
                    active = false,
                    activeColor = MaterialTheme.colorScheme.secondary,
                    testTag = "live_open_voice_picker",
                    onClick = onOpenVoicePicker
                )
            }
        }

        if (isActive) {
            Button(
                onClick = onEndCall,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFDC2626),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("end_live_call_button")
            ) {
                Icon(Icons.Rounded.CallEnd, contentDescription = null, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text("End Call", style = MaterialTheme.typography.titleMedium)
            }
        } else {
            Button(
                onClick = onStartCall,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF16A34A),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("start_live_call_button")
            ) {
                Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    if (useFishAudioCall) "Start Fish.audio Call" else "Start Live Call",
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
    }
}

@Composable
private fun CallActionCircle(
    icon: ImageVector,
    label: String,
    active: Boolean,
    activeColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = if (active) activeColor else Color.Black.copy(alpha = 0.50f),
            modifier = Modifier
                .size(50.dp)
                .testTag(testTag)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            maxLines = 1
        )
    }
}
