package com.example.ui.screens.live

import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

private const val TAG = "LiveCameraPreview"
private const val FRAME_INTERVAL_MS = 1800L
private const val MAX_FRAME_DIM_PX = 512
private const val JPEG_QUALITY = 68

/**
 * Isolated CameraX live preview that continuously streams lightweight downscaled JPEG frames
 * to Gemini Live (Gemini Live style real-time vision) without blocking audio.
 */
@Composable
fun LiveCameraPreview(
    useFrontCamera: Boolean,
    onFrameCaptured: (ByteArray) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnFrame by rememberUpdatedState(onFrameCaptured)

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val lastSentAtMs = remember { AtomicLong(0L) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { analysisExecutor.shutdown() }
        }
    }

    DisposableEffect(lifecycleOwner, useFrontCamera) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        var boundProvider: ProcessCameraProvider? = null
        val mainExecutor = ContextCompat.getMainExecutor(context)

        providerFuture.addListener(
            {
                runCatching {
                    val provider = providerFuture.get()
                    boundProvider = provider
                    provider.unbindAll()

                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }

                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                        .build()

                    analysis.setAnalyzer(analysisExecutor) { imageProxy ->
                        processLiveCameraFrame(
                            imageProxy = imageProxy,
                            lastSentAtMs = lastSentAtMs,
                            isFrontCamera = useFrontCamera,
                            onFrame = { bytes -> latestOnFrame(bytes) }
                        )
                    }

                    val selector = if (useFrontCamera) {
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    } else {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    }

                    provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                }.onFailure {
                    Log.w(TAG, "Failed binding live CameraX preview", it)
                }
            },
            mainExecutor
        )

        onDispose {
            runCatching { boundProvider?.unbindAll() }
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier.fillMaxSize()
    )
}

private fun processLiveCameraFrame(
    imageProxy: ImageProxy,
    lastSentAtMs: AtomicLong,
    isFrontCamera: Boolean,
    onFrame: (ByteArray) -> Unit
) {
    try {
        val now = System.currentTimeMillis()
        val prev = lastSentAtMs.get()
        if (now - prev < FRAME_INTERVAL_MS) return
        if (!lastSentAtMs.compareAndSet(prev, now)) return

        val rawBitmap = imageProxy.toBitmap()
        val transformed = transformFrameBitmap(
            source = rawBitmap,
            rotationDegrees = imageProxy.imageInfo.rotationDegrees,
            mirrorHorizontal = isFrontCamera
        )
        val out = ByteArrayOutputStream()
        transformed.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
        if (transformed !== rawBitmap) transformed.recycle()
        rawBitmap.recycle()

        val bytes = out.toByteArray()
        if (bytes.isNotEmpty()) {
            onFrame(bytes)
        }
    } catch (t: Throwable) {
        Log.w(TAG, "Skipping live camera frame", t)
    } finally {
        imageProxy.close()
    }
}

private fun transformFrameBitmap(
    source: Bitmap,
    rotationDegrees: Int,
    mirrorHorizontal: Boolean
): Bitmap {
    val maxDim = maxOf(source.width, source.height).coerceAtLeast(1)
    val scale = if (maxDim > MAX_FRAME_DIM_PX) MAX_FRAME_DIM_PX.toFloat() / maxDim.toFloat() else 1f
    val matrix = Matrix()
    if (scale < 1f) {
        matrix.postScale(scale, scale)
    }
    if (rotationDegrees != 0) {
        matrix.postRotate(rotationDegrees.toFloat())
    }
    if (mirrorHorizontal) {
        matrix.postScale(-1f, 1f)
    }
    return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
}
