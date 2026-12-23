package com.example.ui.controllers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import com.example.data.DEFAULT_DICTATION_PASSAGES
import com.example.data.DictationCheckResult
import com.example.data.DictationMode
import com.example.data.DictationPassage
import com.example.data.GeminiTutorService
import com.example.data.TutorRepository
import com.example.data.UiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val TAG = "DictationController"

/**
 * Isolated Dictation & Spelling module (passages, AI generator, handwriting & typed checks).
 */
class DictationController(
    private val scope: CoroutineScope,
    private val aiService: GeminiTutorService,
    private val repository: TutorRepository,
    private val levelProvider: () -> String,
    private val emitEvent: (String) -> Unit
) {
    private val _selectedDictationPassage = MutableStateFlow(DEFAULT_DICTATION_PASSAGES.first())
    val selectedDictationPassage: StateFlow<DictationPassage> = _selectedDictationPassage.asStateFlow()

    private val _dictationLineIndex = MutableStateFlow(0)
    val dictationLineIndex: StateFlow<Int> = _dictationLineIndex.asStateFlow()

    private val _dictationBitmap = MutableStateFlow<Bitmap?>(null)
    val dictationBitmap: StateFlow<Bitmap?> = _dictationBitmap.asStateFlow()

    private val _dictationCheckState = MutableStateFlow<UiState<DictationCheckResult>?>(null)
    val dictationCheckState: StateFlow<UiState<DictationCheckResult>?> = _dictationCheckState.asStateFlow()

    private val _isGeneratingDictation = MutableStateFlow(false)
    val isGeneratingDictation: StateFlow<Boolean> = _isGeneratingDictation.asStateFlow()

    fun selectPassage(passage: DictationPassage) {
        _selectedDictationPassage.value = passage
        _dictationLineIndex.value = 0
        _dictationCheckState.value = null
        _dictationBitmap.value = null
    }

    fun stepLine(delta: Int) {
        val maxIdx = (_selectedDictationPassage.value.lines.size - 1).coerceAtLeast(0)
        _dictationLineIndex.value = (_dictationLineIndex.value + delta).coerceIn(0, maxIdx)
    }

    fun generateFresh(topic: String, mode: DictationMode, wordCount: Int) {
        scope.launch {
            _isGeneratingDictation.value = true
            try {
                val safeTopic = topic.ifBlank { "everyday English" }
                val passage = if (mode == DictationMode.WORDS) {
                    aiService.generateDictationWords(safeTopic, wordCount, levelProvider())
                } else {
                    aiService.generateDictationPassage(safeTopic, levelProvider())
                }
                selectPassage(passage)
                emitEvent("New dictation ready: ${passage.title}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emitEvent(e.localizedMessage ?: "Could not generate dictation.")
            } finally {
                _isGeneratingDictation.value = false
            }
        }
    }

    fun checkHandwrittenPhoto(context: Context, uri: Uri) {
        scope.launch {
            _dictationCheckState.value = UiState.Loading
            try {
                val bitmap = loadScaledBitmapFromUri(context, uri)
                _dictationBitmap.value = bitmap
                val result = aiService.checkDictationCopy(_selectedDictationPassage.value.lines, bitmap, null)
                _dictationCheckState.value = UiState.Success(result)
                saveDictationSession("photo", result.summaryFeedback, result.transcribedHandwriting, result.mistakes.size, result.accuracyScore, 120)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Dictation photo check failed", e)
                _dictationCheckState.value = UiState.Error(e.localizedMessage ?: "Could not check notebook photo.")
            }
        }
    }

    fun checkHandwrittenBitmap(bitmap: Bitmap) {
        scope.launch {
            _dictationCheckState.value = UiState.Loading
            _dictationBitmap.value = bitmap
            try {
                val result = aiService.checkDictationCopy(_selectedDictationPassage.value.lines, bitmap, null)
                _dictationCheckState.value = UiState.Success(result)
                saveDictationSession("photo", result.summaryFeedback, result.transcribedHandwriting, result.mistakes.size, result.accuracyScore, 120)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _dictationCheckState.value = UiState.Error(e.localizedMessage ?: "Could not check notebook photo.")
            }
        }
    }

    fun checkTypedText(typedText: String) {
        if (typedText.isBlank()) return
        scope.launch {
            _dictationCheckState.value = UiState.Loading
            try {
                val result = aiService.checkDictationCopy(_selectedDictationPassage.value.lines, null, typedText.trim())
                _dictationCheckState.value = UiState.Success(result)
                saveDictationSession("transcribe", result.summaryFeedback, typedText.trim(), result.mistakes.size, result.accuracyScore, 90)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _dictationCheckState.value = UiState.Error(e.localizedMessage ?: "Could not check your writing.")
            }
        }
    }

    private suspend fun saveDictationSession(mode: String, summary: String, transcript: String, mistakeCount: Int, score: Int, seconds: Int) {
        repository.saveSession(
            mode = mode,
            title = "Dictation: ${_selectedDictationPassage.value.title}",
            summary = summary.ifBlank { "Spelling check completed." },
            transcript = transcript,
            feedback = "Found $mistakeCount spelling items.",
            durationSeconds = seconds,
            score = score
        )
    }

    companion object {
        fun loadScaledBitmapFromUri(context: Context, uri: Uri): Bitmap {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val maxSide = maxOf(info.size.width, info.size.height)
                    if (maxSide > 1280) {
                        decoder.setTargetSampleSize((maxSide / 1024).coerceAtLeast(1))
                    }
                    decoder.isMutableRequired = true
                }
            } else {
                @Suppress("DEPRECATION")
                MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
            }
        }
    }
}
