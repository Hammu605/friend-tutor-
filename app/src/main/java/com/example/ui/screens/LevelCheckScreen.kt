package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.components.EditorialBadge

private data class LevelQuestion(
    val levelTag: String,
    val prompt: String,
    val options: List<String>,
    val correctIndex: Int
)

private val LEVEL_CHECK_QUESTIONS = listOf(
    LevelQuestion(
        levelTag = "A1",
        prompt = "Choose the correct sentence:",
        options = listOf("She go to work every day.", "She goes to work every day.", "She going work everyday."),
        correctIndex = 1
    ),
    LevelQuestion(
        levelTag = "A2",
        prompt = "Yesterday, we _____ a very nice movie.",
        options = listOf("watch", "watched", "watching"),
        correctIndex = 1
    ),
    LevelQuestion(
        levelTag = "B1",
        prompt = "I have lived in this city _____ 2021.",
        options = listOf("for", "since", "from"),
        correctIndex = 1
    ),
    LevelQuestion(
        levelTag = "B2",
        prompt = "If I _____ more time, I would practice speaking every evening.",
        options = listOf("have", "had", "will have"),
        correctIndex = 1
    ),
    LevelQuestion(
        levelTag = "C1",
        prompt = "Despite _____ exhausted, she delivered a remarkably clear presentation.",
        options = listOf("she was", "being", "to be"),
        correctIndex = 1
    ),
    LevelQuestion(
        levelTag = "C2",
        prompt = "Which phrase sounds most natural for politely softening a disagreement?",
        options = listOf("You are totally wrong.", "I see your point, though I'm not entirely convinced.", "That makes zero sense."),
        correctIndex = 1
    )
)

private fun computeCefrLevel(score: Int): Pair<String, String> = when (score) {
    0, 1 -> "A1" to "Beginner (ਸ਼ੁਰੂਆਤੀ) — Short everyday words & basic sentences."
    2 -> "A2" to "Elementary — Simple daily conversations and past tense."
    3 -> "B1" to "Intermediate — Clear everyday English with confidence."
    4 -> "B2" to "Upper-Intermediate — Smooth work, travel, and opinion sharing."
    5 -> "C1" to "Advanced — Fluent, nuanced, and natural expressions."
    else -> "C2" to "Proficient — Near-native precision and effortless style."
}

/**
 * Dedicated full-screen English Level Check (A1, A2, B1, B2, C1, C2).
 */
@Composable
fun LevelCheckScreen(
    currentLevel: String,
    onApplyLevel: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    var index by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }
    var finished by remember { mutableStateOf(false) }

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
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("level_check_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                    Column {
                        Text(
                            text = "English Level Check",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Current level: CEFR $currentLevel (A1–C2)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (!finished) {
                val q = LEVEL_CHECK_QUESTIONS[index]
                LinearProgressIndicator(
                    progress = { (index + 1f) / LEVEL_CHECK_QUESTIONS.size },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Question ${index + 1} of ${LEVEL_CHECK_QUESTIONS.size}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    EditorialBadge(
                        label = "CEFR ${q.levelTag}",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }

                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = q.prompt,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        q.options.forEachIndexed { optIdx, opt ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f), RoundedCornerShape(14.dp))
                                    .clickable {
                                        if (optIdx == q.correctIndex) score += 1
                                        if (index == LEVEL_CHECK_QUESTIONS.lastIndex) {
                                            finished = true
                                        } else {
                                            index += 1
                                        }
                                    }
                                    .testTag("level_opt_$optIdx")
                            ) {
                                Text(
                                    text = opt,
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                val (detectedLevel, description) = computeCefrLevel(score)
                Card(
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                        Text(
                            text = "Your Estimated Level",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            text = "CEFR $detectedLevel",
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Score: $score / ${LEVEL_CHECK_QUESTIONS.size}",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                Button(
                    onClick = {
                        onApplyLevel(detectedLevel)
                        onBack()
                    },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("level_save_result_button")
                ) {
                    Text("Save CEFR $detectedLevel to My Profile")
                }

                OutlinedButton(
                    onClick = {
                        index = 0
                        score = 0
                        finished = false
                    },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Retake Level Check")
                }
            }
        }
    }
}
