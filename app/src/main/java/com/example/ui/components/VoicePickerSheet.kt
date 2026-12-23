package com.example.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AVAILABLE_VOICES

/**
 * Clean Voice Picker sheet with BOTH:
 * - Voice Engine switch (Built-in vs Fish.audio API) — swaps seamlessly inside the SAME chat
 * - Built-in voice choice: 1 Female (Kore) + 1 Male (Puck)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoicePickerSheet(
    selectedVoice: String,
    useFishAudioCall: Boolean = false,
    fishAudioAvailable: Boolean = false,
    showEngineSwitch: Boolean = false,
    playingTtsKey: String?,
    loadingTtsKey: String?,
    onSelectVoiceEngine: ((Boolean) -> Unit)? = null,
    onSelectVoice: (String) -> Unit,
    onPreviewVoice: (String) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Tutor Voice & Engine",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )

            if (showEngineSwitch && onSelectVoiceEngine != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Voice Engine (Same Chat — No Restart)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !useFishAudioCall,
                                onClick = {
                                    onSelectVoiceEngine(false)
                                    onDismiss()
                                },
                                label = { Text("Built-in Live", maxLines = 1, softWrap = false) },
                                modifier = Modifier.testTag("voice_sheet_engine_builtin")
                            )
                            FilterChip(
                                selected = useFishAudioCall,
                                onClick = {
                                    onSelectVoiceEngine(true)
                                    onDismiss()
                                },
                                label = {
                                    Text(
                                        if (fishAudioAvailable) "Fish.audio" else "Fish.audio (Add Key)",
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                },
                                modifier = Modifier.testTag("voice_sheet_engine_fish")
                            )
                        }
                    }
                }
            }

            Text(
                text = "Built-in Voices (1 Female · 1 Male). Switching keeps your current chat.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            AVAILABLE_VOICES.forEach { voice ->
                val isSelected = !useFishAudioCall && voice.name == selectedVoice
                val previewKey = "preview_${voice.name}"
                val isPlaying = playingTtsKey == previewKey
                val isLoading = loadingTtsKey == previewKey

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            if (isSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                            RoundedCornerShape(16.dp)
                        )
                        .clickable {
                            onSelectVoice(voice.name)
                            onDismiss()
                        }
                        .testTag("voice_pick_${voice.name}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "${voice.gender} · ${voice.name}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = "Selected",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Text(
                                text = voice.tone,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        IconButton(
                            onClick = { onPreviewVoice(voice.name) },
                            modifier = Modifier.testTag("voice_preview_${voice.name}")
                        ) {
                            when {
                                isLoading -> CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                                isPlaying -> Icon(
                                    imageVector = Icons.Rounded.Stop,
                                    contentDescription = "Stop preview",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                else -> Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                    contentDescription = "Preview ${voice.name}"
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(2.dp))
                    }
                }
            }
            Spacer(modifier = Modifier.height(18.dp))
        }
    }
}
