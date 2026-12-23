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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.dp
import com.example.data.AiApiKeyEntry
import com.example.data.AiProvider
import com.example.data.ApiKeyStatus
import com.example.data.BuiltInQuotaState
import com.example.data.formatCooldownRemaining
import com.example.ui.components.EditorialBadge

@Composable
fun BuiltInAiCard(
    builtIn: BuiltInQuotaState,
    onToggleEnabled: (Boolean) -> Unit,
    onResetQuota: () -> Unit,
    modifier: Modifier = Modifier
) {
    val usedPct = builtIn.usedPercent
    val remPct = builtIn.remainingPercent
    val cooldownLabel = if (builtIn.status == ApiKeyStatus.QUOTA_HIT || builtIn.status == ApiKeyStatus.ERROR) {
        formatCooldownRemaining(builtIn.exhaustedUntilMs)
    } else null

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier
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
                        StatusPill(builtIn.status)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "App Default (AI Studio)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (usedPct != null && remPct != null) {
                            "$usedPct% used · $remPct% left (${builtIn.usedToday}/${builtIn.dailyLimit}${if (builtIn.limitFromServer) " server limit" else ""})"
                        } else {
                            "${builtIn.usedToday} requests today · ${builtIn.totalUsed} total · Server limit: Auto"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (cooldownLabel != null) {
                        Text(
                            text = cooldownLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                Switch(
                    checked = builtIn.enabled,
                    onCheckedChange = onToggleEnabled,
                    modifier = Modifier.testTag("ai_builtin_enable_switch")
                )
            }

            if (usedPct != null) {
                LinearProgressIndicator(
                    progress = { (usedPct / 100f).coerceIn(0f, 1f) },
                    color = if (usedPct >= 90 || builtIn.status == ApiKeyStatus.QUOTA_HIT) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(50))
                )
            }

            if (!builtIn.lastError.isNullOrBlank()) {
                Text(
                    text = builtIn.lastError,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 3
                )
            }

            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                TextButton(
                    onClick = onResetQuota,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExternalAiKeyCard(
    entry: AiApiKeyEntry,
    rankNumber: Int,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    isTesting: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onTestKey: () -> Unit,
    onCheckCredits: () -> Unit,
    onEdit: () -> Unit,
    onResetQuota: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showRaw by remember(entry.id) { mutableStateOf(false) }
    val usedPct = entry.usedPercent
    val remPct = entry.remainingPercent
    val cooldownLabel = if (entry.status == ApiKeyStatus.QUOTA_HIT || entry.status == ApiKeyStatus.ERROR) {
        formatCooldownRemaining(entry.exhaustedUntilMs)
    } else null

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier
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
                            label = "#$rankNumber ${entry.provider.displayName.uppercase()}",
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
                        IconButton(onClick = { showRaw = !showRaw }) {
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
                    onCheckedChange = onToggleEnabled,
                    modifier = Modifier.testTag("ai_key_enable_${entry.id}")
                )
            }

            Text(
                text = if (usedPct != null && remPct != null) {
                    "$usedPct% used · $remPct% left (${entry.usedToday}/${entry.dailyLimit} today · Total ${entry.totalUsed})"
                } else {
                    "${entry.usedToday} requests today · ${entry.totalUsed} total · Limit: Auto"
                },
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium
            )
            if (cooldownLabel != null) {
                Text(
                    text = cooldownLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.error
                )
            }
            if (usedPct != null) {
                LinearProgressIndicator(
                    progress = { (usedPct / 100f).coerceIn(0f, 1f) },
                    color = if (usedPct >= 90 || entry.status == ApiKeyStatus.QUOTA_HIT) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(50))
                )
            }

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
                    maxLines = 3
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                OutlinedButton(
                    onClick = onTestKey,
                    enabled = !isTesting,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.testTag("ai_key_test_${entry.id}")
                ) {
                    if (isTesting) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text("Test", maxLines = 1, softWrap = false)
                }
                if (entry.provider == AiProvider.OPENROUTER) {
                    OutlinedButton(
                        onClick = onCheckCredits,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.testTag("ai_key_credits_${entry.id}")
                    ) {
                        Text("Check Credits", maxLines = 1, softWrap = false)
                    }
                }
                TextButton(onClick = onResetQuota) {
                    Text("Reset Status", maxLines = 1, softWrap = false)
                }
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag("ai_key_edit_${entry.id}")
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit key")
                }
                if (canMoveUp) {
                    IconButton(onClick = onMoveUp) {
                        Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up")
                    }
                }
                if (canMoveDown) {
                    IconButton(onClick = onMoveDown) {
                        Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down")
                    }
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("ai_key_delete_${entry.id}")
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete key", tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
fun StatusPill(status: ApiKeyStatus) {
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
