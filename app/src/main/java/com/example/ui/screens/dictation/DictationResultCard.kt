package com.example.ui.screens.dictation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.DictationCheckResult
import com.example.ui.components.PronounceIconButton

@Composable
fun DictationResultCard(
    result: DictationCheckResult,
    playingTtsKey: String?,
    loadingTtsKey: String?,
    onPlayWord: (String, String) -> Unit,
    onSaveMistakeWord: (String, String) -> Unit
) {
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
                Text(
                    text = "Notebook Review",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "${result.accuracyScore}% accurate",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }

            if (result.summaryFeedback.isNotBlank()) {
                Text(
                    text = result.summaryFeedback,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (result.transcribedHandwriting.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Read from your writing:",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = result.transcribedHandwriting,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            if (result.mistakes.isEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Text(
                        text = "Excellent! No spelling mistakes detected.",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            } else {
                Text(
                    text = "Spelling Fixes (${result.mistakes.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                result.mistakes.forEachIndexed { idx, mistake ->
                    val ttsKey = "mistake_${idx}_${mistake.correctWord}"
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${mistake.writtenWord}  →  ${mistake.correctWord}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                if (mistake.tip.isNotBlank()) {
                                    Text(
                                        text = mistake.tip,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
                                    )
                                }
                            }
                            PronounceIconButton(
                                isLoading = loadingTtsKey == ttsKey,
                                isPlaying = playingTtsKey == ttsKey,
                                onClick = { onPlayWord(ttsKey, mistake.correctWord) },
                                testTag = "mistake_tts_$idx",
                                description = "Listen to ${mistake.correctWord}"
                            )
                            IconButton(
                                onClick = { onSaveMistakeWord(mistake.correctWord, mistake.tip) },
                                modifier = Modifier.testTag("mistake_save_$idx")
                            ) {
                                Icon(
                                    Icons.Rounded.BookmarkAdd,
                                    contentDescription = "Save ${mistake.correctWord}",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            if (result.practiceWords.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Spelling Practice Drill",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                result.practiceWords.forEachIndexed { idx, targetWord ->
                    SpellingPracticeRow(
                        targetWord = targetWord,
                        ttsKey = "drill_${idx}_$targetWord",
                        playingTtsKey = playingTtsKey,
                        loadingTtsKey = loadingTtsKey,
                        onPlay = { onPlayWord("drill_${idx}_$targetWord", targetWord) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SpellingPracticeRow(
    targetWord: String,
    ttsKey: String,
    playingTtsKey: String?,
    loadingTtsKey: String?,
    onPlay: () -> Unit
) {
    var guess by remember(targetWord) { mutableStateOf("") }
    val isCorrect = guess.trim().equals(targetWord.trim(), ignoreCase = true)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isCorrect) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PronounceIconButton(
                isLoading = loadingTtsKey == ttsKey,
                isPlaying = playingTtsKey == ttsKey,
                onClick = onPlay,
                testTag = "drill_play_$targetWord",
                description = "Hear spelling word"
            )
            OutlinedTextField(
                value = guess,
                onValueChange = { guess = it },
                placeholder = { Text("Listen & type spelling...") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            )
            if (isCorrect) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Correct spelling",
                    tint = MaterialTheme.colorScheme.secondary
                )
            }
        }
    }
}
