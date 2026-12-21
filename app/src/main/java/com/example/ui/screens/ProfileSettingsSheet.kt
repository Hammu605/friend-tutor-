package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.audio.AudioRouteMode
import com.example.data.AVAILABLE_VOICES
import com.example.data.CEFR_LEVELS
import com.example.data.LocalTutorPreferences
import com.example.data.UserProfile

private val SPEED_OPTIONS = listOf(0.6f to "0.6x", 0.75f to "0.75x", 1.0f to "1.0x", 1.25f to "1.25x", 1.5f to "1.5x")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProfileSettingsSheet(
    profile: UserProfile?,
    localPrefs: LocalTutorPreferences,
    onDismiss: () -> Unit,
    onSave: (level: String, dailyGoalMinutes: Int, preferredVoice: String) -> Unit,
    onToggleAutoRead: (Boolean) -> Unit,
    onSelectTtsSpeed: (Float) -> Unit,
    onSelectAudioRoute: (AudioRouteMode) -> Unit,
    onSaveCustomKeys: (audioKey: String, visionKey: String, audioEndpoint: String) -> Unit,
    onOpenVoiceAudio: () -> Unit,
    onOpenSpeakerVoices: () -> Unit,
    onSignOut: () -> Unit
) {
    var level by remember(profile?.level) { mutableStateOf(profile?.level ?: "B1") }
    var voice by remember(profile?.preferredVoice) { mutableStateOf(profile?.preferredVoice ?: "Kore") }
    var goal by remember(profile?.dailyGoalMinutes) {
        mutableFloatStateOf((profile?.dailyGoalMinutes ?: 15L).toFloat().coerceIn(5f, 60f))
    }

    var showCustomKeys by remember { mutableStateOf(false) }
    var audioApiKey by remember(localPrefs.customAudioApiKey) { mutableStateOf(localPrefs.customAudioApiKey) }
    var visionApiKey by remember(localPrefs.customVisionApiKey) { mutableStateOf(localPrefs.customVisionApiKey) }
    var audioEndpoint by remember(localPrefs.customAudioEndpoint) { mutableStateOf(localPrefs.customAudioEndpoint) }
    var showAudioKey by remember { mutableStateOf(false) }
    var showVisionKey by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column {
                Text(
                    text = profile?.displayName ?: "Learner Profile",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (!profile?.email.isNullOrBlank()) {
                    Text(
                        text = profile?.email.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider()

            // Explanation card for gemini-4-live · CEFR
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "gemini-4-live · CEFR $level",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = "gemini-4-live is the real-time voice conversation model. CEFR levels (A1–C2) set your English difficulty from Beginner (A1/A2), Intermediate (B1/B2), to Advanced (C1/C2).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("English Level (CEFR)", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CEFR_LEVELS.forEach { option ->
                        FilterChip(
                            selected = level == option,
                            onClick = { level = option },
                            label = { Text(option) },
                            modifier = Modifier.testTag("settings_level_$option")
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Tutor Voice (Ladies & Gents)", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AVAILABLE_VOICES.forEach { v ->
                        FilterChip(
                            selected = voice == v.name,
                            onClick = { voice = v.name },
                            label = { Text("${v.name} · ${if (v.gender == "Female") "F" else "M"}") },
                            modifier = Modifier.testTag("settings_voice_${v.name}")
                        )
                    }
                }
            }

            // TTS Auto-Read & Speed Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto-Read Tutor Replies", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "Speak replies aloud automatically in AI Tutor Chat",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = localPrefs.autoReadTutorReplies,
                    onCheckedChange = onToggleAutoRead,
                    modifier = Modifier.testTag("settings_autoread_switch")
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Speech Playback Speed", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SPEED_OPTIONS.forEach { (speedVal, label) ->
                        FilterChip(
                            selected = kotlin.math.abs(localPrefs.ttsSpeed - speedVal) < 0.05f,
                            onClick = { onSelectTtsSpeed(speedVal) },
                            label = { Text(label) },
                            modifier = Modifier.testTag("settings_speed_$label")
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Default Live Call Audio Output", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AudioRouteMode.entries.forEach { route ->
                        FilterChip(
                            selected = localPrefs.audioRouteMode == route,
                            onClick = { onSelectAudioRoute(route) },
                            label = { Text(if (route == AudioRouteMode.EARPIECE) "Ear Mode" else route.label) },
                            modifier = Modifier.testTag("settings_route_${route.name.lowercase()}")
                        )
                    }
                }
            }

            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Daily Study Goal", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "${goal.toInt()} min / day",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = goal,
                    onValueChange = { goal = it },
                    valueRange = 5f..60f,
                    steps = 10
                )
            }

            Button(
                onClick = {
                    onDismiss()
                    onOpenVoiceAudio()
                },
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("settings_open_fish_audio_button")
            ) {
                Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    if (localPrefs.fishAudio.enabled) "Voice & Audio (Fish.audio ON)"
                    else "Voice & Audio (Set Fish.audio API)"
                )
            }

            OutlinedButton(
                onClick = {
                    onDismiss()
                    onOpenSpeakerVoices()
                },
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("settings_open_speakers_button")
            ) {
                Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Manage Saved Speaker Voices")
            }

            // Optional local custom API keys (Wish Audio / Audio / Vision)
            HorizontalDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Optional Custom API Keys", style = MaterialTheme.typography.titleSmall)
                }
                TextButton(onClick = { showCustomKeys = !showCustomKeys }) {
                    Text(if (showCustomKeys) "Hide" else "Configure")
                }
            }

            if (showCustomKeys) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Built-in Firebase AI Logic works with NO API key required. Keys entered here stay strictly private on this device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = audioApiKey,
                        onValueChange = { audioApiKey = it },
                        label = { Text("Audio / Wish Audio API Key (optional)") },
                        singleLine = true,
                        visualTransformation = if (showAudioKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showAudioKey = !showAudioKey }) {
                                Icon(
                                    if (showAudioKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "Toggle key visibility"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("settings_audio_api_key_input")
                    )
                    OutlinedTextField(
                        value = audioEndpoint,
                        onValueChange = { audioEndpoint = it },
                        label = { Text("Custom Audio Endpoint URL (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("settings_audio_endpoint_input")
                    )
                    OutlinedTextField(
                        value = visionApiKey,
                        onValueChange = { visionApiKey = it },
                        label = { Text("Vision API Key (optional)") },
                        singleLine = true,
                        visualTransformation = if (showVisionKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showVisionKey = !showVisionKey }) {
                                Icon(
                                    if (showVisionKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "Toggle key visibility"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("settings_vision_api_key_input")
                    )
                    OutlinedButton(
                        onClick = { onSaveCustomKeys(audioApiKey, visionApiKey, audioEndpoint) },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("settings_save_keys_button")
                    ) {
                        Text("Save Local Key Settings")
                    }
                }
            }

            Button(
                onClick = {
                    onSave(level, goal.toInt(), voice)
                    onDismiss()
                },
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("settings_save_button")
            ) {
                Text("Save Preferences", style = MaterialTheme.typography.titleMedium)
            }

            OutlinedButton(
                onClick = {
                    onDismiss()
                    onSignOut()
                },
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("settings_sign_out_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Sign Out")
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}
