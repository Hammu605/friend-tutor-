package com.example.ui.screens.live

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.LiveTranscriptLine

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LiveCaptionsPanel(
    liveLines: List<LiveTranscriptLine>,
    liveFullPunjabi: String?,
    isTranslatingLive: Boolean,
    preferredLanguage: String = "Punjabi",
    isReplying: Boolean = false,
    inlineError: String? = null,
    onTranslateLine: (LiveTranscriptLine) -> Unit,
    onWordTap: (word: String, contextSentence: String) -> Unit = { _, _ -> },
    onSaveLine: (LiveTranscriptLine) -> Unit = {},
    onToggleTranslateAll: () -> Unit,
    onSendLiveNote: (String) -> Unit,
    isCameraSharing: Boolean = false,
    onFlipCamera: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    var noteInput by remember { mutableStateOf("") }
    var savedLineIds by remember { mutableStateOf(setOf<String>()) }
    val submitNote = {
        val text = noteInput.trim()
        if (text.isNotEmpty()) {
            noteInput = ""
            onSendLiveNote(text)
        }
    }

    LaunchedEffect(liveLines.size, liveLines.lastOrNull()?.text) {
        if (liveLines.isNotEmpty()) {
            listState.animateScrollToItem(liveLines.lastIndex)
        }
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color.Black.copy(alpha = if (isCameraSharing) 0.34f else 0.62f),
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, Color.White.copy(alpha = if (isCameraSharing) 0.28f else 0.20f), RoundedCornerShape(24.dp))
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Live Subtitles",
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isCameraSharing) {
                        IconButton(
                            onClick = onFlipCamera,
                            modifier = Modifier.testTag("live_camera_flip_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Cameraswitch,
                                contentDescription = "Switch front or back camera",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    TextButton(
                        onClick = onToggleTranslateAll,
                        enabled = liveLines.isNotEmpty() && !isTranslatingLive,
                        modifier = Modifier.testTag("live_translate_all_button")
                    ) {
                        if (isTranslatingLive) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(14.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Translate,
                                contentDescription = "Translate full conversation to $preferredLanguage",
                                tint = MaterialTheme.colorScheme.tertiaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (liveFullPunjabi != null) "Hide $preferredLanguage" else "$preferredLanguage All",
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            if (liveFullPunjabi != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.94f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "Full Conversation ($preferredLanguage)",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Text(
                            text = liveFullPunjabi,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            }

            if (liveLines.isEmpty()) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Tap Start Call to begin speaking.\nLive subtitles for both you and the tutor will stream right here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.78f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(liveLines, key = { it.id }) { line ->
                        if (line.isSystemNote) {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = Color.White.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = line.text,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.80f),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (line.fromUser) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.80f)
                                } else {
                                    Color.White.copy(alpha = 0.16f)
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (line.fromUser) "You" else "Tutor",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.80f),
                                            fontWeight = FontWeight.Bold
                                        )
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            val isSaved = line.id in savedLineIds
                                            IconButton(
                                                onClick = {
                                                    savedLineIds = savedLineIds + line.id
                                                    onSaveLine(line)
                                                },
                                                modifier = Modifier.testTag("live_save_line_${line.id}")
                                            ) {
                                                Icon(
                                                    imageVector = if (isSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                                    contentDescription = if (isSaved) "Sentence saved" else "Save sentence to Word Bank",
                                                    tint = if (isSaved) MaterialTheme.colorScheme.tertiaryContainer else Color.White.copy(alpha = 0.85f),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                            IconButton(
                                                onClick = { onTranslateLine(line) },
                                                modifier = Modifier.testTag("live_translate_line_${line.id}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Translate,
                                                    contentDescription = "Translate this line to $preferredLanguage",
                                                    tint = MaterialTheme.colorScheme.tertiaryContainer,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                    val tokens = remember(line.text) {
                                        line.text.split(Regex("\\s+")).filter { it.isNotBlank() }
                                    }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                        modifier = Modifier.padding(end = 8.dp)
                                    ) {
                                        tokens.forEach { token ->
                                            Text(
                                                text = token,
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = Color.White,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .clickable { onWordTap(token, line.text) }
                                                    .padding(horizontal = 1.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                    if (!line.punjabiTranslation.isNullOrBlank()) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = line.punjabiTranslation,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.tertiaryContainer,
                                            modifier = Modifier.padding(end = 8.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (isReplying) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 4.dp)
                ) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Tutor is replying...",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.82f)
                    )
                }
            }

            if (!inlineError.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.92f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = inlineError,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = noteInput,
                    onValueChange = { noteInput = it },
                    placeholder = { Text("Type a message during call...", color = Color.White.copy(alpha = 0.6f)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submitNote() }),
                    shape = RoundedCornerShape(50),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = MaterialTheme.colorScheme.secondary,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.35f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("live_note_input")
                )
                IconButton(
                    onClick = { submitNote() },
                    enabled = noteInput.isNotBlank(),
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = Color.White,
                        disabledContainerColor = Color.White.copy(alpha = 0.14f),
                        disabledContentColor = Color.White.copy(alpha = 0.4f)
                    ),
                    modifier = Modifier.testTag("live_send_note_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Send text to live tutor"
                    )
                }
            }
        }
    }
}
