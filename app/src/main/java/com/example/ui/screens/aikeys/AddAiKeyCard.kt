package com.example.ui.screens.aikeys

import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.AiApiKeyEntry
import com.example.data.AiProvider
import java.util.UUID

/**
 * Isolated form card for adding OR editing a backup AI API key
 * (Gemini, OpenRouter, OpenAI, Groq, or Custom OpenAI-compatible).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddAiKeyCard(
    existingKeyCount: Int,
    editingEntry: AiApiKeyEntry? = null,
    loadedModels: List<String> = emptyList(),
    isLoadingModels: Boolean = false,
    isTestingDraft: Boolean = false,
    modelsStatus: String? = null,
    onLoadModels: (AiApiKeyEntry) -> Unit = {},
    onTestDraft: (AiApiKeyEntry) -> Unit = {},
    onClearModels: () -> Unit = {},
    onCancelEdit: () -> Unit = {},
    onSaveKey: (AiApiKeyEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedProvider by remember { mutableStateOf(editingEntry?.provider ?: AiProvider.GEMINI) }
    var labelDraft by remember { mutableStateOf(editingEntry?.label.orEmpty()) }
    var keyDraft by remember { mutableStateOf(editingEntry?.apiKey.orEmpty()) }
    var modelDraft by remember { mutableStateOf(editingEntry?.model ?: AiProvider.GEMINI.defaultModel) }
    var baseUrlDraft by remember { mutableStateOf(editingEntry?.baseUrl ?: AiProvider.GEMINI.defaultBaseUrl) }
    var limitDraft by remember { mutableStateOf(editingEntry?.dailyLimit?.takeIf { it > 0 }?.toString().orEmpty()) }
    var revealNewKey by remember { mutableStateOf(false) }

    LaunchedEffect(editingEntry?.id) {
        if (editingEntry != null) {
            selectedProvider = editingEntry.provider
            labelDraft = editingEntry.label
            keyDraft = editingEntry.apiKey
            modelDraft = editingEntry.model
            baseUrlDraft = editingEntry.baseUrl
            limitDraft = editingEntry.dailyLimit.takeIf { it > 0 }?.toString().orEmpty()
            revealNewKey = false
        } else {
            selectedProvider = AiProvider.GEMINI
            labelDraft = ""
            keyDraft = ""
            modelDraft = AiProvider.GEMINI.defaultModel
            baseUrlDraft = AiProvider.GEMINI.defaultBaseUrl
            limitDraft = ""
            revealNewKey = false
        }
        onClearModels()
    }

    fun buildDraftEntry(): AiApiKeyEntry = AiApiKeyEntry(
        id = editingEntry?.id ?: UUID.randomUUID().toString(),
        label = labelDraft.trim().ifBlank { "${selectedProvider.displayName} #${existingKeyCount + 1}" },
        provider = selectedProvider,
        apiKey = keyDraft.trim(),
        baseUrl = baseUrlDraft.trim().ifBlank { selectedProvider.defaultBaseUrl },
        model = modelDraft.trim().ifBlank { selectedProvider.defaultModel },
        dailyLimit = limitDraft.toIntOrNull()?.coerceAtLeast(0) ?: 0,
        usedToday = editingEntry?.usedToday ?: 0,
        totalUsed = editingEntry?.totalUsed ?: 0,
        lastResetDate = editingEntry?.lastResetDate ?: com.example.data.todayKey(),
        creditInfo = editingEntry?.creditInfo,
        enabled = editingEntry?.enabled ?: true,
        limitFromServer = editingEntry?.limitFromServer ?: false
    )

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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (editingEntry != null) "Edit API Key" else "Add Backup AI API Key",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                if (editingEntry != null) {
                    TextButton(
                        onClick = onCancelEdit,
                        modifier = Modifier.testTag("ai_key_cancel_edit_button")
                    ) {
                        Text("Cancel")
                    }
                }
            }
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
                            if (editingEntry == null) limitDraft = ""
                            onClearModels()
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

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = { onLoadModels(buildDraftEntry()) },
                    enabled = keyDraft.isNotBlank() && !isLoadingModels && !isTestingDraft,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f).testTag("ai_key_load_models_button")
                ) {
                    if (isLoadingModels) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                    } else {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Load Models", maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = { onTestDraft(buildDraftEntry()) },
                    enabled = keyDraft.isNotBlank() && !isTestingDraft && !isLoadingModels,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f).testTag("ai_key_test_draft_button")
                ) {
                    if (isTestingDraft) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                    } else {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Test API", maxLines = 1, softWrap = false)
                }
            }

            if (!modelsStatus.isNullOrBlank()) {
                Text(
                    text = modelsStatus,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (loadedModels.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    loadedModels.take(40).forEach { modelId ->
                        FilterChip(
                            selected = modelDraft == modelId,
                            onClick = { modelDraft = modelId },
                            label = { Text(modelId, maxLines = 1, softWrap = false) },
                            modifier = Modifier.testTag("ai_model_chip_$modelId")
                        )
                    }
                }
            }

            Button(
                onClick = {
                    val cleanKey = keyDraft.trim()
                    if (cleanKey.isNotEmpty()) {
                        onSaveKey(buildDraftEntry())
                        if (editingEntry == null) {
                            labelDraft = ""
                            keyDraft = ""
                            limitDraft = ""
                            onClearModels()
                        }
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
                Text(if (editingEntry != null) "Update API Key" else "Save API Key to Rotation Pool")
            }
        }
    }
}
