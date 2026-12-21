package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.AiApiKeyEntry
import com.example.data.AiPoolSnapshot
import com.example.data.AiProvider
import com.example.data.ApiKeyStatus
import com.example.ui.components.EditorialBadge

/**
 * Full-screen AI API Pool & Quota Manager.
 * Add Google Gemini, OpenRouter, Groq, or custom OpenAI-compatible API keys.
 * Automatically rotates to the next key when quota runs out and shows live remaining quota.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiKeysScreen(
    snapshot: AiPoolSnapshot,
    testingKeyId: String?,
    testStatusMessage: String?,
    onToggleAutoRotate: (Boolean) -> Unit,
    onToggleBuiltInEnabled: (Boolean) -> Unit,
    onResetBuiltInQuota: () -> Unit,
    onAddKey: (AiApiKeyEntry) -> Unit,
    onDeleteKey: (String) -> Unit,
    onToggleKeyEnabled: (String, Boolean) -> Unit,
    onMoveKey: (id: String, moveUp: Boolean) -> Unit,
    onResetKeyQuota: (String) -> Unit,
    onTestKey: (AiApiKeyEntry) -> Unit,
    onCheckOpenRouterCredits: (AiApiKeyEntry) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    var showAddForm by remember { mutableStateOf(snapshot.keys.isEmpty()) }
    var selectedProvider by remember { mutableStateOf(AiProvider.GEMINI) }
    var labelDraft by remember { mutableStateOf("") }
    var keyDraft by remember { mutableStateOf("") }
    var modelDraft by remember { mutableStateOf(AiProvider.GEMINI.defaultModel) }
    var baseUrlDraft by remember { mutableStateOf(AiProvider.GEMINI.defaultBaseUrl) }
    var limitDraft by remember { mutableStateOf(AiProvider.GEMINI.defaultDailyLimit.toString()) }
    var revealNewKey by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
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
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("ai_keys_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                        Column {
                            Text(
                                text = "AI API Keys & Quota",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Active: ${snapshot.activeSourceLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { showAddForm = !showAddForm },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .testTag("ai_keys_toggle_add_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (showAddForm) "Hide" else "Add Key", maxLines = 1, softWrap = false)
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Auto-rotation summary banner
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Auto-Switch on Quota Hit",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "If one key finishes quota, the app automatically jumps to the next key and cycles back after cooldown.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                            Switch(
                                checked = snapshot.autoRotateEnabled,
                                onCheckedChange = onToggleAutoRotate,
                                modifier = Modifier.testTag("ai_keys_autorotate_switch")
                            )
                        }
                        if (!snapshot.lastSwitchMessage.isNullOrBlank()) {
                            Text(
                                text = snapshot.lastSwitchMessage,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        if (!testStatusMessage.isNullOrBlank()) {
                            Text(
                                text = testStatusMessage,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // Add new API key card
            item {
                AnimatedVisibility(visible = showAddForm) {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier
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
                                            limitDraft = p.defaultDailyLimit.toString()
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
                                    label = { Text("Daily Quota") },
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
                                        onAddKey(
                                            AiApiKeyEntry(
                                                label = labelDraft.trim().ifBlank { "${selectedProvider.displayName} #${snapshot.keys.size + 1}" },
                                                provider = selectedProvider,
                                                apiKey = cleanKey,
                                                baseUrl = baseUrlDraft.trim().ifBlank { selectedProvider.defaultBaseUrl },
                                                model = modelDraft.trim().ifBlank { selectedProvider.defaultModel },
                                                dailyLimit = limitDraft.toIntOrNull()?.coerceAtLeast(1) ?: selectedProvider.defaultDailyLimit
                                            )
                                        )
                                        labelDraft = ""
                                        keyDraft = ""
                                        showAddForm = false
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
            }

            // Built-in App Default (AI Studio / Firebase) Card (#1 in chain)
            item {
                val b = snapshot.builtIn
                val progress = (b.usedToday.toFloat() / b.dailyLimit.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    EditorialBadge(
                                        label = "#1 BUILT-IN",
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    StatusPill(b.status)
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "App Default (AI Studio)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Used ${b.usedToday} / ${b.dailyLimit} today · ${b.remainingToday} left · Total ${b.totalUsed}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = b.enabled,
                                onCheckedChange = onToggleBuiltInEnabled,
                                modifier = Modifier.testTag("ai_builtin_enable_switch")
                            )
                        }

                        LinearProgressIndicator(
                            progress = { progress },
                            color = if (progress >= 0.9f || b.status == ApiKeyStatus.QUOTA_HIT) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(50))
                        )

                        if (!b.lastError.isNullOrBlank()) {
                            Text(
                                text = b.lastError,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                maxLines = 2
                            )
                        }

                        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                            TextButton(
                                onClick = onResetBuiltInQuota,
                                modifier = Modifier.testTag("ai_builtin_reset_button")
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Reset Status")
                            }
                        }
                    }
                }
            }

            // Saved external keys
            if (snapshot.keys.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No backup API keys added yet. Add Gemini, OpenRouter, Groq, or Custom keys above so LinguaSpark never stops when quota runs out.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            } else {
                itemsIndexed(snapshot.keys, key = { _, e -> e.id }) { index, entry ->
                    var showRaw by remember(entry.id) { mutableStateOf(false) }
                    val progress = (entry.usedToday.toFloat() / entry.dailyLimit.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        EditorialBadge(
                                            label = "#${index + 2} ${entry.provider.displayName.uppercase()}",
                                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                        StatusPill(entry.status)
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = entry.label,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = if (showRaw) entry.apiKey else entry.maskedKey(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        IconButton(
                                            onClick = { showRaw = !showRaw }
                                        ) {
                                            Icon(
                                                imageVector = if (showRaw) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                contentDescription = "Toggle key visibility",
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "Model: ${entry.model}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = entry.enabled,
                                    onCheckedChange = { onToggleKeyEnabled(entry.id, it) },
                                    modifier = Modifier.testTag("ai_key_enable_${entry.id}")
                                )
                            }

                            Text(
                                text = "Used ${entry.usedToday} / ${entry.dailyLimit} today · ${entry.remainingToday} left · Total ${entry.totalUsed}",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                            LinearProgressIndicator(
                                progress = { progress },
                                color = if (progress >= 0.9f || entry.status == ApiKeyStatus.QUOTA_HIT) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(50))
                            )

                            if (!entry.creditInfo.isNullOrBlank()) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Color(0xFF16A34A), modifier = Modifier.size(15.dp))
                                    Text(entry.creditInfo, style = MaterialTheme.typography.labelSmall, color = Color(0xFF16A34A))
                                }
                            }
                            if (!entry.lastError.isNullOrBlank()) {
                                Text(
                                    text = entry.lastError,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                    maxLines = 2
                                )
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onTestKey(entry) },
                                    enabled = testingKeyId != entry.id,
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.testTag("ai_key_test_${entry.id}")
                                ) {
                                    if (testingKeyId == entry.id) {
                                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }
                                    Text("Test", maxLines = 1, softWrap = false)
                                }
                                if (entry.provider == AiProvider.OPENROUTER) {
                                    OutlinedButton(
                                        onClick = { onCheckOpenRouterCredits(entry) },
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier.testTag("ai_key_credits_${entry.id}")
                                    ) {
                                        Text("Check Credits", maxLines = 1, softWrap = false)
                                    }
                                }
                                TextButton(onClick = { onResetKeyQuota(entry.id) }) {
                                    Text("Reset Quota", maxLines = 1, softWrap = false)
                                }
                                if (index > 0) {
                                    IconButton(onClick = { onMoveKey(entry.id, true) }) {
                                        Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up")
                                    }
                                }
                                if (index < snapshot.keys.lastIndex) {
                                    IconButton(onClick = { onMoveKey(entry.id, false) }) {
                                        Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down")
                                    }
                                }
                                IconButton(
                                    onClick = { onDeleteKey(entry.id) },
                                    modifier = Modifier.testTag("ai_key_delete_${entry.id}")
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete key", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun StatusPill(status: ApiKeyStatus) {
    val (bg, fg) = when (status) {
        ApiKeyStatus.ACTIVE -> Color(0xFF16A34A).copy(alpha = 0.16f) to Color(0xFF16A34A)
        ApiKeyStatus.READY -> Color(0xFF0284C7).copy(alpha = 0.16f) to Color(0xFF0284C7)
        ApiKeyStatus.QUOTA_HIT -> Color(0xFFEA580C).copy(alpha = 0.18f) to Color(0xFFEA580C)
        ApiKeyStatus.ERROR -> Color(0xFFDC2626).copy(alpha = 0.16f) to Color(0xFFDC2626)
        ApiKeyStatus.PAUSED -> Color.Gray.copy(alpha = 0.18f) to Color.Gray
    }
    Surface(shape = RoundedCornerShape(50), color = bg) {
        Text(
            text = status.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}
