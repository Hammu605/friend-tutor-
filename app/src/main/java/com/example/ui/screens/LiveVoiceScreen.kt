package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.AVAILABLE_VOICES
import com.example.data.DEFAULT_SCENARIOS
import com.example.data.TutorScenario
import com.example.ui.LiveConnectionState
import com.example.ui.components.LiveWaveformBars

@Composable
fun LiveVoiceScreen(
    liveState: LiveConnectionState,
    liveError: String?,
    elapsedSeconds: Int,
    selectedScenario: TutorScenario,
    preferredVoice: String,
    level: String,
    onSelectScenario: (TutorScenario) -> Unit,
    onSelectVoice: (String) -> Unit,
    onStartCall: () -> Unit,
    onEndCall: () -> Unit,
    onBackHome: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler {
        if (liveState == LiveConnectionState.LIVE || liveState == LiveConnectionState.CONNECTING) {
            onEndCall()
        }
        onBackHome()
    }

    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onStartCall()
    }

    val isActive = liveState == LiveConnectionState.LIVE
    val isConnecting = liveState == LiveConnectionState.CONNECTING

    val infinite = rememberInfiniteTransition(label = "live_orb")
    val pulseScale by infinite.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    val formattedTime = String.format("%02d:%02d", elapsedSeconds / 60, elapsedSeconds % 60)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.onBackground)
    ) {
        // Serene studio dark backdrop using generated acoustic art
        Image(
            painter = painterResource(id = R.drawable.img_voice_studio),
            contentDescription = "Acoustic harmony background",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .alpha(if (isActive) 0.55f else 0.30f)
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.72f),
                            Color.Black.copy(alpha = 0.45f),
                            Color.Black.copy(alpha = 0.88f)
                        )
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Info & Scenario Chips
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.14f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    when (liveState) {
                                        LiveConnectionState.LIVE -> MaterialTheme.colorScheme.secondary
                                        LiveConnectionState.CONNECTING -> MaterialTheme.colorScheme.tertiary
                                        LiveConnectionState.ERROR -> MaterialTheme.colorScheme.error
                                        else -> Color.White.copy(alpha = 0.6f)
                                    }
                                )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = when (liveState) {
                                LiveConnectionState.IDLE -> "Gemini Live • CEFR $level"
                                LiveConnectionState.CONNECTING -> "Connecting studio..."
                                LiveConnectionState.LIVE -> "Live • $formattedTime"
                                LiveConnectionState.MUTED -> "Muted • $formattedTime"
                                LiveConnectionState.ERROR -> "Connection issue"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = selectedScenario.title,
                    style = MaterialTheme.typography.displayMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = selectedScenario.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(14.dp))

                if (!isActive && !isConnecting) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(DEFAULT_SCENARIOS, key = { it.id }) { scenario ->
                            val selected = scenario.id == selectedScenario.id
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectScenario(scenario) },
                                label = { Text(scenario.title) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = Color.White,
                                    containerColor = Color.White.copy(alpha = 0.12f),
                                    labelColor = Color.White.copy(alpha = 0.85f)
                                ),
                                border = null,
                                modifier = Modifier.testTag("live_scenario_${scenario.id}")
                            )
                        }
                    }
                }
            }

            // Center Breathing Harmonic Orb
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(210.dp)
                ) {
                    // Outer halo ring
                    Box(
                        modifier = Modifier
                            .size(196.dp)
                            .scale(if (isActive) pulseScale else 0.96f)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.primary.copy(alpha = if (isActive) 0.42f else 0.18f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                    // Inner tactile circle
                    Box(
                        modifier = Modifier
                            .size(134.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.primary,
                                        MaterialTheme.colorScheme.secondary
                                    )
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        when {
                            isConnecting -> CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(40.dp)
                            )
                            isActive -> LiveWaveformBars(
                                active = true,
                                amplitude = 0.85f,
                                barCount = 5,
                                color = Color.White
                            )
                            else -> Icon(
                                imageVector = Icons.Rounded.RecordVoiceOver,
                                contentDescription = "Live voice orb",
                                tint = Color.White,
                                modifier = Modifier.size(46.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = when (liveState) {
                        LiveConnectionState.IDLE -> "Tap Start Conversation and speak naturally."
                        LiveConnectionState.CONNECTING -> "Opening real-time audio channel..."
                        LiveConnectionState.LIVE -> "Listening and speaking in real time."
                        LiveConnectionState.MUTED -> "Microphone paused."
                        LiveConnectionState.ERROR -> liveError ?: "Unable to connect to live voice."
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (liveState == LiveConnectionState.ERROR) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        Color.White.copy(alpha = 0.88f)
                    },
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }

            // Bottom Voice Selector + Call Action Button
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (!isActive && !isConnecting) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Tutor Voice",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.7f),
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp)
                        ) {
                            items(AVAILABLE_VOICES, key = { it.name }) { voice ->
                                val selected = voice.name == preferredVoice
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSelectVoice(voice.name) },
                                    label = { Text(voice.name) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.secondary,
                                        selectedLabelColor = Color.White,
                                        containerColor = Color.White.copy(alpha = 0.12f),
                                        labelColor = Color.White.copy(alpha = 0.85f)
                                    ),
                                    border = null,
                                    modifier = Modifier.testTag("live_voice_chip_${voice.name}")
                                )
                            }
                        }
                    }
                }

                if (isActive || isConnecting) {
                    Button(
                        onClick = onEndCall,
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(58.dp)
                            .testTag("end_live_call_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CallEnd,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("End & Save Session", style = MaterialTheme.typography.titleMedium)
                    }
                } else {
                    Button(
                        onClick = {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) onStartCall()
                            else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(58.dp)
                            .testTag("start_live_call_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Start Live Conversation", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}
