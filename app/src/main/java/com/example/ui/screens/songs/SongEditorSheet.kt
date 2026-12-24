package com.example.ui.screens.songs

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.LrclibClient
import com.example.data.LrclibTrackResult
import com.example.data.SongItem
import com.example.data.extractYoutubeVideoId
import com.example.data.formatSongTime
import com.example.ui.components.EditorialBadge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongEditorSheet(
    editingSong: SongItem?,
    onSave: (title: String, audioUriString: String, youtubeVideoId: String, lyricsText: String) -> Unit,
    onDelete: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var useYouTubeSource by remember(editingSong?.id) {
        mutableStateOf(
            when {
                editingSong == null -> true
                editingSong.isYouTubeSong -> true
                else -> false
            }
        )
    }
    var title by remember(editingSong?.id) { mutableStateOf(editingSong?.title.orEmpty()) }
    var audioUriString by remember(editingSong?.id) { mutableStateOf(editingSong?.audioUriString.orEmpty()) }
    var audioDisplayName by remember(editingSong?.id) {
        mutableStateOf(
            editingSong?.audioUriString?.let { resolveAudioDisplayName(context, it) }.orEmpty()
        )
    }
    var youtubeInput by remember(editingSong?.id) {
        mutableStateOf(
            editingSong?.youtubeVideoId?.takeIf { it.isNotBlank() }?.let { "https://youtu.be/$it" }.orEmpty()
        )
    }
    val parsedYoutubeId = remember(youtubeInput) { extractYoutubeVideoId(youtubeInput) }
    var showYouTubeSearch by remember { mutableStateOf(false) }

    var lyricsText by remember(editingSong?.id) { mutableStateOf(editingSong?.lyricsText.orEmpty()) }
    var validationError by remember { mutableStateOf<String?>(null) }

    var lyricsSearchQuery by remember(editingSong?.id) { mutableStateOf(editingSong?.title.orEmpty()) }
    var isSearchingLyrics by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf<List<LrclibTrackResult>>(emptyList()) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var showSearchBox by remember { mutableStateOf(false) }
    var appliedResultBanner by remember { mutableStateOf<String?>(null) }

    fun runLyricsSearch(overrideQuery: String? = null) {
        val query = (overrideQuery ?: lyricsSearchQuery.ifBlank { title }).trim()
        if (query.isEmpty()) {
            showSearchBox = true
            searchError = "Enter a song title or artist name to search LRCLIB."
            searchResults = emptyList()
            return
        }
        lyricsSearchQuery = query
        showSearchBox = true
        isSearchingLyrics = true
        searchError = null
        appliedResultBanner = null
        scope.launch {
            try {
                val found = LrclibClient.searchLyrics(query)
                if (found.isEmpty()) {
                    searchResults = emptyList()
                    searchError = "No lyrics found for \"$query\". Try just the song name and artist."
                } else {
                    searchResults = found.take(5)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                searchResults = emptyList()
                searchError = "Could not reach LRCLIB right now. Check your internet and try again."
            } finally {
                isSearchingLyrics = false
            }
        }
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val displayName = resolveAudioDisplayName(context, uri.toString())
            audioUriString = uri.toString()
            audioDisplayName = displayName
            if (title.isBlank() && displayName.isNotBlank()) {
                title = displayName.substringBeforeLast('.')
            }
            validationError = null
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (editingSong == null) "Add Song & Lyrics" else "Edit Song & Lyrics",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (editingSong != null && onDelete != null) {
                    TextButton(
                        onClick = {
                            onDelete()
                            onDismiss()
                        },
                        modifier = Modifier.testTag("song_editor_delete_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete song",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            // Source Switcher: YouTube Online vs Phone Audio
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = useYouTubeSource,
                    onClick = {
                        useYouTubeSource = true
                        validationError = null
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.PlayCircle,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    label = { Text("YouTube Online", maxLines = 1, softWrap = false) },
                    modifier = Modifier.testTag("song_source_youtube")
                )
                FilterChip(
                    selected = !useYouTubeSource,
                    onClick = {
                        useYouTubeSource = false
                        validationError = null
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.AudioFile,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    label = { Text("Phone Audio", maxLines = 1, softWrap = false) },
                    modifier = Modifier.testTag("song_source_phone")
                )
            }

            if (useYouTubeSource) {
                OutlinedTextField(
                    value = youtubeInput,
                    onValueChange = {
                        youtubeInput = it
                        validationError = null
                    },
                    label = { Text("YouTube URL or Video ID") },
                    placeholder = { Text("https://youtu.be/... or youtube.com/watch?v=...") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("song_youtube_url_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (parsedYoutubeId.isNotBlank()) {
                        EditorialBadge(
                            label = "ID: $parsedYoutubeId",
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    } else if (youtubeInput.isNotBlank()) {
                        Text(
                            text = "Paste a valid YouTube link or 11-char ID",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }

                    OutlinedButton(
                        onClick = { showYouTubeSearch = true },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.testTag("song_find_youtube_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Find on YouTube", maxLines = 1, softWrap = false)
                    }
                }
            } else {
                OutlinedButton(
                    onClick = { audioPickerLauncher.launch(arrayOf("audio/*")) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("song_pick_audio_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AudioFile,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (audioUriString.isBlank()) "Pick Audio File from Phone" else "Change Audio File",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (audioUriString.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Selected: ${audioDisplayName.ifBlank { audioUriString }}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = {
                    title = it
                    if (lyricsSearchQuery.isBlank() || !showSearchBox) {
                        lyricsSearchQuery = it
                    }
                    validationError = null
                },
                label = { Text("Song Title") },
                placeholder = { Text("e.g., Perfect - Ed Sheeran") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("song_title_input")
            )

            FilledTonalButton(
                onClick = { runLyricsSearch(lyricsSearchQuery.ifBlank { title }) },
                enabled = !isSearchingLyrics,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("song_autofind_lyrics_button")
            ) {
                if (isSearchingLyrics) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Searching LRCLIB...")
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Auto-Find Lyrics Online (LRCLIB)", maxLines = 1)
                }
            }

            if (showSearchBox) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = lyricsSearchQuery,
                        onValueChange = {
                            lyricsSearchQuery = it
                            searchError = null
                        },
                        placeholder = { Text("Refine search: title + artist") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { runLyricsSearch() }),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("song_lrclib_query_input")
                    )
                    TextButton(
                        onClick = { runLyricsSearch() },
                        enabled = !isSearchingLyrics && lyricsSearchQuery.isNotBlank(),
                        modifier = Modifier.testTag("song_lrclib_search_go_button")
                    ) {
                        Text("Search")
                    }
                }
            }

            if (!searchError.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = searchError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            if (!appliedResultBanner.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = appliedResultBanner.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            if (searchResults.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Tap a match to fill lyrics:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    searchResults.forEach { result ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(
                                    1.dp,
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                                    RoundedCornerShape(14.dp)
                                )
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    lyricsText = result.bestLyrics
                                    if (title.isBlank()) {
                                        title = "${result.trackName} - ${result.artistName}"
                                    }
                                    appliedResultBanner = if (result.hasSyncedLyrics) {
                                        "Loaded synced lyrics for \"${result.trackName}\"."
                                    } else {
                                        "Loaded plain lyrics for \"${result.trackName}\"."
                                    }
                                    searchResults = emptyList()
                                    searchError = null
                                }
                                .testTag("song_lrclib_result_${result.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 8.dp)
                                ) {
                                    Text(
                                        text = result.trackName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    val meta = buildString {
                                        append(result.artistName)
                                        if (result.durationSec > 0) {
                                            append(" · ")
                                            append(formatSongTime(result.durationSec * 1000L))
                                        }
                                    }
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (result.hasSyncedLyrics) {
                                    EditorialBadge(
                                        label = "Synced",
                                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                } else {
                                    Text(
                                        text = "Plain",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = lyricsText,
                onValueChange = { lyricsText = it },
                label = { Text("Lyrics (Plain or [mm:ss] LRC)") },
                placeholder = {
                    Text("[00:12] I found a love for me\n[00:18] Darling, just dive right in\n\nOr paste plain lyrics without timestamps.")
                },
                minLines = 6,
                maxLines = 12,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("song_lyrics_input")
            )

            Text(
                text = "Tip: Add [mm:ss] before lines (LRC format) to auto-highlight and scroll lyrics in sync with the audio.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (validationError != null) {
                Text(
                    text = validationError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Button(
                onClick = {
                    val savedYtId = if (useYouTubeSource) parsedYoutubeId else ""
                    val savedUri = if (useYouTubeSource) "" else audioUriString
                    if (useYouTubeSource && savedYtId.isBlank()) {
                        validationError = "Please paste a valid YouTube URL or use Find on YouTube."
                    } else if (!useYouTubeSource && savedUri.isBlank()) {
                        validationError = "Please pick an audio file first."
                    } else {
                        val safeTitle = title.trim().ifBlank {
                            if (!useYouTubeSource) {
                                audioDisplayName.substringBeforeLast('.').ifBlank { "Untitled Song" }
                            } else {
                                "YouTube Song"
                            }
                        }
                        onSave(safeTitle, savedUri, savedYtId, lyricsText)
                        onDismiss()
                    }
                },
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("song_save_button")
            ) {
                Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (editingSong == null) "Save Song" else "Update Song")
            }

            Spacer(modifier = Modifier.height(18.dp))
        }
    }

    if (showYouTubeSearch) {
        YouTubeSearchSheet(
            initialQuery = title.ifBlank { lyricsSearchQuery },
            onSelectVideo = { videoId, videoUrl, pageTitle ->
                youtubeInput = videoUrl.ifBlank { "https://youtu.be/$videoId" }
                if (title.isBlank() && pageTitle.isNotBlank()) {
                    title = pageTitle
                }
                if (lyricsSearchQuery.isBlank() && pageTitle.isNotBlank()) {
                    lyricsSearchQuery = pageTitle
                }
                validationError = null
            },
            onDismiss = { showYouTubeSearch = false }
        )
    }
}

private fun resolveAudioDisplayName(context: Context, uriString: String): String {
    return runCatching {
        val uri = Uri.parse(uriString)
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx).orEmpty() else ""
            } else {
                ""
            }
        }.orEmpty()
    }.getOrDefault("")
}
