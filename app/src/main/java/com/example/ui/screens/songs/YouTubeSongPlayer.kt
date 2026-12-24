package com.example.ui.screens.songs

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.extractYoutubeVideoId
import java.net.URLEncoder

/**
 * Imperative handle for controlling the embedded YouTube IFrame WebView player from Compose.
 */
class YouTubePlayerController {
    private var webView: WebView? = null
    private var isReady: Boolean = false
    private var pendingRate: Float? = null

    internal fun attach(view: WebView) {
        webView = view
    }

    internal fun markReady() {
        isReady = true
        pendingRate?.let { rate ->
            pendingRate = null
            setPlaybackRate(rate)
        }
    }

    fun play() {
        evalJs("if(window.ytPlayer && ytPlayer.playVideo){ ytPlayer.playVideo(); }")
    }

    fun pause() {
        evalJs("if(window.ytPlayer && ytPlayer.pauseVideo){ ytPlayer.pauseVideo(); }")
    }

    fun seekTo(seconds: Double) {
        val safe = seconds.coerceAtLeast(0.0)
        evalJs("if(window.ytPlayer && ytPlayer.seekTo){ ytPlayer.seekTo($safe, true); }")
    }

    fun setPlaybackRate(speed: Float) {
        val safe = speed.coerceIn(0.25f, 2.0f)
        if (!isReady) {
            pendingRate = safe
            return
        }
        evalJs("if(window.ytPlayer && ytPlayer.setPlaybackRate){ ytPlayer.setPlaybackRate($safe); }")
    }

    fun release() {
        isReady = false
        webView?.let { wv ->
            runCatching {
                wv.stopLoading()
                wv.removeJavascriptInterface(JS_BRIDGE_NAME)
                wv.loadUrl("about:blank")
                wv.destroy()
            }
        }
        webView = null
    }

    private fun evalJs(script: String) {
        webView?.post {
            runCatching { webView?.evaluateJavascript(script, null) }
        }
    }

    companion object {
        const val JS_BRIDGE_NAME = "LinguaYT"
    }
}

/**
 * Compact 16:9 YouTube IFrame Player API embed inside an AndroidView WebView.
 * Requires no YouTube Data API key and no extra Gradle dependencies.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeSongPlayer(
    videoId: String,
    controller: YouTubePlayerController,
    playbackSpeed: Float,
    onTimeUpdate: (positionMs: Long, durationMs: Long, isPlaying: Boolean) -> Unit,
    onPlayerError: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val safeVideoId = remember(videoId) { extractYoutubeVideoId(videoId) }
    val latestOnTimeUpdate by rememberUpdatedState(onTimeUpdate)
    val latestOnError by rememberUpdatedState(onPlayerError)
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    val webViewRef = remember { arrayOfNulls<WebView>(1) }

    LaunchedEffect(playbackSpeed) {
        controller.setPlaybackRate(playbackSpeed)
    }

    DisposableEffect(safeVideoId) {
        onDispose {
            controller.release()
            webViewRef[0] = null
        }
    }

    if (safeVideoId.isBlank()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(16.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Invalid YouTube video ID",
                color = Color.White,
                style = MaterialTheme.typography.bodySmall
            )
        }
        return
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.Black)
            .testTag("youtube_song_player")
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.cacheMode = WebSettings.LOAD_DEFAULT
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean {
                            val host = request?.url?.host?.lowercase().orEmpty()
                            val allowed = host.endsWith("youtube.com") ||
                                host.endsWith("youtube-nocookie.com") ||
                                host.endsWith("googlevideo.com") ||
                                host.endsWith("ytimg.com")
                            return !allowed
                        }
                    }

                    addJavascriptInterface(
                        object {
                            @JavascriptInterface
                            fun onReady() {
                                mainHandler.post { controller.markReady() }
                            }

                            @JavascriptInterface
                            fun onTime(positionMs: Long, durationMs: Long, playing: Boolean) {
                                mainHandler.post {
                                    latestOnTimeUpdate(
                                        positionMs.coerceAtLeast(0L),
                                        durationMs.coerceAtLeast(0L),
                                        playing
                                    )
                                }
                            }

                            @JavascriptInterface
                            fun onError(code: Int) {
                                mainHandler.post {
                                    val msg = when (code) {
                                        101, 150 -> "This video doesn't allow in-app playback. Try another upload of the song."
                                        100 -> "Video not found or removed on YouTube."
                                        else -> "YouTube player error ($code). Check your internet or try another link."
                                    }
                                    latestOnError(msg)
                                }
                            }
                        },
                        YouTubePlayerController.JS_BRIDGE_NAME
                    )

                    controller.attach(this)
                    webViewRef[0] = this
                    loadDataWithBaseURL(
                        "https://www.youtube.com",
                        buildYouTubeIframeHtml(safeVideoId),
                        "text/html",
                        "UTF-8",
                        null
                    )
                }
            },
            update = { view ->
                if (view.tag != safeVideoId) {
                    view.tag = safeVideoId
                    controller.attach(view)
                    view.loadDataWithBaseURL(
                        "https://www.youtube.com",
                        buildYouTubeIframeHtml(safeVideoId),
                        "text/html",
                        "UTF-8",
                        null
                    )
                }
            }
        )
    }
}

private fun buildYouTubeIframeHtml(videoId: String): String = """
<!DOCTYPE html>
<html>
<head>
  <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no"/>
  <style>
    html, body { margin:0; padding:0; width:100%; height:100%; background:#000; overflow:hidden; }
    #player { position:absolute; top:0; left:0; width:100%; height:100%; }
  </style>
</head>
<body>
  <div id="player"></div>
  <script src="https://www.youtube.com/iframe_api"></script>
  <script>
    var ytPlayer = null;
    var timer = null;
    function emitTime(isPlaying) {
      try {
        if (!ytPlayer || !ytPlayer.getCurrentTime) return;
        var pos = Math.round((ytPlayer.getCurrentTime() || 0) * 1000);
        var dur = Math.round((ytPlayer.getDuration() || 0) * 1000);
        LinguaYT.onTime(pos, dur, !!isPlaying);
      } catch (e) {}
    }
    function startPolling() {
      if (timer) return;
      timer = setInterval(function() {
        var playing = false;
        try { playing = ytPlayer && ytPlayer.getPlayerState && ytPlayer.getPlayerState() === 1; } catch(e) {}
        emitTime(playing);
      }, 250);
    }
    function stopPolling() {
      if (timer) { clearInterval(timer); timer = null; }
    }
    function onYouTubeIframeAPIReady() {
      ytPlayer = new YT.Player('player', {
        videoId: '$videoId',
        playerVars: {
          playsinline: 1,
          rel: 0,
          modestbranding: 1,
          enablejsapi: 1,
          origin: 'https://www.youtube.com'
        },
        events: {
          onReady: function() {
            LinguaYT.onReady();
            emitTime(false);
          },
          onStateChange: function(ev) {
            if (ev.data === 1) {
              emitTime(true);
              startPolling();
            } else {
              stopPolling();
              emitTime(false);
            }
          },
          onError: function(ev) {
            stopPolling();
            LinguaYT.onError(ev.data || 0);
          }
        }
      });
    }
  </script>
</body>
</html>
""".trimIndent()

/**
 * Lightweight in-app YouTube search sheet so learners can find a song on YouTube
 * and capture its 11-character video ID with one tap.
 */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YouTubeSearchSheet(
    initialQuery: String,
    onSelectVideo: (videoId: String, videoUrl: String, pageTitle: String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val startUrl = remember(initialQuery) {
        val q = URLEncoder.encode(initialQuery.trim().ifBlank { "english song lyrics" }, "UTF-8")
        "https://m.youtube.com/results?search_query=$q"
    }
    var currentUrl by remember { mutableStateOf(startUrl) }
    var currentTitle by remember { mutableStateOf("") }
    val detectedVideoId = remember(currentUrl) { extractYoutubeVideoId(currentUrl) }
    val webViewHolder = remember { arrayOfNulls<WebView>(1) }

    DisposableEffect(Unit) {
        onDispose {
            webViewHolder[0]?.let { wv ->
                runCatching {
                    wv.stopLoading()
                    wv.loadUrl("about:blank")
                    wv.destroy()
                }
            }
            webViewHolder[0] = null
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(540.dp)
                .padding(horizontal = 12.dp)
                .padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                    Text(
                        text = "Find Song on YouTube",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (detectedVideoId.isNotBlank()) {
                            "Video ready — tap Use This Video below"
                        } else {
                            "Tap a video to capture its link"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (detectedVideoId.isNotBlank()) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("yt_search_close_button")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close YouTube search")
                }
            }

            if (detectedVideoId.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = currentTitle.ifBlank { "ID: $detectedVideoId" },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Button(
                            onClick = {
                                onSelectVideo(detectedVideoId, currentUrl, currentTitle)
                                onDismiss()
                            },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.testTag("yt_search_use_video_button")
                        ) {
                            Text("Use This Video", maxLines = 1)
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            webChromeClient = object : WebChromeClient() {
                                override fun onReceivedTitle(view: WebView?, title: String?) {
                                    currentTitle = title?.removeSuffix(" - YouTube")?.trim().orEmpty()
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                    if (!url.isNullOrBlank()) currentUrl = url
                                }

                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val scheme = request?.url?.scheme?.lowercase().orEmpty()
                                    val host = request?.url?.host?.lowercase().orEmpty()
                                    return !(scheme == "https" && (host.endsWith("youtube.com") || host == "youtu.be"))
                                }
                            }
                            webViewHolder[0] = this
                            loadUrl(startUrl)
                        }
                    }
                )
            }
        }
    }
}
