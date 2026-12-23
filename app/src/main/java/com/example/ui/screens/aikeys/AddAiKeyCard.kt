package com.example.ui.screens.aikeys

import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.AiApiKeyEntry
import com.example.data.AiProvider

/**
 * Isolated form card for adding a new backup AI API key (Gemini, OpenRouter, Groq, or custom OpenAI-compatible).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddAiKeyCard(
    existingKeyCount: Int,
    onSaveKey: (AiApiKeyEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedProvider by remember { mutableStateOf(AiProvider.GEMINI) }
    var labelDraft by remember { mutableStateOf("") }
    var keyDraft by remember { mutableStateOf("") }
    var modelDraft by remember { mutableStateOf(AiProvider.GEMINI.defaultModel) }
    var baseUrlDraft by remember { mutableStateOf(AiProvider.GEMINI.defaultBaseUrl) }
    var limitDraft by remember { mutableStateOf("") }
    var revealNewKey by remember { mutableStateOf(false) }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Add Backup AI API Key",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Stored privately on this phone only. Never uploaded to any server.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AiProvider.entries.forEach { p ->
                    FilterChip(
                        selected = selectedProvider == p,
                        onClick = {
                            selectedProvider = p
                            modelDraft = p.defaultModel
                            baseUrlDraft = p.defaultBaseUrl
                            limitDraft = ""
                        },
                        label = { Text(p.displayName, maxLines = 1, softWrap = false) },
                        modifier = Modifier.testTag("ai_provider_${p.name.lowercase()}")
                    )
                }
            }

            OutlinedTextField(
                value = labelDraft,
                onValueChange = { labelDraft = it },
                label = { Text("Label (e.g. Gemini Key 2)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("ai_key_label_input")
            )

            OutlinedTextField(
                value = keyDraft,
                onValueChange = { keyDraft = it },
                label = { Text("API Key (${selectedProvider.keyHint})") },
                singleLine = true,
                visualTransformation = if (revealNewKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { revealNewKey = !revealNewKey }) {
                        Icon(
                            imageVector = if (revealNewKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (revealNewKey) "Hide key" else "Show key"
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth().testTag("ai_key_value_input")
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = modelDraft,
                    onValueChange = { modelDraft = it },
                    label = { Text("Model") },
                    singleLine = true,
                    modifier = Modifier.weight(1.5f).testTag("ai_key_model_input")
                )
                OutlinedTextField(
                    value = limitDraft,
                    onValueChange = { limitDraft = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Limit (Optional)") },
                    placeholder = { Text("Auto") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f).testTag("ai_key_limit_input")
                )
            }

            if (selectedProvider == AiProvider.OPENAI_COMPAT) {
                OutlinedTextField(
                    value = baseUrlDraft,
                    onValueChange = { baseUrlDraft = it },
                    label = { Text("HTTPS Base URL (e.g. https://api.openai.com/v1)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("ai_key_url_input")
                )
            }

            Button(
                onClick = {
                    val cleanKey = keyDraft.trim()
                    if (cleanKey.isNotEmpty()) {
                        onSaveKey(
                            AiApiKeyEntry(
                                label = labelDraft.trim().ifBlank { "${selectedProvider.displayName} #${existingKeyCount + 1}" },
                                provider = selectedProvider,
                                apiKey = cleanKey,
                                baseUrl = baseUrlDraft.trim().ifBlank { selectedProvider.defaultBaseUrl },
                                model = modelDraft.trim().ifBlank { selectedProvider.defaultModel },
                                dailyLimit = limitDraft.toIntOrNull()?.coerceAtLeast(0) ?: 0
                            )
                        )
                        labelDraft = ""
                        keyDraft = ""
                        limitDraft = ""
                    }
                },
                enabled = keyDraft.isNotBlank(),
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("ai_key_save_button")
            ) {
                Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Save API Key to Rotation Pool")
            }
        }
    }
}
