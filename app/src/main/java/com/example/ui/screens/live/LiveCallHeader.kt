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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
    useFishAudioCall: Boolean,
    fishAudioAvailable: Boolean,
    onToggleFishAudioCall: () -> Unit,
    onOpenCallHistory: () -> Unit,
    onBack: () -> Unit,
    onSelectScenario: (TutorScenario) -> Unit
) {
    val formattedTime = String.format("%02d:%02d", elapsedSeconds / 60, elapsedSeconds % 60)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Top row: Back + Live pill + Headphone detection + Call History button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("live_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.Black.copy(alpha = 0.48f)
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
                                        else -> Color.White.copy(alpha = 0.65f)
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
                                LiveConnectionState.ERROR -> "Issue"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (audioRouteStatus.headphonesConnected) {
                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.90f)
                    } else {
                        Color.Black.copy(alpha = 0.45f)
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
                                else -> "Earpiece"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = onOpenCallHistory,
                    modifier = Modifier.testTag("live_open_history_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = "Saved call chat history",
                        tint = Color.White
                    )
                }
            }
        }

        // Scenario chips + direct Voice Engine Switch (Built-in ↔ Fish.audio)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            item {
                FilterChip(
                    selected = useFishAudioCall,
                    onClick = onToggleFishAudioCall,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = {
                        Text(
                            text = when {
                                useFishAudioCall -> "Voice: Fish.audio"
                                fishAudioAvailable -> "Switch → Fish.audio"
                                else -> "Voice: Built-in"
                            },
                            maxLines = 1,
                            softWrap = false
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.secondary,
                        selectedLabelColor = Color.White,
                        containerColor = Color.Black.copy(alpha = 0.45f),
                        labelColor = Color.White
                    ),
                    border = null,
                    modifier = Modifier.testTag("live_switch_fish_audio_button")
                )
            }
            items(DEFAULT_SCENARIOS, key = { it.id }) { scenario ->
                val selected = scenario.id == selectedScenario.id
                FilterChip(
                    selected = selected,
                    onClick = { onSelectScenario(scenario) },
                    label = { Text(scenario.title, maxLines = 1, softWrap = false) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = Color.White,
                        containerColor = Color.Black.copy(alpha = 0.42f),
                        labelColor = Color.White.copy(alpha = 0.92f)
                    ),
                    border = null,
                    modifier = Modifier.testTag("live_scenario_${scenario.id}")
                )
            }
        }
    }
}
