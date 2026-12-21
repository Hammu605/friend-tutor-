package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.ChatMessage
import com.example.ui.screens.chat.ChatComposerBar
import com.example.ui.screens.chat.ChatMessageBubble

private val QUICK_STARTERS = listOf(
    "Practice a job interview",
    "Order coffee politely",
    "Check my daily routine",
    "Teach me 3 useful idioms"
)

/**
 * Clean social-messaging style AI Tutor Chat.
 * Every tutor message bubble has its own Listen/Stop and Punjabi Translate button.
 * The top bar only has clearly labeled Auto-Speak and Translate-All toggles.
 */
@Composable
fun ChatScreen(
    messages: List<ChatMessage>,
    isSending: Boolean,
    errorText: String?,
    isMicRecording: Boolean,
    isTranscribing: Boolean,
    autoReadEnabled: Boolean,
    playingTtsKey: String?,
    loadingTtsKey: String?,
    translatingChatId: String?,
    fullChatTranslation: String?,
    isTranslatingFullChat: Boolean,
    onSendMessage: (String) -> Unit,
    onToggleAutoRead: (Boolean) -> Unit,
    onTranslateMessage: (ChatMessage) -> Unit,
    onToggleTranslateAll: () -> Unit,
    onWordTap: (word: String, contextSentence: String) -> Unit,
    onToggleMicAndAutoSend: () -> Unit,
    onCancelMic: () -> Unit,
    onPlayTts: (String, String) -> Unit,
    onBackHome: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBackHome() }

    val context = LocalContext.current
    var draftText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onToggleMicAndAutoSend()
    }

    LaunchedEffect(messages.size, messages.lastOrNull()?.text) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
    ) {
        // Minimal, crystal-clear social top bar (no overlap, clear labels)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RecordVoiceOver,
                                contentDescription = "AI Tutor avatar",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "English Tutor",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF16A34A))
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "Online · Tap any word",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Clearly labeled Auto-Speak chip so it's never confused with per-bubble Listen
                        FilterChip(
                            selected = autoReadEnabled,
                            onClick = { onToggleAutoRead(!autoReadEnabled) },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (autoReadEnabled) {
                                        Icons.AutoMirrored.Rounded.VolumeUp
                                    } else {
                                        Icons.AutoMirrored.Rounded.VolumeOff
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = if (autoReadEnabled) "Auto ON" else "Auto",
                                    maxLines = 1,
                                    softWrap = false,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            modifier = Modifier.testTag("chat_autoread_toggle")
                        )

                        FilterChip(
                            selected = fullChatTranslation != null,
                            onClick = onToggleTranslateAll,
                            enabled = !isTranslatingFullChat,
                            leadingIcon = {
                                if (isTranslatingFullChat) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Translate,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            },
                            label = {
                                Text(
                                    text = if (fullChatTranslation != null) "Hide" else "All ਪੰਜਾਬੀ",
                                    maxLines = 1,
                                    softWrap = false,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            modifier = Modifier.testTag("chat_translate_all_button")
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
            }
        }

        // Collapsible full chat Punjabi translation
        AnimatedVisibility(visible = fullChatTranslation != null) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "ਪੂਰੀ ਚੈਟ (Punjabi)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        TextButton(onClick = onToggleTranslateAll) { Text("Hide") }
                    }
                    Text(
                        text = fullChatTranslation.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }
        }

        if (errorText != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Text(
                    text = errorText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        // Clipped message feed so scrolled bubbles NEVER bleed over the top bar / status bar
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(messages, key = { it.id }) { msg ->
                ChatMessageBubble(
                    message = msg,
                    isPlaying = playingTtsKey == "chat_${msg.id}",
                    isLoadingTts = loadingTtsKey == "chat_${msg.id}",
                    isTranslating = translatingChatId == msg.id,
                    onPlayTts = {
                        if (msg.text.isNotBlank()) onPlayTts("chat_${msg.id}", msg.text)
                    },
                    onTranslate = { onTranslateMessage(msg) },
                    onWordTap = { word -> onWordTap(word, msg.text) }
                )
            }
        }

        // Helpful quick starters on a fresh chat
        AnimatedVisibility(visible = messages.size <= 1 && draftText.isBlank()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(QUICK_STARTERS, key = { it }) { starter ->
                    SuggestionChip(
                        onClick = { onSendMessage(starter) },
                        label = { Text(starter, maxLines = 1, softWrap = false) },
                        modifier = Modifier.testTag("chat_starter_${starter.hashCode()}")
                    )
                }
            }
        }

        ChatComposerBar(
            draftText = draftText,
            onDraftChange = { draftText = it },
            isSending = isSending,
            isMicRecording = isMicRecording,
            isTranscribing = isTranscribing,
            onSendText = {
                val payload = draftText.trim()
                if (payload.isNotEmpty()) {
                    draftText = ""
                    onSendMessage(payload)
                }
            },
            onMicClick = {
                if (isMicRecording) {
                    onToggleMicAndAutoSend()
                } else {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED
                    if (granted) onToggleMicAndAutoSend()
                    else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            onCancelMic = onCancelMic
        )
    }
}
