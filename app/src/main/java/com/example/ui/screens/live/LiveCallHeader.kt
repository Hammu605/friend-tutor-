package com.example.ui.screens.live

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.audio.AudioRouteStatus
import com.example.data.DEFAULT_SCENARIOS
import com.example.data.TutorScenario
import com.example.ui.LiveConnectionState

@Composable
fun LiveCallHeader(
    liveState: LiveConnectionState,
    elapsedSeconds: Int,
    selectedScenario: TutorScenario,
    audioRouteStatus: AudioRouteStatus,
    onSelectScenario: (TutorScenario) -> Unit
) {
    val formattedTime = String.format("%02d:%02d", elapsedSeconds / 60, elapsedSeconds % 60)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Top row: Clean "Live" badge (no version/CEFR label) + Headphone detection chip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.White.copy(alpha = 0.16f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(
                                when (liveState) {
                                    LiveConnectionState.LIVE -> Color(0xFF4ADE80)
                                    LiveConnectionState.CONNECTING -> MaterialTheme.colorScheme.tertiary
                                    LiveConnectionState.ERROR -> MaterialTheme.colorScheme.error
                                    else -> Color.White.copy(alpha = 0.6f)
                                }
                            )
                    )
                    Spacer(modifier = Modifier.width(7.dp))
                    Text(
                        text = when (liveState) {
                            LiveConnectionState.IDLE -> "Live Call"
                            LiveConnectionState.CONNECTING -> "Calling..."
                            LiveConnectionState.LIVE -> "Live · $formattedTime"
                            LiveConnectionState.MUTED -> "Muted · $formattedTime"
                            LiveConnectionState.ERROR -> "Connection issue"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White
                    )
                }
            }

            // Live Headphone / Earpiece / Speaker detection pill
            Surface(
                shape = RoundedCornerShape(50),
                color = if (audioRouteStatus.headphonesConnected) {
                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.90f)
                } else {
                    Color.White.copy(alpha = 0.14f)
                }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = when {
                            audioRouteStatus.headphonesConnected -> Icons.Rounded.Headphones
                            audioRouteStatus.isSpeakerOn -> Icons.Rounded.PhoneInTalk
                            else -> Icons.Rounded.Hearing
                        },
                        contentDescription = "Connected audio output",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = when {
                            audioRouteStatus.headphonesConnected -> audioRouteStatus.headphoneName ?: "Headphones"
                            audioRouteStatus.isSpeakerOn -> "Speaker"
                            else -> "Top Earpiece"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Elevated Scenario chips right under the header (always accessible and clean)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(DEFAULT_SCENARIOS, key = { it.id }) { scenario ->
                val selected = scenario.id == selectedScenario.id
                FilterChip(
                    selected = selected,
                    onClick = { onSelectScenario(scenario) },
                    label = { Text(scenario.title) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = Color.White,
                        containerColor = Color.White.copy(alpha = 0.14f),
                        labelColor = Color.White.copy(alpha = 0.9f)
                    ),
                    border = null,
                    modifier = Modifier.testTag("live_scenario_${scenario.id}")
                )
            }
        }
    }
}
