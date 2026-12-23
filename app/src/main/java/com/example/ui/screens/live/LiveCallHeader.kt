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
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.SentimentSatisfiedAlt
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
import com.example.data.DEFAULT_SCENARIOS
import com.example.data.TutorScenario
import com.example.data.TutorStyleMode
import com.example.ui.LiveConnectionState

/**
 * Clean, distraction-free Live Call header:
 * Back button + calm Live/Timer pill + Call History button.
 * Audio output & device name pill has been moved into the single Audio selector button below.
 */
@Composable
fun LiveCallHeader(
    liveState: LiveConnectionState,
    liveActivityStatus: String,
    elapsedSeconds: Int,
    selectedScenario: TutorScenario,
    styleMode: TutorStyleMode = TutorStyleMode.FRIEND,
    onSelectStyleMode: (TutorStyleMode) -> Unit = {},
    onOpenCallHistory: () -> Unit,
    onBack: () -> Unit,
    onSelectScenario: (TutorScenario) -> Unit
) {
    val formattedTime = String.format("%02d:%02d", elapsedSeconds / 60, elapsedSeconds % 60)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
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
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        liveActivityStatus.startsWith("Reconnect") -> MaterialTheme.colorScheme.tertiary
                                        liveState == LiveConnectionState.LIVE -> Color(0xFF4ADE80)
                                        liveState == LiveConnectionState.CONNECTING -> MaterialTheme.colorScheme.tertiary
                                        liveState == LiveConnectionState.ERROR -> MaterialTheme.colorScheme.error
                                        else -> Color.White.copy(alpha = 0.65f)
                                    }
                                )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        val liveLabel = if (liveActivityStatus.startsWith("Reconnect")) "Reconnecting..." else "Live"
                        Text(
                            text = when (liveState) {
                                LiveConnectionState.IDLE -> "Live Call"
                                LiveConnectionState.CONNECTING -> "Calling..."
                                LiveConnectionState.LIVE -> "$liveLabel · $formattedTime"
                                LiveConnectionState.MUTED -> "Muted · $formattedTime"
                                LiveConnectionState.ERROR -> "Issue"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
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

        LazyRow(
            contentPadding = PaddingValues(horizontal = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            items(TutorStyleMode.entries, key = { "mode_${it.name}" }) { mode ->
                val selected = styleMode == mode
                FilterChip(
                    selected = selected,
                    onClick = { onSelectStyleMode(mode) },
                    leadingIcon = {
                        Icon(
                            imageVector = if (mode == TutorStyleMode.FRIEND) {
                                Icons.Rounded.SentimentSatisfiedAlt
                            } else {
                                Icons.Rounded.School
                            },
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text(mode.label, maxLines = 1, softWrap = false) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = if (mode == TutorStyleMode.FRIEND) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        },
                        selectedLabelColor = Color.White,
                        selectedLeadingIconColor = Color.White,
                        containerColor = Color.Black.copy(alpha = 0.50f),
                        labelColor = Color.White.copy(alpha = 0.92f),
                        iconColor = Color.White.copy(alpha = 0.85f)
                    ),
                    border = null,
                    modifier = Modifier.testTag("live_style_${mode.name.lowercase()}")
                )
            }
            item(key = "mode_scenario_spacer") {
                Box(
                    modifier = Modifier
                        .padding(horizontal = 2.dp)
                        .width(1.dp)
                        .size(width = 1.dp, height = 20.dp)
                        .background(Color.White.copy(alpha = 0.30f))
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
