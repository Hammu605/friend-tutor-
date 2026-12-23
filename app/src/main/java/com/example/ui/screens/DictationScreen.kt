package com.example.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import com.example.data.DEFAULT_DICTATION_PASSAGES
import com.example.data.DEFAULT_WORD_DICTATION_SETS
import com.example.data.DictationCheckResult
import com.example.data.DictationMode
import com.example.data.DictationPassage
import com.example.data.UiState
import com.example.ui.screens.dictation.DictationAudioCard
import com.example.ui.screens.dictation.DictationResultCard
import com.example.ui.screens.dictation.DictationSubmitCard

/**
 * Slim modular coordinator for Single-Word (5 or 10) and Sentence dictation + batch checking.
 */
@Composable
fun DictationScreen(
    selectedPassage: DictationPassage,
    lineIndex: Int,
    playbackSpeed: Float,
    handwritingBitmap: Bitmap?,
    checkState: UiState<DictationCheckResult>?,
    isGeneratingPassage: Boolean,
    playingTtsKey: String?,
    loadingTtsKey: String?,
    onSelectPassage: (DictationPassage) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onStepLine: (Int) -> Unit,
    onGeneratePassage: (topic: String, mode: DictationMode, wordCount: Int) -> Unit,
    onPlayLine: (key: String, text: String) -> Unit,
    onPickPhotoUri: (Uri) -> Unit,
    onCapturedBitmap: (Bitmap) -> Unit,
    onCheckTypedText: (String) -> Unit,
    onSaveMistakeWord: (word: String, tip: String) -> Unit,
    onBackHome: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBackHome() }

    var mode by remember { mutableStateOf(if (selectedPassage.isWordList) DictationMode.WORDS else DictationMode.LINES) }
    var wordCount by remember { mutableIntStateOf(10) }
    var topicDraft by remember { mutableStateOf("") }

    val availableSets = if (mode == DictationMode.WORDS) DEFAULT_WORD_DICTATION_SETS else DEFAULT_DICTATION_PASSAGES

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onBackHome,
                    modifier = Modifier.testTag("dictation_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Column {
                    Text(
                        text = "Dictation & Spelling",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Practice single words or sentences one by one, then check all together.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Mode switcher: Single Words vs Sentences (scrollable single-line row so 10 never wraps)
        item {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(DictationMode.entries, key = { it.name }) { option ->
                    FilterChip(
                        selected = mode == option,
                        onClick = {
                            mode = option
                            val first = if (option == DictationMode.WORDS) {
                                DEFAULT_WORD_DICTATION_SETS.first()
                            } else {
                                DEFAULT_DICTATION_PASSAGES.first()
                            }
                            onSelectPassage(first)
                        },
                        label = { Text(option.label, maxLines = 1, softWrap = false) },
                        modifier = Modifier.testTag("dictation_mode_${option.name.lowercase()}")
                    )
                }
                if (mode == DictationMode.WORDS) {
                    items(listOf(5, 10), key = { "count_$it" }) { count ->
                        FilterChip(
                            selected = wordCount == count,
                            onClick = { wordCount = count },
                            label = { Text("$count words", maxLines = 1, softWrap = false) },
                            modifier = Modifier.testTag("dictation_count_$count")
                        )
                    }
                }
            }
        }

        // Set picker chips
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(availableSets, key = { it.id }) { passage ->
                    FilterChip(
                        selected = passage.id == selectedPassage.id,
                        onClick = { onSelectPassage(passage) },
                        label = { Text(passage.title) },
                        modifier = Modifier.testTag("dictation_passage_${passage.id}")
                    )
                }
            }
        }

        // AI-generate fresh word list or sentences
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = topicDraft,
                    onValueChange = { topicDraft = it },
                    placeholder = { Text("Topic (e.g. travel, farm, job)...") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("dictation_topic_input")
                )
                Button(
                    onClick = { onGeneratePassage(topicDraft.trim(), mode, wordCount) },
                    enabled = !isGeneratingPassage,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .height(52.dp)
                        .testTag("dictation_generate_button")
                ) {
                    if (isGeneratingPassage) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("New")
                    }
                }
            }
        }

        item {
            DictationAudioCard(
                passage = selectedPassage,
                lineIndex = lineIndex,
                playbackSpeed = playbackSpeed,
                playingTtsKey = playingTtsKey,
                loadingTtsKey = loadingTtsKey,
                onSelectSpeed = onSelectSpeed,
                onPlayItem = onPlayLine,
                onStepItem = onStepLine
            )
        }

        item {
            DictationSubmitCard(
                itemCount = selectedPassage.lines.size,
                isWordList = selectedPassage.isWordList,
                handwritingBitmap = handwritingBitmap,
                isChecking = checkState is UiState.Loading,
                onPickPhotoUri = onPickPhotoUri,
                onCapturedBitmap = onCapturedBitmap,
                onCheckAllTyped = onCheckTypedText
            )
        }

        when (checkState) {
            null -> Unit
            is UiState.Loading -> {
                item {
                    Card(
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.height(10.dp))
                            Text("Checking all ${selectedPassage.lines.size} items together...")
                        }
                    }
                }
            }
            is UiState.Error -> {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = checkState.message,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }
            is UiState.Success -> {
                item {
                    DictationResultCard(
                        result = checkState.data,
                        playingTtsKey = playingTtsKey,
                        loadingTtsKey = loadingTtsKey,
                        onPlayWord = onPlayLine,
                        onSaveMistakeWord = onSaveMistakeWord
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}
