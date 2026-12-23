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
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import com.example.audio.AudioRouteStatus
import com.example.ui.LiveConnectionState

/**
 * Clean, identical 4-button dock for BOTH Built-in Live AND Fish.audio calls:
 * [Audio Output Picker] · [Camera] · [Screen] · [Voice]
 * Right above the unobstructed Start / End Call button.
 */
@Composable
fun LiveCallControls(
    liveState: LiveConnectionState,
    audioRouteStatus: AudioRouteStatus,
    preferredVoice: String,
    useFishAudioCall: Boolean,
    isScreenSharing: Boolean,
    isCameraSharing: Boolean,
    onOpenAudioOutputPicker: () -> Unit,
    onToggleLiveCamera: () -> Unit,
    onToggleScreenShare: () -> Unit,
    onOpenVoicePicker: () -> Unit,
    onStartCall: () -> Unit,
    onEndCall: () -> Unit
) {
    val isActive = liveState == LiveConnectionState.LIVE || liveState == LiveConnectionState.CONNECTING

    val audioIcon = when {
        audioRouteStatus.headphonesConnected && !audioRouteStatus.isSpeakerOn -> Icons.Rounded.Headphones
        audioRouteStatus.isSpeakerOn -> Icons.AutoMirrored.Rounded.VolumeUp
        else -> Icons.Rounded.Hearing
    }
    val audioLabel = when {
        audioRouteStatus.headphonesConnected && !audioRouteStatus.isSpeakerOn -> "Headphones"
        audioRouteStatus.isSpeakerOn -> "Speaker"
        else -> "Ear Mode"
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CallActionCircle(
                icon = audioIcon,
                label = audioLabel,
                active = audioRouteStatus.isSpeakerOn || audioRouteStatus.headphonesConnected,
                activeColor = if (audioRouteStatus.headphonesConnected && !audioRouteStatus.isSpeakerOn) {
                    MaterialTheme.colorScheme.secondary
                } else {
                    MaterialTheme.colorScheme.primary
                },
                testTag = "live_open_audio_picker",
                onClick = onOpenAudioOutputPicker
            )
            CallActionCircle(
                icon = if (isCameraSharing) Icons.Rounded.Videocam else Icons.Rounded.PhotoCamera,
                label = if (isCameraSharing) "Cam ON" else "Camera",
                active = isCameraSharing,
                activeColor = Color(0xFF0EA5E9),
                testTag = "live_share_camera",
                onClick = onToggleLiveCamera
            )
            CallActionCircle(
                icon = if (isScreenSharing) Icons.Rounded.Stop else Icons.Rounded.ScreenShare,
                label = if (isScreenSharing) "Sharing" else "Screen",
                active = isScreenSharing,
                activeColor = Color(0xFFDC2626),
                testTag = "live_share_screen",
                onClick = onToggleScreenShare
            )
            CallActionCircle(
                icon = Icons.Rounded.RecordVoiceOver,
                label = if (useFishAudioCall) "Fish" else preferredVoice,
                active = useFishAudioCall,
                activeColor = MaterialTheme.colorScheme.secondary,
                testTag = "live_open_voice_picker",
                onClick = onOpenVoicePicker
            )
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
                Text("Start Live Call", style = MaterialTheme.typography.titleMedium)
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
                .size(52.dp)
                .testTag(testTag)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = Color.White,
                    modifier = Modifier.size(23.dp)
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
