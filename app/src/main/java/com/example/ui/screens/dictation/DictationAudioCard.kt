package com.example.ui.screens.dictation

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.DictationPassage
import com.example.ui.components.EditorialBadge
import kotlin.math.abs

private val DICTATION_SPEEDS = listOf(
    0.6f to "0.6x",
    0.75f to "0.75x",
    1.0f to "1.0x",
    1.25f to "1.25x",
    1.5f to "1.5x"
)

/**
 * Clean dictation player supporting BOTH Single Words (5 or 10) and Sentences,
 * with a crisp non-wrapping live speed selector row.
 */
@Composable
fun DictationAudioCard(
    passage: DictationPassage,
    lineIndex: Int,
    playbackSpeed: Float,
    playingTtsKey: String?,
    loadingTtsKey: String?,
    onSelectSpeed: (Float) -> Unit,
    onPlayItem: (key: String, text: String) -> Unit,
    onStepItem: (Int) -> Unit
) {
    val safeIndex = lineIndex.coerceIn(0, (passage.lines.size - 1).coerceAtLeast(0))
    val currentText = passage.lines.getOrNull(safeIndex).orEmpty()
    val itemLabel = if (passage.isWordList) "WORD" else "LINE"
    val itemKey = "dict_${passage.id}_$safeIndex"
    val isPlaying = playingTtsKey == itemKey
    val isLoading = loadingTtsKey == itemKey
    var peekText by remember(passage.id, safeIndex) { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                EditorialBadge(
                    label = "$itemLabel ${safeIndex + 1} OF ${passage.lines.size}",
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
                EditorialBadge(
                    label = passage.level,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }

            Text(
                text = passage.title,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (peekText) {
                            currentText
                        } else if (passage.isWordList) {
                            "Tap Play Word to hear word #${safeIndex + 1} and write it down."
                        } else {
                            "Tap Play Line to listen and write sentence #${safeIndex + 1}."
                        },
                        style = if (peekText && passage.isWordList) {
                            MaterialTheme.typography.headlineMedium
                        } else {
                            MaterialTheme.typography.bodyMedium
                        },
                        color = if (peekText) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { peekText = !peekText },
                        modifier = Modifier.testTag("dictation_peek_button")
                    ) {
                        Icon(
                            imageVector = if (peekText) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (peekText) "Hide text" else "Peek at text"
                        )
                    }
                }
            }

            // Full-width primary Play/Stop button (no text wrapping!)
            Button(
                onClick = { onPlayItem(itemKey, currentText) },
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("dictation_play_button")
            ) {
                when {
                    isLoading -> CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    isPlaying -> Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(20.dp))
                    else -> Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(20.dp))
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when {
                        isPlaying -> "Stop Audio"
                        passage.isWordList -> "Play Word #${safeIndex + 1}"
                        else -> "Play Line #${safeIndex + 1}"
                    },
                    style = MaterialTheme.typography.titleMedium
                )
            }

            // Clean, non-wrapping live playback speed chips
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Speed,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Voice Speed (works live)",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(DICTATION_SPEEDS, key = { it.second }) { (speed, label) ->
                        FilterChip(
                            selected = abs(playbackSpeed - speed) < 0.04f,
                            onClick = { onSelectSpeed(speed) },
                            label = { Text(label, maxLines = 1) },
                            modifier = Modifier.testTag("dictation_speed_$label")
                        )
                    }
                }
            }

            // Prev / Next item row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(
                    onClick = { onStepItem(-1) },
                    enabled = safeIndex > 0,
                    modifier = Modifier.testTag("dictation_prev_line")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (passage.isWordList) "Previous" else "Prev Line")
                }
                TextButton(
                    onClick = { onStepItem(1) },
                    enabled = safeIndex < passage.lines.lastIndex,
                    modifier = Modifier.testTag("dictation_next_line")
                ) {
                    Text(if (passage.isWordList) "Next Word" else "Next Line")
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
