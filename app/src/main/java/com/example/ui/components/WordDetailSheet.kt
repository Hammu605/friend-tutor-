package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.SUPPORTED_LANGUAGES
import com.example.data.UiState
import com.example.data.WordLookupResult

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WordDetailSheet(
    state: UiState<WordLookupResult>,
    playingTtsKey: String?,
    loadingTtsKey: String?,
    preferredLanguage: String = "Punjabi",
    contextSentence: String = "",
    onSelectLanguage: (String) -> Unit = {},
    onPlayTts: (String, String) -> Unit,
    onSaveWord: (WordLookupResult) -> Unit,
    onSaveSentence: ((sentence: String, translation: String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    var showLangMenu by remember { mutableStateOf(false) }
    var showCustomInput by remember { mutableStateOf(false) }
    var customLangDraft by remember(preferredLanguage) {
        mutableStateOf(
            if (SUPPORTED_LANGUAGES.any { it.equals(preferredLanguage, ignoreCase = true) }) "" else preferredLanguage
        )
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Quick language switcher row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Meaning Language",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Box {
                    FilterChip(
                        selected = true,
                        onClick = { showLangMenu = true },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Translate,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.ArrowDropDown,
                                contentDescription = "Change meaning language",
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        label = { Text(preferredLanguage, maxLines = 1, softWrap = false) },
                        modifier = Modifier.testTag("lookup_language_chip")
                    )
                    DropdownMenu(
                        expanded = showLangMenu,
                        onDismissRequest = { showLangMenu = false }
                    ) {
                        SUPPORTED_LANGUAGES.forEach { lang ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = lang,
                                        fontWeight = if (lang.equals(preferredLanguage, ignoreCase = true)) {
                                            FontWeight.Bold
                                        } else {
                                            FontWeight.Normal
                                        }
                                    )
                                },
                                onClick = {
                                    showLangMenu = false
                                    showCustomInput = false
                                    onSelectLanguage(lang)
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Custom language...") },
                            onClick = {
                                showLangMenu = false
                                showCustomInput = true
                            }
                        )
                    }
                }
            }

            if (showCustomInput) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = customLangDraft,
                        onValueChange = { customLangDraft = it.take(40) },
                        placeholder = { Text("Enter language...") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("lookup_custom_lang_input")
                    )
                    TextButton(
                        onClick = {
                            val cleaned = customLangDraft.trim()
                            if (cleaned.isNotEmpty()) {
                                showCustomInput = false
                                onSelectLanguage(cleaned)
                            }
                        },
                        enabled = customLangDraft.isNotBlank(),
                        modifier = Modifier.testTag("lookup_custom_lang_apply")
                    ) {
                        Text("Apply")
                    }
                }
            }

            when (state) {
                is UiState.Loading -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("Looking up word & $preferredLanguage meaning...")
                    }
                }
                is UiState.Error -> {
                    Text(
                        text = state.message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 18.dp)
                    )
                }
                is UiState.Success -> {
                    val item = state.data
                    val ttsKey = "lookup_${item.word}"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = item.word,
                                    style = MaterialTheme.typography.headlineLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                EditorialBadge(label = item.partOfSpeech)
                            }
                            if (item.phonetic.isNotBlank()) {
                                Text(
                                    text = item.phonetic,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                        PronounceIconButton(
                            isLoading = loadingTtsKey == ttsKey,
                            isPlaying = playingTtsKey == ttsKey,
                            onClick = { onPlayTts(ttsKey, "${item.word}. ${item.example}") },
                            testTag = "lookup_tts_button",
                            description = "Listen to word pronunciation"
                        )
                    }

                    if (item.translatedMeaning.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = "${item.meaningLanguage} meaning",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = item.translatedMeaning,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }
                    }

                    Text(
                        text = item.englishDefinition,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (item.example.isNotBlank()) {
                        Text(
                            text = "“${item.example}”",
                            style = MaterialTheme.typography.bodyMedium,
                            fontStyle = FontStyle.Italic,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Button(
                        onClick = {
                            onSaveWord(item)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("lookup_save_word_button")
                    ) {
                        Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Save to Word Bank", style = MaterialTheme.typography.titleMedium)
                    }

                    if (contextSentence.isNotBlank() && onSaveSentence != null) {
                        OutlinedButton(
                            onClick = {
                                onSaveSentence(contextSentence, item.translatedMeaning)
                                onDismiss()
                            },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("lookup_save_line_button")
                        ) {
                            Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Save Full Line to Word Bank", maxLines = 1)
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewSpeakerNameDialog(
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val nameState = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Voice Detected!") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "You sound like a new speaker. What is your name so I can save your voice sample and recognize you next time?",
                    style = MaterialTheme.typography.bodyMedium
                )
                androidx.compose.material3.OutlinedTextField(
                    value = nameState.value,
                    onValueChange = { nameState.value = it },
                    label = { Text("Speaker Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("new_speaker_name_input")
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(
                onClick = { onSave(nameState.value.trim()) },
                enabled = nameState.value.isNotBlank(),
                modifier = Modifier.testTag("save_new_speaker_button")
            ) {
                Text("Save Voice")
            }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text("Skip")
            }
        }
    )
}
