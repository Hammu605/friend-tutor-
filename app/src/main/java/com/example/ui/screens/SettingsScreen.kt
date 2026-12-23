package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import com.example.audio.AudioRouteMode
import com.example.data.AVAILABLE_VOICES
import com.example.data.CEFR_LEVELS
import com.example.data.LocalTutorPreferences
import com.example.data.UserProfile

private val SPEED_OPTIONS = listOf(0.6f to "0.6x", 0.75f to "0.75x", 1.0f to "1.0x", 1.25f to "1.25x", 1.5f to "1.5x")

/**
 * Proper FULL-SCREEN Settings window (NOT a popup bottom sheet) with Back button.
 * Lets the user choose the global app voice engine (Built-in vs Fish.audio), 2 voices (Female/Male),
 * run the A1–C2 Level Check, open Voice & Audio (Fish.audio), and view Call Chat History.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    profile: UserProfile?,
    localPrefs: LocalTutorPreferences,
    aiQuotaSummary: String,
    onBack: () -> Unit,
    onSave: (level: String, dailyGoalMinutes: Int, preferredVoice: String) -> Unit,
    onToggleAutoRead: (Boolean) -> Unit,
    onToggleChatSpeakerButtons: (Boolean) -> Unit,
    onToggleChatTranslateButtons: (Boolean) -> Unit,
    onToggleUseFishAudio: (Boolean) -> Unit,
    onSelectTtsSpeed: (Float) -> Unit,
    onSelectAudioRoute: (AudioRouteMode) -> Unit,
    onOpenAiKeys: () -> Unit,
    onOpenVoiceAudio: () -> Unit,
    onOpenLevelCheck: () -> Unit,
    onOpenCallHistory: () -> Unit,
    onOpenSpeakerVoices: () -> Unit,
    friendMemoryCount: Int = 0,
    onClearFriendMemory: () -> Unit = {},
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    var level by remember(profile?.level) { mutableStateOf(profile?.level ?: "B1") }
    var voice by remember(profile?.preferredVoice) {
        mutableStateOf(
            if (AVAILABLE_VOICES.any { it.name == profile?.preferredVoice }) profile!!.preferredVoice else "Kore"
        )
    }
    var goal by remember(profile?.dailyGoalMinutes) {
        mutableFloatStateOf((profile?.dailyGoalMinutes ?: 15L).toFloat().coerceIn(5f, 60f))
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Dedicated full-screen top app bar with Back + Save
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("settings_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                        Column {
                            Text(
                                text = "Settings",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = profile?.displayName ?: "Learner Profile",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Button(
                        onClick = {
                            onSave(level, goal.toInt(), voice)
                            onBack()
                        },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .testTag("settings_save_button")
                    ) {
                        Text("Save")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Global App Voice Engine switcher (Built-in vs Fish.audio)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Active Voice Engine (Whole App)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !localPrefs.fishAudio.enabled,
                            onClick = { onToggleUseFishAudio(false) },
                            label = { Text("Built-in Voice", maxLines = 1, softWrap = false) },
                            modifier = Modifier.testTag("settings_engine_builtin")
                        )
                        FilterChip(
                            selected = localPrefs.fishAudio.enabled,
                            onClick = { onToggleUseFishAudio(true) },
                            label = { Text("Fish.audio API", maxLines = 1, softWrap = false) },
                            modifier = Modifier.testTag("settings_engine_fish")
                        )
                    }
                    Text(
                        text = if (localPrefs.fishAudio.enabled) {
                            "Using Fish.audio (${localPrefs.fishAudio.model}) across Tutor, Dictation, Word Bank & Live Call API mode."
                        } else {
                            "Using built-in Female (Kore) / Male (Puck) voices. Switch to Fish.audio anytime if quota runs out."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Button(
                        onClick = onOpenVoiceAudio,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_open_fish_audio_button")
                    ) {
                        Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Open Voice & Audio (Fish.audio)")
                    }
                    OutlinedButton(
                        onClick = onOpenAiKeys,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_open_ai_keys_button")
                    ) {
                        Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(aiQuotaSummary, maxLines = 1)
                    }
                }
            }

            // 2 Built-in Voices ONLY (1 Female + 1 Male)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Built-in Tutor Voice (1 Female · 1 Male)", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AVAILABLE_VOICES.forEach { v ->
                        FilterChip(
                            selected = voice == v.name,
                            onClick = { voice = v.name },
                            label = { Text("${v.gender} (${v.name})", maxLines = 1, softWrap = false) },
                            modifier = Modifier.testTag("settings_voice_${v.name}")
                        )
                    }
                }
            }

            HorizontalDivider()

            // English Level (A1–C2) + Interactive Level Check
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("English Level (CEFR)", style = MaterialTheme.typography.titleSmall)
                    OutlinedButton(
                        onClick = onOpenLevelCheck,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.testTag("settings_open_level_check")
                    ) {
                        Icon(Icons.Rounded.Assessment, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Check Level", maxLines = 1, softWrap = false)
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CEFR_LEVELS.forEach { option ->
                        FilterChip(
                            selected = level == option,
                            onClick = { level = option },
                            label = { Text(option, maxLines = 1, softWrap = false) },
                            modifier = Modifier.testTag("settings_level_$option")
                        )
                    }
                }
            }

            HorizontalDivider()

            // Auto-read + Speed + Call Output
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto-Speak Tutor Replies", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "Read replies aloud automatically in Tutor Chat",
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Show Speaker Button in Chat", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "Hide or show the Listen button inside Tutor message bubbles",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = localPrefs.showChatSpeakerButtons,
                    onCheckedChange = onToggleChatSpeakerButtons,
                    modifier = Modifier.testTag("settings_chat_speaker_switch")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Show Translate Button in Chat", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "Hide or show the ਪੰਜਾਬੀ translate button in Tutor Chat",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = localPrefs.showChatTranslateButtons,
                    onCheckedChange = onToggleChatTranslateButtons,
                    modifier = Modifier.testTag("settings_chat_translate_switch")
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Speech Speed", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SPEED_OPTIONS.forEach { (speedVal, label) ->
                        FilterChip(
                            selected = kotlin.math.abs(localPrefs.ttsSpeed - speedVal) < 0.05f,
                            onClick = { onSelectTtsSpeed(speedVal) },
                            label = { Text(label, maxLines = 1, softWrap = false) },
                            modifier = Modifier.testTag("settings_speed_$label")
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Default Live Call Output", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AudioRouteMode.entries.forEach { route ->
                        FilterChip(
                            selected = localPrefs.audioRouteMode == route,
                            onClick = { onSelectAudioRoute(route) },
                            label = { Text(if (route == AudioRouteMode.EARPIECE) "Ear Mode" else route.label, maxLines = 1, softWrap = false) },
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

            HorizontalDivider()

            // Quick links to organized sub-pages
            OutlinedButton(
                onClick = onOpenCallHistory,
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("settings_open_call_history")
            ) {
                Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Call Chat History (Phone Storage)")
            }

            OutlinedButton(
                onClick = onOpenSpeakerVoices,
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

            OutlinedButton(
                onClick = onClearFriendMemory,
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("settings_clear_friend_memory_button")
            ) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (friendMemoryCount > 0) {
                        "Clear Friend Memory ($friendMemoryCount saved)"
                    } else {
                        "Clear Friend Memory"
                    },
                    maxLines = 1
                )
            }

            OutlinedButton(
                onClick = onSignOut,
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("settings_sign_out_button")
            ) {
                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Sign Out")
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
