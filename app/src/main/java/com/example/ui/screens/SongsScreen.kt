package com.example.ui.screens

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.LyricLine
import com.example.data.SONG_SPEED_OPTIONS
import com.example.data.SongItem
import com.example.data.SongStore
import com.example.data.findActiveLyricIndex
import com.example.data.formatSongSpeed
import com.example.data.formatSongTime
import com.example.data.hasTimestamps
import com.example.data.parseLyrics
import com.example.ui.components.EditorialBadge
import com.example.ui.screens.songs.SongEditorSheet
import com.example.ui.screens.songs.SongLyricsAiSheet
import com.example.ui.screens.songs.YouTubePlayerController
import com.example.ui.screens.songs.YouTubeSongPlayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Song Lyrics Player powered by Android's built-in MediaPlayer.
 * Supports OpenDocument audio files, plain or `[mm:ss]` LRC synced lyrics,
 * speed control (0.75x / 1.0x / 1.25x), seek slider, and tappable word lookup.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SongsScreen(
    preferredLanguage: String = "Punjabi",
    onTranslateLine: suspend (String) -> String = { "" },
    onAskAiAboutLyrics: suspend (title: String, lyrics: String, question: String) -> String = { _, _, _ -> "" },
    onSaveLyricLine: (lineText: String, translation: String) -> Unit = { _, _ -> },
    onWordTap: (word: String, contextSentence: String) -> Unit = { _, _ -> },
    onBackHome: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBackHome() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val songStore = remember(context.applicationContext) { SongStore(context.applicationContext) }
    val songs by songStore.songs.collectAsState()

    var selectedSongId by remember { mutableStateOf<String?>(null) }
    val selectedSong = remember(songs, selectedSongId) {
        songs.firstOrNull { it.id == selectedSongId } ?: songs.firstOrNull()
    }

    var showEditor by remember { mutableStateOf(false) }
    var editingSong by remember { mutableStateOf<SongItem?>(null) }
    var showAiSheet by remember { mutableStateOf(false) }
    var pauseOnWordTap by remember { mutableStateOf(true) }

    val lineTranslations = remember(selectedSong?.id, preferredLanguage) {
        mutableStateMapOf<Int, String>()
    }
    val translatingLineIndexes = remember(selectedSong?.id, preferredLanguage) {
        mutableStateMapOf<Int, Boolean>()
    }
    val savedLineIndexes = remember(selectedSong?.id) {
        mutableStateMapOf<Int, Boolean>()
    }
    var lyricsActionError by remember(selectedSong?.id) { mutableStateOf<String?>(null) }

    // MediaPlayer + YouTube controller state
    val playerHolder = remember { arrayOfNulls<MediaPlayer>(1) }
    val ytController = remember { YouTubePlayerController() }
    var isPrepared by remember { mutableStateOf(false) }
    var isPreparing by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var playbackSpeed by remember(selectedSong?.id) {
        mutableFloatStateOf(selectedSong?.playbackSpeed ?: 1.0f)
    }
    var isSeeking by remember { mutableStateOf(false) }
    var seekSliderMs by remember { mutableLongStateOf(0L) }
    var playerError by remember { mutableStateOf<String?>(null) }

    fun releasePlayer() {
        playerHolder[0]?.let { mp ->
            runCatching { mp.stop() }
            runCatching { mp.reset() }
            runCatching { mp.release() }
        }
        playerHolder[0] = null
        isPrepared = false
        isPreparing = false
        isPlaying = false
    }

    fun applySpeedSafely(mp: MediaPlayer, speed: Float, resumeIfPlaying: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                val params = mp.playbackParams
                params.speed = speed
                mp.playbackParams = params
                if (!resumeIfPlaying) {
                    mp.pause()
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            releasePlayer()
            ytController.release()
        }
    }

    // Prepare selected song audio whenever song ID or source changes
    LaunchedEffect(selectedSong?.id, selectedSong?.audioUriString, selectedSong?.youtubeVideoId) {
        releasePlayer()
        positionMs = 0L
        durationMs = 0L
        seekSliderMs = 0L
        playerError = null

        val song = selectedSong ?: return@LaunchedEffect
        if (song.isYouTubeSong) {
            // YouTubeSongPlayer handles playback & emits onTimeUpdate callbacks
            return@LaunchedEffect
        }
        if (song.audioUriString.isBlank()) return@LaunchedEffect
        isPreparing = true
        val mp = MediaPlayer()
        playerHolder[0] = mp

        try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            mp.setDataSource(context, Uri.parse(song.audioUriString))
            mp.setOnPreparedListener { prepared ->
                if (playerHolder[0] !== prepared) return@setOnPreparedListener
                isPreparing = false
                isPrepared = true
                durationMs = prepared.duration.toLong().coerceAtLeast(0L)
                positionMs = 0L
                playerError = null
            }
            mp.setOnCompletionListener { completed ->
                if (playerHolder[0] !== completed) return@setOnCompletionListener
                isPlaying = false
                positionMs = durationMs
            }
            mp.setOnErrorListener { failed, _, _ ->
                if (playerHolder[0] !== failed) return@setOnErrorListener true
                isPreparing = false
                isPrepared = false
                isPlaying = false
                playerError = "Could not play this audio file. Try picking it again from Edit."
                true
            }
            mp.prepareAsync()
        } catch (e: Exception) {
            releasePlayer()
            playerError = "Audio access unavailable (${e.localizedMessage ?: "file error"}). Re-select the audio file."
        }
    }

    // Smooth progress polling while playing local MediaPlayer
    LaunchedEffect(isPlaying, isPrepared, selectedSong?.id, selectedSong?.isYouTubeSong) {
        while (isPlaying && isPrepared && selectedSong?.isYouTubeSong != true) {
            val mp = playerHolder[0]
            if (mp != null && !isSeeking) {
                runCatching {
                    positionMs = mp.currentPosition.toLong().coerceAtLeast(0L)
                }
            }
            delay(200L)
        }
    }

    val lyricsLines = remember(selectedSong?.lyricsText) {
        parseLyrics(selectedSong?.lyricsText.orEmpty())
    }
    val hasSyncedTimestamps = remember(lyricsLines) { lyricsLines.hasTimestamps() }
    val activeLyricIndex = remember(lyricsLines, positionMs) {
        findActiveLyricIndex(lyricsLines, positionMs)
    }

    val lyricsListState = rememberLazyListState()
    LaunchedEffect(activeLyricIndex) {
        if (hasSyncedTimestamps && activeLyricIndex >= 0 && lyricsLines.isNotEmpty()) {
            val target = (activeLyricIndex - 1).coerceAtLeast(0)
            lyricsListState.animateScrollToItem(target)
        }
    }

    fun togglePlayPause() {
        val mp = playerHolder[0] ?: return
        if (!isPrepared) return
        runCatching {
            if (isPlaying) {
                mp.pause()
                isPlaying = false
            } else {
                if (durationMs > 0 && positionMs >= durationMs - 300L) {
                    mp.seekTo(0)
                    positionMs = 0L
                }
                applySpeedSafely(mp, playbackSpeed, resumeIfPlaying = true)
                mp.start()
                isPlaying = true
            }
        }.onFailure {
            playerError = "Playback failed. Please re-select the audio file."
            isPlaying = false
        }
    }

    fun seekToMs(targetMs: Long) {
        val clamped = if (durationMs > 0L) targetMs.coerceIn(0L, durationMs) else targetMs.coerceAtLeast(0L)
        positionMs = clamped
        if (selectedSong?.isYouTubeSong == true) {
            ytController.seekTo(clamped / 1000.0)
        } else {
            val mp = playerHolder[0]
            if (mp != null && isPrepared) {
                runCatching { mp.seekTo(clamped.toInt()) }
            }
        }
    }

    fun changeSpeed(speed: Float) {
        playbackSpeed = speed
        selectedSong?.let { songStore.updatePlaybackSpeed(it.id, speed) }
        if (selectedSong?.isYouTubeSong == true) {
            ytController.setPlaybackRate(speed)
        } else {
            val mp = playerHolder[0]
            if (mp != null && isPrepared && isPlaying) {
                applySpeedSafely(mp, speed, resumeIfPlaying = true)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Consistent sub-screen header
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(
                            onClick = {
                                releasePlayer()
                                onBackHome()
                            },
                            modifier = Modifier.testTag("songs_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                        Column {
                            Text(
                                text = "Songs & Lyrics",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Listen along · Tap any word for meaning",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Button(
                        onClick = {
                            editingSong = null
                            showEditor = true
                        },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .testTag("songs_add_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
            }
        }

        if (songs.isEmpty()) {
            // Empty state
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                            RoundedCornerShape(24.dp)
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LibraryMusic,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                        Text(
                            text = "Learn English Through Songs",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Add a YouTube song link or pick an audio file from your phone, then auto-find or paste [mm:ss] LRC lyrics. Lyrics highlight automatically as you listen, and you can tap any word for meaning.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = {
                                editingSong = null
                                showEditor = true
                            },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("songs_empty_add_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Add Your First Song")
                        }
                    }
                }
            }
        } else {
            val activeSong = selectedSong ?: songs.first()

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Saved songs switcher strip
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(songs, key = { it.id }) { item ->
                        val isSelected = item.id == activeSong.id
                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedSongId = item.id },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = item.title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier.testTag("song_chip_${item.id}")
                        )
                    }
                }

                // Player Card
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                            RoundedCornerShape(22.dp)
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = activeSong.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (activeSong.isYouTubeSong) {
                                        EditorialBadge(
                                            label = "YOUTUBE",
                                            containerColor = MaterialTheme.colorScheme.errorContainer,
                                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                    if (hasSyncedTimestamps) {
                                        EditorialBadge(
                                            label = "LRC SYNCED",
                                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                        )
                                    } else if (lyricsLines.isNotEmpty()) {
                                        Text(
                                            text = "Plain lyrics",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            IconButton(
                                onClick = {
                                    editingSong = activeSong
                                    showEditor = true
                                },
                                modifier = Modifier.testTag("songs_edit_current_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "Edit song or lyrics",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        if (!playerError.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = playerError.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        if (activeSong.isYouTubeSong) {
                            YouTubeSongPlayer(
                                videoId = activeSong.youtubeVideoId,
                                controller = ytController,
                                playbackSpeed = playbackSpeed,
                                onTimeUpdate = { pos, dur, playing ->
                                    positionMs = pos
                                    if (dur > 0L) durationMs = dur
                                    isPlaying = playing
                                },
                                onPlayerError = { msg -> playerError = msg }
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${formatSongTime(positionMs)} / ${formatSongTime(durationMs)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    SONG_SPEED_OPTIONS.forEach { spd ->
                                        val selected = kotlin.math.abs(playbackSpeed - spd) < 0.02f
                                        FilterChip(
                                            selected = selected,
                                            onClick = { changeSpeed(spd) },
                                            label = {
                                                Text(
                                                    text = formatSongSpeed(spd),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            },
                                            modifier = Modifier.testTag("songs_yt_speed_${formatSongSpeed(spd)}")
                                        )
                                    }
                                }
                            }
                        } else {
                            val displayPos = if (isSeeking) seekSliderMs else positionMs
                            val maxMs = durationMs.coerceAtLeast(1L)

                            Slider(
                                value = displayPos.toFloat().coerceIn(0f, maxMs.toFloat()),
                                onValueChange = {
                                    isSeeking = true
                                    seekSliderMs = it.toLong()
                                },
                                onValueChangeFinished = {
                                    seekToMs(seekSliderMs)
                                    isSeeking = false
                                },
                                valueRange = 0f..maxMs.toFloat(),
                                enabled = isPrepared,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("songs_seek_slider")
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = formatSongTime(displayPos),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = formatSongTime(durationMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            // Playback Controls + Speed chips
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    IconButton(
                                        onClick = { seekToMs(positionMs - 10_000L) },
                                        enabled = isPrepared,
                                        modifier = Modifier.testTag("songs_rewind_10")
                                    ) {
                                        Icon(Icons.Rounded.Replay10, contentDescription = "Back 10 seconds")
                                    }
                                    FilledIconButton(
                                        onClick = { togglePlayPause() },
                                        enabled = isPrepared || isPreparing,
                                        colors = IconButtonDefaults.filledIconButtonColors(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        ),
                                        modifier = Modifier
                                            .size(52.dp)
                                            .testTag("songs_play_pause_button")
                                    ) {
                                        when {
                                            isPreparing -> CircularProgressIndicator(
                                                color = MaterialTheme.colorScheme.onPrimary,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            isPlaying -> Icon(
                                                imageVector = Icons.Rounded.Pause,
                                                contentDescription = "Pause song",
                                                modifier = Modifier.size(28.dp)
                                            )
                                            else -> Icon(
                                                imageVector = Icons.Rounded.PlayArrow,
                                                contentDescription = "Play song",
                                                modifier = Modifier.size(28.dp)
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { seekToMs(positionMs + 10_000L) },
                                        enabled = isPrepared,
                                        modifier = Modifier.testTag("songs_forward_10")
                                    ) {
                                        Icon(Icons.Rounded.Forward10, contentDescription = "Forward 10 seconds")
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    SONG_SPEED_OPTIONS.forEach { spd ->
                                        val selected = kotlin.math.abs(playbackSpeed - spd) < 0.02f
                                        FilterChip(
                                            selected = selected,
                                            onClick = { changeSpeed(spd) },
                                            label = {
                                                Text(
                                                    text = formatSongSpeed(spd),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            },
                                            modifier = Modifier.testTag("songs_speed_${formatSongSpeed(spd)}")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Lyrics Toolbar: Ask AI + Pause-on-tap toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Lyrics (${lyricsLines.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = pauseOnWordTap,
                            onClick = { pauseOnWordTap = !pauseOnWordTap },
                            label = {
                                Text(
                                    text = if (pauseOnWordTap) "Pause on tap" else "Keep playing",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            },
                            modifier = Modifier.testTag("songs_pause_on_tap_chip")
                        )
                        FilledTonalButton(
                            onClick = { showAiSheet = true },
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("songs_ask_ai_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "Ask AI",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                if (!lyricsActionError.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = lyricsActionError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                // Scrollable Lyrics Sheet
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                            RoundedCornerShape(22.dp)
                        )
                ) {
                    if (lyricsLines.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "No lyrics added yet",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                TextButton(
                                    onClick = {
                                        editingSong = activeSong
                                        showEditor = true
                                    },
                                    modifier = Modifier.testTag("songs_add_lyrics_inline_button")
                                ) {
                                    Text("Paste Lyrics")
                                }
                            }
                        }
                    } else {
                        val triggerTranslateLine: (Int, LyricLine) -> Unit = { idx, line ->
                            if (lineTranslations[idx] != null) {
                                lineTranslations.remove(idx)
                            } else if (translatingLineIndexes[idx] != true) {
                                lyricsActionError = null
                                translatingLineIndexes[idx] = true
                                scope.launch {
                                    try {
                                        val translated = onTranslateLine(line.text)
                                        if (translated.isNotBlank()) {
                                            lineTranslations[idx] = translated
                                        }
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        lyricsActionError = e.localizedMessage ?: "Could not translate lyric line."
                                    } finally {
                                        translatingLineIndexes.remove(idx)
                                    }
                                }
                            }
                        }

                        LazyColumn(
                            state = lyricsListState,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(
                                items = lyricsLines,
                                key = { idx, line -> "${activeSong.id}_${idx}_${line.timestampMs ?: -1}" }
                            ) { idx, line ->
                                LyricLineRow(
                                    line = line,
                                    isActive = idx == activeLyricIndex,
                                    preferredLanguage = preferredLanguage,
                                    translatedText = lineTranslations[idx],
                                    isTranslating = translatingLineIndexes[idx] == true,
                                    isSaved = savedLineIndexes[idx] == true,
                                    onSeekToLine = {
                                        line.timestampMs?.let { ts -> seekToMs(ts) }
                                    },
                                    onTranslateLine = { triggerTranslateLine(idx, line) },
                                    onSaveLine = {
                                        savedLineIndexes[idx] = true
                                        onSaveLyricLine(line.text, lineTranslations[idx].orEmpty())
                                    },
                                    onWordTap = { word ->
                                        if (pauseOnWordTap && isPlaying) {
                                            if (activeSong.isYouTubeSong) {
                                                ytController.pause()
                                                isPlaying = false
                                            } else {
                                                playerHolder[0]?.let { mp ->
                                                    runCatching {
                                                        mp.pause()
                                                        isPlaying = false
                                                    }
                                                }
                                            }
                                        }
                                        onWordTap(word, line.text)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAiSheet && selectedSong != null) {
        val activeSong = selectedSong
        SongLyricsAiSheet(
            songTitle = activeSong.title,
            lyricsText = activeSong.lyricsText,
            preferredLanguage = preferredLanguage,
            onAskAi = { question ->
                onAskAiAboutLyrics(activeSong.title, activeSong.lyricsText, question)
            },
            onDismiss = { showAiSheet = false }
        )
    }

    if (showEditor) {
        SongEditorSheet(
            editingSong = editingSong,
            onSave = { title, uriString, youtubeVideoId, lyrics ->
                val target = editingSong?.copy(
                    title = title,
                    audioUriString = uriString,
                    youtubeVideoId = youtubeVideoId,
                    lyricsText = lyrics
                ) ?: SongItem(
                    title = title,
                    audioUriString = uriString,
                    youtubeVideoId = youtubeVideoId,
                    lyricsText = lyrics
                )
                val saved = songStore.upsertSong(target)
                selectedSongId = saved.id
            },
            onDelete = editingSong?.let { toDelete ->
                {
                    if (selectedSongId == toDelete.id) {
                        releasePlayer()
                        ytController.pause()
                        selectedSongId = null
                    }
                    songStore.deleteSong(toDelete.id)
                }
            },
            onDismiss = { showEditor = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun LyricLineRow(
    line: LyricLine,
    isActive: Boolean,
    preferredLanguage: String,
    translatedText: String?,
    isTranslating: Boolean,
    isSaved: Boolean,
    onSeekToLine: () -> Unit,
    onTranslateLine: () -> Unit,
    onSaveLine: () -> Unit,
    onWordTap: (String) -> Unit
) {
    val bgColor by animateColorAsState(
        targetValue = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surface
        },
        label = "lyric_bg"
    )
    val textColor = if (isActive) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val tokens = remember(line.text) {
        line.text.split(Regex("\\s+")).filter { it.isNotBlank() }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .then(
                if (isActive) {
                    Modifier.border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(14.dp)
                    )
                } else Modifier
            )
            .combinedClickable(
                onClick = { if (line.timestampMs != null) onSeekToLine() },
                onLongClick = onTranslateLine
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (line.timestampMs != null) {
                    Text(
                        text = formatSongTime(line.timestampMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isActive) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 2.dp)
                ) {
                    tokens.forEach { token ->
                        Text(
                            text = token,
                            style = if (isActive) {
                                MaterialTheme.typography.titleMedium
                            } else {
                                MaterialTheme.typography.bodyLarge
                            },
                            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                            color = textColor,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onWordTap(token) }
                                .padding(horizontal = 1.dp, vertical = 1.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onTranslateLine,
                    enabled = !isTranslating,
                    modifier = Modifier.testTag("song_translate_line_${line.index}")
                ) {
                    if (isTranslating) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Translate,
                            contentDescription = "Translate line to $preferredLanguage",
                            tint = if (translatedText != null) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onSaveLine,
                    modifier = Modifier.testTag("song_save_line_${line.index}")
                ) {
                    Icon(
                        imageVector = if (isSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = if (isSaved) "Line saved" else "Save line to Word Bank",
                        tint = if (isSaved) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (!translatedText.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.88f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 8.dp)
                ) {
                    Text(
                        text = translatedText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}
