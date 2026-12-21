package com.example.data

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.liveGenerationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "GeminiTutorService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class TutorChatReply(
    val reply: String,
    val correction: String?,
    val naturalUpgrade: String?,
)

data class GeneratedSpeechAudio(
    val bytes: ByteArray,
    val mimeType: String,
)

/**
 * Centralized Firebase AI Logic service powering all LinguaSpark AI capabilities:
 * - Streaming chat tutoring (gemini-4-hydrogen -> gemini-3.5-flash-lite failover)
 * - Image understanding for vocabulary learning (gemini-4-neon)
 * - Expressive Text-to-Speech (gemini-3.8-flash-tts -> gemini-3.8-flash-lite-tts failover)
 * - Audio transcription & pronunciation coaching (gemini-4-hydrogen -> gemini-3.5-flash-lite)
 * - Real-time voice conversations via Live API (gemini-4-live)
 */
class GeminiTutorService {

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    // --- 1. Multi-Turn Streaming English Chat Tutor ---

    private val chatReplySchema = Schema.obj(
        properties = mapOf(
            "reply" to Schema.string(description = "Warm, conversational English tutor response in 1 to 3 sentences, continuing the roleplay or conversation naturally."),
            "correction" to Schema.string(description = "Brief gentle grammar or word-choice tip if the learner made a mistake, or empty string if accurate."),
            "naturalUpgrade" to Schema.string(description = "A more natural native-speaker way to say the learner's message, or empty string if already natural.")
        )
    )

    private fun buildChatModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = chatReplySchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content {
                text(
                    "You are LinguaSpark, an encouraging, articulate English tutor. " +
                        "Respond strictly matching the requested JSON schema. " +
                        "Keep replies warm, concise, and tailored to the learner's CEFR level. " +
                        "Always ask one gentle follow-up question to keep the learner speaking. " +
                        "Only populate correction if there is a genuine grammar or phrasing improvement."
                )
            }
        )

    private val primaryChatModel by lazy {
        buildChatModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackChatModel by lazy {
        buildChatModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    suspend fun sendTutorChatTurn(
        history: List<Content>,
        userMessage: String,
        scenario: TutorScenario,
        level: String,
        onPartialUpdate: (String) -> Unit = {}
    ): TutorChatReply {
        val contextualPrompt =
            "Scenario: ${scenario.title} (${scenario.promptContext}). Learner CEFR level: $level.\n" +
                "Learner says: $userMessage"

        val jsonString = runWithFallback(primaryChatModel, fallbackChatModel) { model ->
            val chat = model.startChat(history = history)
            val buffer = StringBuilder()
            chat.sendMessageStream(contextualPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onPartialUpdate(buffer.toString())
                }
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("Tutor returned an empty response.")
        }

        val json = JSONObject(jsonString)
        val reply = json.optString("reply").trim()
        if (reply.isEmpty()) {
            throw IllegalStateException("Tutor response did not contain a reply.")
        }
        val correction = json.optString("correction").trim().takeIf { it.isNotEmpty() }
        val upgrade = json.optString("naturalUpgrade").trim().takeIf { it.isNotEmpty() }
        return TutorChatReply(reply = reply, correction = correction, naturalUpgrade = upgrade)
    }

    // --- 2. Image Understanding (gemini-4-neon) ---

    private val photoSchema = Schema.obj(
        properties = mapOf(
            "sceneTitle" to Schema.string(description = "Short 2-5 word title describing the scene in the photo."),
            "description" to Schema.string(description = "Clear 2-3 sentence English description tailored to the learner's CEFR level."),
            "naturalSentence" to Schema.string(description = "One expressive native-sounding sentence the learner can practice aloud about this photo."),
            "conversationQuestion" to Schema.string(description = "One engaging English question about this photo to prompt speaking practice."),
            "vocabulary" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "word" to Schema.string(description = "Useful English word or short phrase visible or inspired by the photo."),
                        "phonetic" to Schema.string(description = "IPA phonetic pronunciation, e.g. /ɪˈsprɛs.oʊ/."),
                        "partOfSpeech" to Schema.string(description = "noun, verb, adjective, or phrase"),
                        "definition" to Schema.string(description = "Simple English definition for learners."),
                        "example" to Schema.string(description = "Natural example sentence referencing this scene.")
                    )
                ),
                description = "Exactly 5 useful English vocabulary items inspired by the photo."
            )
        )
    )

    private fun buildPhotoModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = photoSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryPhotoModel by lazy {
        // Explicit user-selected model for image understanding
        buildPhotoModel("gemini-4-neon", ThinkingLevel.LOW)
    }

    private val fallbackPhotoModel by lazy {
        buildPhotoModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    suspend fun analyzePhotoForEnglish(bitmap: Bitmap, level: String): PhotoAnalysisResult {
        val scaledBitmap = scaleBitmapSafely(bitmap, maxDim = 1024)
        val prompt = content {
            image(scaledBitmap)
            text(
                "You are an English tutor helping a $level-level learner build real-world vocabulary from this photo. " +
                    "Identify objects, textures, actions, or mood in the image and return structured JSON matching the schema."
            )
        }

        val jsonString = runWithFallback(primaryPhotoModel, fallbackPhotoModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("Photo analysis returned an empty response.")
        }

        val json = JSONObject(jsonString)
        val vocabArray = json.optJSONArray("vocabulary")
        val vocabItems = buildList {
            if (vocabArray != null) {
                for (i in 0 until vocabArray.length()) {
                    val obj = vocabArray.optJSONObject(i) ?: continue
                    val word = obj.optString("word").trim()
                    if (word.isNotEmpty()) {
                        add(
                            PhotoVocabItem(
                                word = word,
                                phonetic = obj.optString("phonetic").trim(),
                                partOfSpeech = obj.optString("partOfSpeech").trim().ifBlank { "word" },
                                definition = obj.optString("definition").trim(),
                                example = obj.optString("example").trim()
                            )
                        )
                    }
                }
            }
        }
        return PhotoAnalysisResult(
            sceneTitle = json.optString("sceneTitle").trim().ifBlank { "Visual Study Scene" },
            description = json.optString("description").trim(),
            naturalSentence = json.optString("naturalSentence").trim(),
            vocabulary = vocabItems,
            conversationQuestion = json.optString("conversationQuestion").trim()
        )
    }

    private fun scaleBitmapSafely(source: Bitmap, maxDim: Int): Bitmap {
        val width = source.width
        val height = source.height
        if (width <= maxDim && height <= maxDim) return source
        val ratio = maxDim.toFloat() / maxOf(width, height).toFloat()
        val newW = (width * ratio).toInt().coerceAtLeast(1)
        val newH = (height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, newW, newH, true)
    }

    // --- 3. Audio Transcription & Pronunciation Coaching ---

    private val audioCoachingSchema = Schema.obj(
        properties = mapOf(
            "transcript" to Schema.string(description = "Accurate verbatim transcription of the English speech in the audio."),
            "fluencyScore" to Schema.integer(description = "Score from 0 to 100 evaluating clarity, fluency, and grammar."),
            "strengths" to Schema.string(description = "Specific encouraging note about what sounded clear and natural."),
            "grammarTips" to Schema.string(description = "Concise grammar or word-choice feedback, or praise if error-free."),
            "pronunciationTips" to Schema.string(description = "Practical pronunciation, stress, or rhythm advice based on the audio."),
            "naturalVersion" to Schema.string(description = "A polished, natural native-speaker version of what the learner tried to say.")
        )
    )

    private fun buildAudioCoachingModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = audioCoachingSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryAudioModel by lazy {
        buildAudioCoachingModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackAudioModel by lazy {
        buildAudioCoachingModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    suspend fun transcribeAndCoachAudio(
        audioBytes: ByteArray,
        mimeType: String,
        targetPrompt: String?,
        level: String
    ): AudioCoachingResult {
        val promptText = buildString {
            append("Transcribe this English learner's audio accurately verbatim, then coach them at CEFR level $level.")
            if (!targetPrompt.isNullOrBlank()) {
                append("\nPractice prompt: \"$targetPrompt\"")
            }
        }
        val prompt = content {
            part(InlineDataPart(audioBytes, mimeType))
            text(promptText)
        }

        val jsonString = runWithFallback(primaryAudioModel, fallbackAudioModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("Audio transcription returned an empty response.")
        }

        val json = JSONObject(jsonString)
        return AudioCoachingResult(
            transcript = json.optString("transcript").trim().ifBlank { "(No clear English speech detected)" },
            fluencyScore = json.optInt("fluencyScore", 75).coerceIn(0, 100),
            strengths = json.optString("strengths").trim(),
            grammarTips = json.optString("grammarTips").trim(),
            pronunciationTips = json.optString("pronunciationTips").trim(),
            naturalVersion = json.optString("naturalVersion").trim()
        )
    }

    suspend fun transcribeOnly(audioBytes: ByteArray, mimeType: String): String {
        val prompt = content {
            part(InlineDataPart(audioBytes, mimeType))
            text("Return only the exact spoken English transcript from this audio clip, with clean punctuation and no extra commentary.")
        }
        val response = runWithFallback(primaryAudioModelText, fallbackAudioModelText) { model ->
            model.generateContent(prompt)
        }
        return response.text.orEmpty().trim()
    }

    private val primaryAudioModelText by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            }
        )
    }

    private val fallbackAudioModelText by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    // --- 4. Expressive Text-to-Speech (gemini-3.8-flash-tts -> gemini-3.8-flash-lite-tts) ---

    @OptIn(PublicPreviewAPI::class)
    private fun buildTtsModel(modelName: String, voiceName: String): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.AUDIO)
                speechConfig = SpeechConfig(voice = Voice(voiceName))
            }
        )

    suspend fun synthesizeSpeech(
        text: String,
        voiceName: String,
        expressive: Boolean = true
    ): GeneratedSpeechAudio {
        val safeText = text.trim().take(1000)
        require(safeText.isNotEmpty()) { "Nothing to speak." }
        val primaryName = if (expressive) "gemini-3.8-flash-tts" else "gemini-3.8-flash-lite-tts"
        val fallbackName = "gemini-3.8-flash-lite-tts"
        val safeVoice = if (AVAILABLE_VOICES.any { it.name == voiceName }) voiceName else "Kore"

        val primary = buildTtsModel(primaryName, safeVoice)
        val fallback = buildTtsModel(fallbackName, safeVoice)
        val prompt = "Read this aloud naturally, warmly, and clearly as an English tutor:\n$safeText"

        val response = runWithFallback(primary, fallback) { model ->
            model.generateContent(prompt)
        }

        val parts = response.candidates.firstOrNull()?.content?.parts.orEmpty()
        for (part in parts) {
            if (part is InlineDataPart && part.inlineData.isNotEmpty()) {
                return GeneratedSpeechAudio(
                    bytes = part.inlineData,
                    mimeType = part.mimeType
                )
            }
        }
        throw IllegalStateException("TTS model did not return audio bytes.")
    }

    // --- 5. Real-Time Voice Conversation (gemini-4-live via Live API) ---

    @OptIn(PublicPreviewAPI::class)
    suspend fun connectLiveTutorSession(
        voiceName: String,
        scenario: TutorScenario,
        level: String
    ): LiveSession {
        val safeVoice = if (AVAILABLE_VOICES.any { it.name == voiceName }) voiceName else "Kore"
        val liveModel = Firebase.ai.liveModel(
            modelName = "gemini-4-live",
            generationConfig = liveGenerationConfig {
                responseModality = ResponseModality.AUDIO
                speechConfig = SpeechConfig(voice = Voice(safeVoice))
            },
            systemInstruction = content {
                text(
                    "You are LinguaSpark, a warm, real-time English voice tutor. " +
                        "Scenario: ${scenario.title} — ${scenario.promptContext}. " +
                        "Learner CEFR level: $level. " +
                        "Speak clearly at a natural learner-friendly pace in short conversational turns (1 to 3 sentences). " +
                        "Gently model better phrasing if the learner makes an error, then ask an encouraging follow-up question."
                )
            }
        )
        return liveModel.connect()
    }
}
