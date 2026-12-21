package com.example.ui.screens.live

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.RecordVoiceOver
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
import com.example.audio.AudioRouteMode
import com.example.audio.AudioRouteStatus
import com.example.ui.LiveConnectionState

/**
 * Authentic phone-call style bottom control dock:
 * Ear Mode (top earpiece + auto screen-off), Speaker, Voice picker (16 voices), and Start/End Call.
 */
@Composable
fun LiveCallControls(
    liveState: LiveConnectionState,
    audioRouteStatus: AudioRouteStatus,
    preferredVoice: String,
    onSelectAudioRoute: (AudioRouteMode) -> Unit,
    onOpenVoicePicker: () -> Unit,
    onStartCall: () -> Unit,
    onEndCall: () -> Unit
) {
    val isActive = liveState == LiveConnectionState.LIVE || liveState == LiveConnectionState.CONNECTING

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Real phone-call action icon row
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
                icon = Icons.Rounded.RecordVoiceOver,
                label = preferredVoice,
                active = false,
                activeColor = MaterialTheme.colorScheme.tertiary,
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
                    .height(56.dp)
                    .testTag("end_live_call_button")
            ) {
                Icon(Icons.Rounded.CallEnd, contentDescription = null, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text("End Call & Save", style = MaterialTheme.typography.titleMedium)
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
                    .height(56.dp)
                    .testTag("start_live_call_button")
            ) {
                Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text("Start Live Call", style = MaterialTheme.typography.titleMedium)
            }
        }

        Text(
            text = "Saved automatically to Home → Recent Sessions",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.68f)
        )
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
            color = if (active) activeColor else Color.White.copy(alpha = 0.16f),
            modifier = Modifier
                .size(54.dp)
                .testTag(testTag)
        ) {
            androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.90f),
            maxLines = 1
        )
    }
}
