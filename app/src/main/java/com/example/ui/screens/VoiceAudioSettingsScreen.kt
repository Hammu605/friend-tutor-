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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.audio.FISH_AUDIO_BITRATES
import com.example.audio.FISH_AUDIO_LANGUAGES
import com.example.audio.FISH_AUDIO_MODELS
import com.example.audio.FishAudioConfig
import com.example.audio.FishVoiceModel
import java.util.Locale

/**
 * Proper FULL-SCREEN Voice & Audio (Fish.audio) configuration screen with Back button & Save.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceAudioSettingsScreen(
    currentConfig: FishAudioConfig,
    currentSpeed: Float,
    loadedVoices: List<FishVoiceModel>,
    isLoadingVoices: Boolean,
    isTestingVoice: Boolean,
    statusMessage: String?,
    onLoadVoices: (apiKey: String, language: String) -> Unit,
    onTestVoice: (FishAudioConfig, Float) -> Unit,
    onSave: (FishAudioConfig, Float) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    var apiKey by remember(currentConfig.apiKey) { mutableStateOf(currentConfig.apiKey) }
    var showKey by remember { mutableStateOf(false) }
    var enabled by remember(currentConfig.enabled) { mutableStateOf(currentConfig.enabled) }
    var model by remember(currentConfig.model) { mutableStateOf(currentConfig.model.ifBlank { "s2.1-pro-free" }) }
    var language by remember(currentConfig.language) { mutableStateOf(currentConfig.language.ifBlank { "All" }) }
    var bitrate by remember(currentConfig.bitrateKbps) { mutableIntStateOf(currentConfig.bitrateKbps) }
    var voiceId by remember(currentConfig.voiceId) { mutableStateOf(currentConfig.voiceId) }
    var voiceTitle by remember(currentConfig.voiceTitle) { mutableStateOf(currentConfig.voiceTitle) }
    var gender by remember(currentConfig.gender) { mutableStateOf(currentConfig.gender.ifBlank { "Female" }) }
    var speed by remember(currentSpeed) { mutableFloatStateOf(currentSpeed.coerceIn(0.6f, 1.75f)) }

    fun buildConfig() = FishAudioConfig(
        apiKey = apiKey.trim(),
        enabled = enabled && apiKey.isNotBlank(),
        model = model,
        language = language,
        bitrateKbps = bitrate,
        voiceId = voiceId.trim(),
        voiceTitle = voiceTitle.trim(),
        gender = gender
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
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
                            modifier = Modifier.testTag("fish_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                        Text(
                            text = "Voice & Audio",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Button(
                        onClick = {
                            onSave(buildConfig(), speed)
                            onBack()
                        },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.padding(end = 8.dp).testTag("fish_save_button")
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
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Use Fish.audio across app", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Paste your key once to use Fish.audio everywhere (including Live Call API mode).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = enabled,
                        onCheckedChange = { enabled = it },
                        modifier = Modifier.testTag("fish_enable_switch")
                    )
                }
            }

            OutlinedTextField(
                value = apiKey,
                onValueChange = {
                    apiKey = it
                    if (it.isNotBlank() && !enabled) enabled = true
                },
                label = { Text("Fish.audio API Key") },
                placeholder = { Text("Paste your Fish.audio key here...") },
                leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                trailingIcon = {
                    IconButton(onClick = { showKey = !showKey }) {
                        Icon(
                            if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = "Toggle key visibility"
                        )
                    }
                },
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("fish_api_key_input")
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Model (Free models recommended)", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("fish_model_input")
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(FISH_AUDIO_MODELS, key = { it.first }) { (id, label) ->
                        FilterChip(
                            selected = model == id,
                            onClick = { model = id },
                            label = { Text(label, maxLines = 1, softWrap = false) },
                            modifier = Modifier.testTag("fish_model_$id")
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Voice Language:", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FISH_AUDIO_LANGUAGES.forEach { lang ->
                        FilterChip(
                            selected = language == lang,
                            onClick = { language = lang },
                            label = { Text(lang, maxLines = 1, softWrap = false) },
                            modifier = Modifier.testTag("fish_lang_$lang")
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("MP3 Bitrate:", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FISH_AUDIO_BITRATES.forEach { rate ->
                        val label = if (rate == 64) "64 kbps (Fast)" else "$rate kbps"
                        FilterChip(
                            selected = bitrate == rate,
                            onClick = { bitrate = rate },
                            label = { Text(label, maxLines = 1, softWrap = false) },
                            modifier = Modifier.testTag("fish_bitrate_$rate")
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { onLoadVoices(apiKey.trim(), language) },
                        enabled = apiKey.isNotBlank() && !isLoadingVoices,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        modifier = Modifier.testTag("fish_load_voices_button")
                    ) {
                        if (isLoadingVoices) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text("Load Voices", maxLines = 1, softWrap = false)
                    }
                    if (voiceTitle.isNotBlank()) {
                        Text(voiceTitle, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary, maxLines = 1)
                    }
                }
                if (loadedVoices.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(loadedVoices, key = { it.id }) { v ->
                            FilterChip(
                                selected = voiceId == v.id,
                                onClick = {
                                    voiceId = v.id
                                    voiceTitle = v.title
                                },
                                label = { Text(v.title.take(22), maxLines = 1, softWrap = false) },
                                modifier = Modifier.testTag("fish_voice_${v.id}")
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = voiceId,
                onValueChange = {
                    voiceId = it
                    if (it.isBlank()) voiceTitle = ""
                },
                label = { Text("Voice ID (optional)") },
                placeholder = { Text("Paste reference_id from fish.audio...") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("fish_voice_id_input")
            )

            Button(
                onClick = { onTestVoice(buildConfig(), speed) },
                enabled = apiKey.isNotBlank() && !isTestingVoice,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                ),
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("fish_test_voice_button")
            ) {
                if (isTestingVoice) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.onSecondary, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Testing Voice...")
                } else {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Test Voice", style = MaterialTheme.typography.titleMedium)
                }
            }

            if (!statusMessage.isNullOrBlank()) {
                Text(statusMessage, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
            }

            HorizontalDivider()

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Tutor Voice Gender", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Male", "Female").forEach { g ->
                        FilterChip(
                            selected = gender == g,
                            onClick = { gender = g },
                            label = { Text(g, maxLines = 1, softWrap = false) },
                            modifier = Modifier.testTag("fish_gender_$g")
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Speech Speed", style = MaterialTheme.typography.titleSmall)
                    Text(String.format(Locale.US, "%.2fx", speed), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                Slider(value = speed, onValueChange = { speed = it }, valueRange = 0.6f..1.6f, modifier = Modifier.testTag("fish_speed_slider"))
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
