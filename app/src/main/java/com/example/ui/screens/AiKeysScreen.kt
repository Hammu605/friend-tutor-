package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import com.example.data.AiApiKeyEntry
import com.example.data.AiPoolSnapshot
import com.example.ui.screens.aikeys.AddAiKeyCard
import com.example.ui.screens.aikeys.BuiltInAiCard
import com.example.ui.screens.aikeys.ExternalAiKeyCard

/**
 * Full-screen AI API Pool & Quota Manager coordinator.
 * Delegates form and card UI to modular components inside [com.example.ui.screens.aikeys].
 */
@Composable
fun AiKeysScreen(
    snapshot: AiPoolSnapshot,
    testingKeyId: String?,
    testStatusMessage: String?,
    loadedModels: List<String> = emptyList(),
    isLoadingModels: Boolean = false,
    isTestingDraft: Boolean = false,
    modelsStatus: String? = null,
    onLoadModels: (AiApiKeyEntry) -> Unit = {},
    onTestDraft: (AiApiKeyEntry) -> Unit = {},
    onClearModels: () -> Unit = {},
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
    var editingEntry by remember { mutableStateOf<AiApiKeyEntry?>(null) }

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
                        onClick = {
                            if (showAddForm) {
                                showAddForm = false
                                editingEntry = null
                            } else {
                                editingEntry = null
                                showAddForm = true
                            }
                        },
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
            item {
                val usedPct = snapshot.totalUsedPercent
                val remPct = snapshot.totalRemainingPercent
                val barColor = when {
                    snapshot.readySourcesCount == 0 -> MaterialTheme.colorScheme.error
                    usedPct != null && usedPct >= 90 -> MaterialTheme.colorScheme.error
                    usedPct != null && usedPct >= 65 -> Color(0xFFEA580C)
                    else -> Color(0xFF16A34A)
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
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
                                text = "Live API Usage Today",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (remPct != null) {
                                    "$remPct% Left"
                                } else {
                                    "${snapshot.readySourcesCount}/${snapshot.totalEnabledSources} Ready"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = barColor
                            )
                        }
                        if (usedPct != null) {
                            LinearProgressIndicator(
                                progress = { (usedPct / 100f).coerceIn(0f, 1f) },
                                color = barColor,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(10.dp)
                                    .clip(RoundedCornerShape(50))
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (usedPct != null) {
                                    "$usedPct% Used (${snapshot.totalUsedToday} / ${snapshot.knownTotalDailyLimit})"
                                } else {
                                    "${snapshot.totalUsedToday} calls today · ${snapshot.totalCallsAllTime} total"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (usedPct != null) {
                                    "Server limit"
                                } else {
                                    "Limit: Auto"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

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

            item {
                AnimatedVisibility(visible = showAddForm) {
                    AddAiKeyCard(
                        existingKeyCount = snapshot.keys.size,
                        editingEntry = editingEntry,
                        loadedModels = loadedModels,
                        isLoadingModels = isLoadingModels,
                        isTestingDraft = isTestingDraft,
                        modelsStatus = modelsStatus,
                        onLoadModels = onLoadModels,
                        onTestDraft = onTestDraft,
                        onClearModels = onClearModels,
                        onCancelEdit = {
                            editingEntry = null
                            showAddForm = false
                        },
                        onSaveKey = { entry ->
                            onAddKey(entry)
                            editingEntry = null
                            showAddForm = false
                        }
                    )
                }
            }

            item {
                BuiltInAiCard(
                    builtIn = snapshot.builtIn,
                    onToggleEnabled = onToggleBuiltInEnabled,
                    onResetQuota = onResetBuiltInQuota
                )
            }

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
                    ExternalAiKeyCard(
                        entry = entry,
                        rankNumber = index + 2,
                        canMoveUp = index > 0,
                        canMoveDown = index < snapshot.keys.lastIndex,
                        isTesting = testingKeyId == entry.id,
                        onToggleEnabled = { onToggleKeyEnabled(entry.id, it) },
                        onTestKey = { onTestKey(entry) },
                        onCheckCredits = { onCheckOpenRouterCredits(entry) },
                        onEdit = {
                            editingEntry = entry
                            showAddForm = true
                        },
                        onResetQuota = { onResetKeyQuota(entry.id) },
                        onMoveUp = { onMoveKey(entry.id, true) },
                        onMoveDown = { onMoveKey(entry.id, false) },
                        onDelete = {
                            if (editingEntry?.id == entry.id) {
                                editingEntry = null
                                showAddForm = false
                            }
                            onDeleteKey(entry.id)
                        }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}
