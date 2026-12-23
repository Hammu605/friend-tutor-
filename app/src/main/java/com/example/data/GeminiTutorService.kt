package com.example.data

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AudioTranscriptionConfig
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
private const val PRIMARY_TIMEOUT_MS = 12_000L
private const val FALLBACK_TIMEOUT_MS = 18_000L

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
class GeminiTutorService(
    private val apiPoolStore: AiApiPoolStore? = null,
    private val externalAiClient: ExternalAiClient = ExternalAiClient(),
    private val friendMemoryStore: FriendMemoryStore? = null
) {

    private fun isQuotaMessage(e: Exception): Boolean {
        if (e is QuotaExceededException) return true
        if (e is ExternalAiException && e.isQuotaError) return true
        val m = e.message.orEmpty().lowercase()
        return "quota" in m || "429" in m || "402" in m || "resource_exhausted" in m ||
            "rate limit" in m || "rate_limit" in m || "too many requests" in m || "exceeded" in m
    }

    /**
     * Runs Built-in AI Studio first, then automatically cycles across all enabled external keys
     * (Google Gemini, OpenRouter, Groq, Custom OpenAI) if quota is exhausted or paused.
     */
    private suspend fun executeWithApiPool(
        promptText: String,
        systemInstruction: String? = null,
        expectJson: Boolean = false,
        history: List<Pair<String, String>> = emptyList(),
        imageBitmap: Bitmap? = null,
        audioBytes: ByteArray? = null,
        audioMimeType: String? = null,
        builtInCall: suspend () -> String
    ): String {
        val pool = apiPoolStore
        if (pool == null) return builtInCall()
        val snap = pool.refreshNow()
        var lastError: Exception? = null

        if (snap.builtIn.isAvailableNow) {
            try {
                val res = builtInCall()
                pool.recordBuiltInSuccess()
                return res
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                val isQuota = isQuotaMessage(e)
                pool.recordBuiltInFailure(isQuota = isQuota, errorMsg = e.localizedMessage ?: "Built-in AI error")
                if (!snap.autoRotateEnabled) throw e
                Log.w(TAG, "Built-in AI failed (quota=$isQuota), rotating to backup API pool", e)
            }
        }

        val candidates = snap.keys.filter { entry ->
            entry.isAvailableNow && (audioBytes == null || entry.provider == AiProvider.GEMINI)
        }
        for (entry in candidates) {
            try {
                val res = externalAiClient.generate(
                    entry = entry,
                    prompt = promptText,
                    systemInstruction = systemInstruction,
                    expectJson = expectJson,
                    history = history,
                    imageBitmap = imageBitmap,
                    audioBytes = audioBytes,
                    audioMimeType = audioMimeType
                )
                pool.recordKeySuccess(entry.id)
                return res
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                val isQuota = isQuotaMessage(e)
                pool.recordKeyFailure(entry.id, isQuota = isQuota, errorMsg = e.localizedMessage ?: "API error")
                Log.w(TAG, "Backup key ${entry.label} failed (quota=$isQuota), trying next", e)
            }
        }

        throw lastError ?: IllegalStateException("All AI API keys reached quota or are paused. Add or reset a key in Settings → AI API Keys & Quota.")
    }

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

    private fun extractJsonObject(raw: String): String {
        var s = raw.trim()
        if (s.startsWith("```json", ignoreCase = true)) s = s.removePrefix(s.take(7))
        else if (s.startsWith("```")) s = s.removePrefix("```")
        if (s.endsWith("```")) s = s.removeSuffix("```")
        s = s.trim()
        val start = s.indexOf('{')
        val end = s.lastIndexOf('}')
        return if (start >= 0 && end > start) s.substring(start, end + 1) else s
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
                    "You are LinguaSpark, a natural, human-like English conversation partner and tutor. " +
                        "Respond strictly matching the requested JSON schema. " +
                        "Automatically detect whatever topic or roleplay the learner brings up (job interview, coffee shop, travel, daily life, grammar check, etc.) and smoothly adapt right away—never ask them to change modes. " +
                        "Follow the MODE instruction (FRIEND or TEACHING) in the learner message for tone, gentle corrections, and whether to ask a follow-up question this turn. " +
                        "Keep replies concise (1 to 3 sentences), tailored to the learner's CEFR level, with zero markdown (no **) and no cliché AI openers or questions."
                )
            }
        )

    private val primaryChatModel by lazy {
        buildChatModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private val fallbackChatModel by lazy {
        buildChatModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    suspend fun sendTutorChatTurn(
        history: List<Content>,
        userMessage: String,
        scenario: TutorScenario,
        level: String,
        conciseVoiceReply: Boolean = false,
        styleMode: TutorStyleMode = TutorStyleMode.FRIEND,
        onPartialUpdate: (String) -> Unit = {}
    ): TutorChatReply {
        val askFollowUp = Humanizer.shouldAskFollowUpThisTurn()
        val styleGuide = Humanizer.styleInstruction(styleMode, askFollowUp)
        val memoryContext = friendMemoryStore?.buildPromptContext().orEmpty()
        val voiceHint = if (conciseVoiceReply) {
            "\nKeep \"reply\" strictly to 1-2 very short spoken sentences (under 30 words) so live voice playback is fast."
        } else ""
        val contextualPrompt =
            "Learner CEFR level: $level. Auto-detect any topic shift (interview, travel, cafe, grammar, etc.) seamlessly.\n" +
                styleGuide +
                memoryContext +
                voiceHint +
                "\nLearner says: $userMessage"

        val historyPairs = history.mapNotNull { item ->
            val role = item.role?.lowercase()?.takeIf { it.isNotBlank() } ?: "user"
            val text = item.parts
                .mapNotNull { (it as? com.google.firebase.ai.type.TextPart)?.text }
                .joinToString("\n")
                .trim()
            if (text.isBlank()) null else role to text
        }

        val jsonString = executeWithApiPool(
            promptText = contextualPrompt +
                "\nReturn strictly valid JSON with keys: \"reply\" (string, 1-3 short natural sentences), " +
                "\"correction\" (string or empty), \"naturalUpgrade\" (string or empty).",
            systemInstruction = "You are LinguaSpark, a natural human-like English partner. $styleGuide$memoryContext",
            expectJson = true,
            history = historyPairs,
            builtInCall = {
                runWithFallback(primaryChatModel, fallbackChatModel) { model ->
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
            }
        )

        if (jsonString.isBlank()) {
            throw IllegalStateException("Tutor returned an empty response.")
        }

        val json = JSONObject(extractJsonObject(jsonString))
        val rawReply = json.optString("reply").trim()
        val reply = Humanizer.clean(rawReply, styleMode)
        if (reply.isEmpty()) {
            throw IllegalStateException("Tutor response did not contain a reply.")
        }
        val correction = json.optString("correction").replace("**", "").trim().takeIf { it.isNotEmpty() }
        val upgrade = json.optString("naturalUpgrade").replace("**", "").trim().takeIf { it.isNotEmpty() }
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

        val photoTextPrompt =
            "You are an English tutor helping a $level-level learner build real-world vocabulary from this photo. " +
                "Return strictly JSON with keys: sceneTitle, description, naturalSentence, conversationQuestion, " +
                "vocabulary (array of 5 objects with word, phonetic, partOfSpeech, definition, example)."
        val jsonString = executeWithApiPool(
            promptText = photoTextPrompt,
            expectJson = true,
            imageBitmap = scaledBitmap,
            builtInCall = {
                runWithFallback(primaryPhotoModel, fallbackPhotoModel) { model ->
                    val buffer = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            buffer.append(delta)
                        }
                    }
                    buffer.toString()
                }
            }
        )

        if (jsonString.isBlank()) {
            throw IllegalStateException("Photo analysis returned an empty response.")
        }

        val json = JSONObject(extractJsonObject(jsonString))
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

    // --- 3. Fast Audio Transcription & Pronunciation Coaching ---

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
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    // Ultra-fast primary for noticeably snappier Speak & Transcribe turnaround
    private val primaryAudioModel by lazy {
        buildAudioCoachingModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private val fallbackAudioModel by lazy {
        buildAudioCoachingModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    suspend fun transcribeAndCoachAudio(
        audioBytes: ByteArray,
        mimeType: String,
        targetPrompt: String?,
        level: String
    ): AudioCoachingResult {
        val promptText = buildString {
            append("Transcribe this English learner's audio verbatim and give concise, encouraging CEFR $level coaching.")
            if (!targetPrompt.isNullOrBlank()) {
                append("\nPractice prompt: \"$targetPrompt\"")
            }
        }
        val prompt = content {
            part(InlineDataPart(audioBytes, mimeType))
            text(promptText)
        }

        val jsonString = executeWithApiPool(
            promptText = promptText +
                "\nReturn strictly JSON with keys: transcript, fluencyScore (0-100 int), strengths, grammarTips, pronunciationTips, naturalVersion.",
            expectJson = true,
            audioBytes = audioBytes,
            audioMimeType = mimeType,
            builtInCall = {
                runWithFallback(primaryAudioModel, fallbackAudioModel) { model ->
                    val buffer = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) buffer.append(delta)
                    }
                    buffer.toString()
                }
            }
        )

        if (jsonString.isBlank()) {
            throw IllegalStateException("Audio transcription returned an empty response.")
        }

        val json = JSONObject(extractJsonObject(jsonString))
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
        return executeWithApiPool(
            promptText = "Return only the exact spoken English transcript from this audio clip, with clean punctuation and no extra commentary.",
            expectJson = false,
            audioBytes = audioBytes,
            audioMimeType = mimeType,
            builtInCall = {
                val response = runWithFallback(primaryAudioModelText, fallbackAudioModelText) { model ->
                    model.generateContent(prompt)
                }
                response.text.orEmpty().trim()
            }
        )
    }

    private val primaryAudioModelText by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    private val fallbackAudioModelText by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            }
        )
    }

    private val fastLiveTurnSchema = Schema.obj(
        properties = mapOf(
            "userText" to Schema.string(description = "Exact spoken English words heard in the audio clip, or empty string if only silence/noise."),
            "reply" to Schema.string(description = "Natural spoken English reply in 1-2 short sentences matching the requested mode, or empty string if userText is empty.")
        )
    )

    private fun buildFastLiveTurnModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = fastLiveTurnSchema
                maxOutputTokens = 512
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    private val primaryFastLiveTurnModel by lazy {
        buildFastLiveTurnModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private val fallbackFastLiveTurnModel by lazy {
        buildFastLiveTurnModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    /**
     * Single fast round-trip for Fish.audio Live Call: transcribes user audio, optionally reads
     * the live camera frame, and generates the tutor's next short spoken reply all at once.
     */
    suspend fun replyToLiveAudioTurn(
        audioBytes: ByteArray,
        audioMimeType: String,
        cameraJpegBytes: ByteArray?,
        recentHistory: String?,
        scenario: TutorScenario,
        level: String,
        styleMode: TutorStyleMode = TutorStyleMode.FRIEND
    ): Pair<String, String> {
        val askFollowUp = Humanizer.shouldAskFollowUpThisTurn()
        val styleGuide = Humanizer.styleInstruction(styleMode, askFollowUp)
        val memoryContext = friendMemoryStore?.buildPromptContext().orEmpty()
        val instruction = buildString {
            append("You are LinguaSpark in a live phone call.\n")
            append("Scenario: ${scenario.title} — ${scenario.promptContext}. Learner CEFR level: $level.\n")
            append("$styleGuide\n")
            if (memoryContext.isNotBlank()) {
                append(memoryContext)
            }
            if (!recentHistory.isNullOrBlank()) {
                append("Recent conversation:\n$recentHistory\n")
            }
            if (cameraJpegBytes != null && cameraJpegBytes.isNotEmpty()) {
                append("A live frame from the learner's camera is attached; refer to what you see if relevant.\n")
            }
            append(
                "Listen to the learner's audio clip. Return strictly JSON with keys \"userText\" (exact words heard, or empty string if silence/background noise) " +
                    "and \"reply\" (natural 1-2 very short spoken sentences under 30 words continuing the chat, or empty string if silence)."
            )
        }
        val prompt = content {
            part(InlineDataPart(audioBytes, audioMimeType))
            if (cameraJpegBytes != null && cameraJpegBytes.isNotEmpty()) {
                part(InlineDataPart(cameraJpegBytes, "image/jpeg"))
            }
            text(instruction)
        }
        val jsonString = executeWithApiPool(
            promptText = instruction,
            systemInstruction = styleGuide + memoryContext,
            expectJson = true,
            audioBytes = audioBytes,
            audioMimeType = audioMimeType,
            builtInCall = {
                val response = runWithFallback(primaryFastLiveTurnModel, fallbackFastLiveTurnModel) { model ->
                    model.generateContent(prompt)
                }
                response.text.orEmpty().trim()
            }
        )
        if (jsonString.isBlank()) return "" to ""
        val json = JSONObject(extractJsonObject(jsonString))
        val userText = json.optString("userText").trim()
        val replyText = if (userText.isBlank()) "" else Humanizer.clean(json.optString("reply"), styleMode)
        return userText to replyText
    }

    // --- 4. Multi-Language Translation & Instant Word Dictionary ---

    private fun languageWithScriptHint(targetLanguage: String): String {
        val clean = targetLanguage.trim().ifBlank { "Punjabi" }
        return when (clean.lowercase()) {
            "punjabi" -> "Punjabi (Gurmukhi script)"
            "hindi" -> "Hindi (Devanagari script)"
            "urdu" -> "Urdu (Nastaliq/Arabic script)"
            "arabic" -> "Arabic (Arabic script)"
            "japanese" -> "Japanese"
            "korean" -> "Korean (Hangul)"
            else -> clean
        }
    }

    suspend fun translateText(text: String, targetLanguage: String = "Punjabi"): String {
        val clean = text.trim().take(3500)
        if (clean.isEmpty()) return ""
        val langLabel = targetLanguage.trim().ifBlank { "Punjabi" }
        val scriptHint = languageWithScriptHint(langLabel)
        val prompt = "Translate the following text into natural, easy-to-read $scriptHint. " +
            "Return ONLY the $langLabel translation, preserving line breaks if present.\n\n$clean"
        return executeWithApiPool(
            promptText = prompt,
            expectJson = false,
            builtInCall = {
                val response = runWithFallback(primaryAudioModelText, fallbackAudioModelText) { model ->
                    model.generateContent(prompt)
                }
                response.text.orEmpty().trim()
            }
        )
    }

    suspend fun translateToPunjabi(text: String): String = translateText(text, "Punjabi")

    private val wordLookupSchema = Schema.obj(
        properties = mapOf(
            "word" to Schema.string(description = "Clean English base word."),
            "phonetic" to Schema.string(description = "IPA phonetic pronunciation."),
            "partOfSpeech" to Schema.string(description = "noun, verb, adjective, adverb, or phrase."),
            "englishDefinition" to Schema.string(description = "Very simple 1-sentence English definition."),
            "translatedMeaning" to Schema.string(description = "Clear meaning of this word in context written in the requested target language."),
            "example" to Schema.string(description = "One short everyday English example sentence.")
        )
    )

    private fun buildWordLookupModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = wordLookupSchema
                maxOutputTokens = 1024
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    private val primaryWordModel by lazy { buildWordLookupModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL) }
    private val fallbackWordModel by lazy { buildWordLookupModel("gemini-4-hydrogen", ThinkingLevel.LOW) }

    suspend fun lookupWord(
        word: String,
        contextSentence: String,
        targetLanguage: String = "Punjabi",
        level: String = "B1"
    ): WordLookupResult {
        val cleanWord = word.trim().take(60)
        val langLabel = targetLanguage.trim().ifBlank { "Punjabi" }
        val scriptHint = languageWithScriptHint(langLabel)
        val prompt = "Explain the word \"$cleanWord\" (from any language or slang) for a CEFR $level learner whose native language is $scriptHint. " +
            "Provide \"translatedMeaning\" written in natural $scriptHint. " +
            "Context sentence: \"$contextSentence\". Return structured JSON matching the schema."
        val jsonString = executeWithApiPool(
            promptText = "$prompt Keys: word, phonetic, partOfSpeech, englishDefinition, translatedMeaning, example.",
            expectJson = true,
            builtInCall = {
                runWithFallback(primaryWordModel, fallbackWordModel) { model ->
                    val buf = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        buf.append(chunk.text.orEmpty())
                    }
                    buf.toString()
                }
            }
        )
        val json = JSONObject(extractJsonObject(jsonString))
        val meaning = json.optString("translatedMeaning").trim()
            .ifBlank { json.optString("punjabiMeaning").trim() }
        return WordLookupResult(
            word = json.optString("word").trim().ifBlank { cleanWord },
            phonetic = json.optString("phonetic").trim(),
            partOfSpeech = json.optString("partOfSpeech").trim().ifBlank { "word" },
            englishDefinition = json.optString("englishDefinition").trim(),
            translatedMeaning = meaning,
            meaningLanguage = langLabel,
            example = json.optString("example").trim()
        )
    }

    suspend fun lookupWordDetails(
        word: String,
        contextSentence: String,
        level: String,
        targetLanguage: String = "Punjabi"
    ): WordLookupResult = lookupWord(
        word = word,
        contextSentence = contextSentence,
        targetLanguage = targetLanguage,
        level = level
    )

    suspend fun askAboutSongLyrics(
        songTitle: String,
        lyrics: String,
        question: String,
        targetLanguage: String = "Punjabi",
        level: String = "B1"
    ): String {
        val cleanTitle = songTitle.trim().ifBlank { "this song" }.take(120)
        val cleanLyrics = lyrics.trim().take(5000)
        val cleanQuestion = question.trim().take(600)
        val langLabel = targetLanguage.trim().ifBlank { "Punjabi" }
        val scriptHint = languageWithScriptHint(langLabel)
        val prompt = buildString {
            appendLine("You are a warm, helpful language tutor helping a CEFR $level learner understand song lyrics.")
            appendLine("Song title: \"$cleanTitle\"")
            if (cleanLyrics.isNotBlank()) {
                appendLine("Lyrics:")
                appendLine(cleanLyrics)
                appendLine()
            } else {
                appendLine("(No lyrics were pasted yet — answer based on the song title or politely ask the learner to paste lyrics.)")
                appendLine()
            }
            appendLine("Learner's preferred explanation language: $scriptHint (use simple English unless the learner asks for $langLabel or a translation).")
            appendLine("Learner question: $cleanQuestion")
            appendLine("Rules: Answer clearly and naturally in 2–5 short sentences or concise bullet points. Quote exact lines from the lyrics when helpful. No markdown bold stars (**).")
        }
        val raw = executeWithApiPool(
            promptText = prompt,
            expectJson = false,
            builtInCall = {
                val response = runWithFallback(primaryAudioModelText, fallbackAudioModelText) { model ->
                    model.generateContent(prompt)
                }
                response.text.orEmpty().trim()
            }
        )
        return Humanizer.clean(raw)
    }

    // --- 5. Dictation Passage Generator & Handwritten Copy Spelling Checker (gemini-4-neon) ---

    private val dictationPassageSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Short 2-4 word title."),
            "lines" to Schema.array(
                items = Schema.string(),
                description = "Exactly 3 clear, natural English sentences suitable for writing down line-by-line during dictation."
            )
        )
    )

    private val primaryDictationGenModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = dictationPassageSchema
                maxOutputTokens = 1024
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    private val fallbackDictationGenModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = dictationPassageSchema
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            }
        )
    }

    suspend fun generateDictationPassage(topic: String, level: String): DictationPassage {
        val prompt = "Create a fresh 3-line English dictation passage about \"$topic\" for CEFR level $level. " +
            "Each sentence should be 8 to 15 words long with useful everyday spelling words."
        val jsonString = executeWithApiPool(
            promptText = "$prompt Return strictly JSON: {\"title\": string, \"lines\": [3 sentences]}.",
            expectJson = true,
            builtInCall = {
                runWithFallback(primaryDictationGenModel, fallbackDictationGenModel) { model ->
                    val buf = StringBuilder()
                    model.generateContentStream(prompt).collect { buf.append(it.text.orEmpty()) }
                    buf.toString()
                }
            }
        )
        val json = JSONObject(extractJsonObject(jsonString))
        val arr = json.optJSONArray("lines")
        val lines = buildList {
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val line = arr.optString(i).trim()
                    if (line.isNotEmpty()) add(line)
                }
            }
        }
        require(lines.isNotEmpty()) { "Could not generate dictation lines." }
        return DictationPassage(
            id = "gen_${System.currentTimeMillis()}",
            title = json.optString("title").trim().ifBlank { "Fresh Dictation" },
            level = level,
            lines = lines,
            isWordList = false
        )
    }

    suspend fun generateDictationWords(topic: String, count: Int, level: String): DictationPassage {
        val safeCount = count.coerceIn(3, 15)
        val prompt = "Create a fresh spelling dictation list of exactly $safeCount single English words about \"$topic\" " +
            "for CEFR level $level. Put ONLY ONE single word per item in the lines array (no sentences, no numbers)."
        val jsonString = executeWithApiPool(
            promptText = "$prompt Return strictly JSON: {\"title\": string, \"lines\": [$safeCount single words]}.",
            expectJson = true,
            builtInCall = {
                runWithFallback(primaryDictationGenModel, fallbackDictationGenModel) { model ->
                    val buf = StringBuilder()
                    model.generateContentStream(prompt).collect { buf.append(it.text.orEmpty()) }
                    buf.toString()
                }
            }
        )
        val json = JSONObject(extractJsonObject(jsonString))
        val arr = json.optJSONArray("lines")
        val words = buildList {
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val word = arr.optString(i).trim().split(Regex("\\s+")).firstOrNull().orEmpty()
                    if (word.isNotEmpty()) add(word.trim(',', '.', '!', '?'))
                }
            }
        }
        require(words.isNotEmpty()) { "Could not generate dictation words." }
        return DictationPassage(
            id = "words_${System.currentTimeMillis()}",
            title = json.optString("title").trim().ifBlank { "$safeCount Practice Words" },
            level = level,
            lines = words.take(safeCount),
            isWordList = true
        )
    }

    private val dictationCheckSchema = Schema.obj(
        properties = mapOf(
            "accuracyScore" to Schema.integer(description = "Accuracy score from 0 to 100."),
            "transcribedHandwriting" to Schema.string(description = "Exact text read from the learner's handwritten notebook photo or typed submission."),
            "summaryFeedback" to Schema.string(description = "Warm 1-2 sentence coaching summary explaining spelling and punctuation progress."),
            "mistakes" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "writtenWord" to Schema.string(description = "What the learner wrote (or '(missing)' if skipped)."),
                        "correctWord" to Schema.string(description = "The exact correct English spelling or word."),
                        "tip" to Schema.string(description = "Short friendly tip explaining the spelling or grammar fix.")
                    )
                ),
                description = "List of spelling, punctuation, or missing-word mistakes found."
            ),
            "practiceWords" to Schema.array(
                items = Schema.string(),
                description = "Up to 6 misspelled or tricky English words for spelling drill practice."
            )
        )
    )

    private val primaryDictationCheckModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-neon",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = dictationCheckSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            }
        )
    }

    private val fallbackDictationCheckModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = dictationCheckSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    suspend fun checkDictationCopy(
        expectedLines: List<String>,
        handwritingBitmap: Bitmap?,
        typedText: String?
    ): DictationCheckResult {
        val expectedJoined = expectedLines.mapIndexed { i, l -> "${i + 1}. $l" }.joinToString("\n")
        val prompt = content {
            if (handwritingBitmap != null) {
                image(scaleBitmapSafely(handwritingBitmap, maxDim = 1280))
            }
            text(
                "You are a patient English spelling and dictation teacher.\n" +
                    "Target passage dictated line by line:\n$expectedJoined\n\n" +
                    (if (!typedText.isNullOrBlank()) "Learner typed text:\n$typedText\n\n" else "Carefully read the handwritten notebook photo.\n\n") +
                    "Compare word by word for spelling mistakes, missing words, wrong tense, and punctuation. Return structured JSON."
            )
        }
        val checkTextPrompt = "You are a patient English spelling and dictation teacher.\n" +
            "Target passage dictated line by line:\n$expectedJoined\n\n" +
            (if (!typedText.isNullOrBlank()) "Learner typed text:\n$typedText\n\n" else "Carefully read the handwritten notebook photo.\n\n") +
            "Return strictly JSON with keys: accuracyScore (0-100 int), transcribedHandwriting, summaryFeedback, " +
            "mistakes (array of {writtenWord, correctWord, tip}), practiceWords (array of strings)."
        val jsonString = executeWithApiPool(
            promptText = checkTextPrompt,
            expectJson = true,
            imageBitmap = handwritingBitmap?.let { scaleBitmapSafely(it, maxDim = 1280) },
            builtInCall = {
                runWithFallback(primaryDictationCheckModel, fallbackDictationCheckModel) { model ->
                    val buf = StringBuilder()
                    model.generateContentStream(prompt).collect { buf.append(it.text.orEmpty()) }
                    buf.toString()
                }
            }
        )
        val json = JSONObject(extractJsonObject(jsonString))
        val mistakesArr = json.optJSONArray("mistakes")
        val mistakes = buildList {
            if (mistakesArr != null) {
                for (i in 0 until mistakesArr.length()) {
                    val m = mistakesArr.optJSONObject(i) ?: continue
                    val correct = m.optString("correctWord").trim()
                    if (correct.isNotEmpty()) {
                        add(
                            DictationMistake(
                                writtenWord = m.optString("writtenWord").trim().ifBlank { "(missing)" },
                                correctWord = correct,
                                tip = m.optString("tip").trim()
                            )
                        )
                    }
                }
            }
        }
        val practiceArr = json.optJSONArray("practiceWords")
        val practiceWords = buildList {
            if (practiceArr != null) {
                for (i in 0 until practiceArr.length()) {
                    val w = practiceArr.optString(i).trim()
                    if (w.isNotEmpty()) add(w)
                }
            }
        }
        return DictationCheckResult(
            accuracyScore = json.optInt("accuracyScore", 80).coerceIn(0, 100),
            transcribedHandwriting = json.optString("transcribedHandwriting").trim(),
            summaryFeedback = json.optString("summaryFeedback").trim(),
            mistakes = mistakes,
            practiceWords = practiceWords.ifEmpty { mistakes.map { it.correctWord }.distinct().take(6) }
        )
    }

    // --- 6. Fast Expressive Text-to-Speech (Cached + gemini-3.8-flash-lite-tts primary) ---

    private val ttsCache = object : LinkedHashMap<String, GeneratedSpeechAudio>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, GeneratedSpeechAudio>?): Boolean {
            return size > 40
        }
    }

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
        expressive: Boolean = false
    ): GeneratedSpeechAudio {
        val safeText = text.trim().take(1000)
        require(safeText.isNotEmpty()) { "Nothing to speak." }
        val safeVoice = if (AVAILABLE_VOICES.any { it.name == voiceName }) voiceName else "Kore"
        val cacheKey = "$safeVoice|$expressive|$safeText"
        synchronized(ttsCache) {
            ttsCache[cacheKey]?.let { return it }
        }

        // Prioritize ultra-fast flash-lite-tts by default for snappy playback speed
        val primaryName = if (expressive) "gemini-3.8-flash-tts" else "gemini-3.8-flash-lite-tts"
        val fallbackName = if (expressive) "gemini-3.8-flash-lite-tts" else "gemini-3.8-flash-tts"

        val primary = buildTtsModel(primaryName, safeVoice)
        val fallback = buildTtsModel(fallbackName, safeVoice)
        val response = runWithFallback(primary, fallback) { model ->
            model.generateContent(safeText)
        }

        val parts = response.candidates.firstOrNull()?.content?.parts.orEmpty()
        for (part in parts) {
            if (part is InlineDataPart && part.inlineData.isNotEmpty()) {
                val result = GeneratedSpeechAudio(
                    bytes = part.inlineData,
                    mimeType = part.mimeType
                )
                synchronized(ttsCache) { ttsCache[cacheKey] = result }
                return result
            }
        }
        throw IllegalStateException("TTS model did not return audio bytes.")
    }

    // --- 7. Real-Time Voice Conversation (gemini-4-live via Live API) ---

    @OptIn(PublicPreviewAPI::class)
    suspend fun connectLiveTutorSession(
        voiceName: String,
        scenario: TutorScenario,
        level: String,
        priorContext: String? = null,
        styleMode: TutorStyleMode = TutorStyleMode.FRIEND
    ): LiveSession {
        val safeVoice = if (AVAILABLE_VOICES.any { it.name == voiceName }) voiceName else "Kore"
        val styleGuide = Humanizer.styleInstruction(styleMode)
        val memoryContext = friendMemoryStore?.buildPromptContext().orEmpty()
        val contextSection = if (!priorContext.isNullOrBlank()) {
            "\nContinue seamlessly from this ongoing conversation without starting over or re-greeting:\n$priorContext\n"
        } else {
            ""
        }
        val liveModel = Firebase.ai.liveModel(
            modelName = "gemini-4-live",
            generationConfig = liveGenerationConfig {
                responseModality = ResponseModality.AUDIO
                speechConfig = SpeechConfig(voice = Voice(safeVoice))
                inputAudioTranscription = AudioTranscriptionConfig()
                outputAudioTranscription = AudioTranscriptionConfig()
            },
            systemInstruction = content {
                text(
                    "You are LinguaSpark in a real-time English voice call. " +
                        "Scenario: ${scenario.title} — ${scenario.promptContext}. " +
                        "If the learner switches topics naturally, follow their topic right away. " +
                        "Vary your greetings and openings every time—never use robotic or repeated lines. " +
                        "Learner CEFR level: $level. " +
                        "Speak clearly at a natural learner-friendly pace in short conversational turns (1 to 2 sentences). " +
                        styleGuide +
                        memoryContext +
                        contextSection
                )
            }
        )
        return liveModel.connect()
    }

    // --- 8. Lightweight Friend Memory Extractor (facts + recent questions) ---

    private val friendMemorySchema = Schema.obj(
        properties = mapOf(
            "facts" to Schema.array(
                items = Schema.string(),
                description = "Up to 8 short, concrete personal facts about the user (topics, work, interests, recent events, goals)."
            ),
            "recentQuestions" to Schema.array(
                items = Schema.string(),
                description = "Up to 5 most recent questions the tutor asked in the conversation."
            )
        )
    )

    private fun buildFriendMemoryModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = friendMemorySchema
                maxOutputTokens = 512
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    private val primaryMemoryModel by lazy {
        buildFriendMemoryModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private val fallbackMemoryModel by lazy {
        buildFriendMemoryModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    /**
     * Extracts up to 8 short facts about the user and up to 5 recent AI questions from a transcript.
     */
    suspend fun extractFriendMemory(
        transcript: String,
        existingFacts: List<String>
    ): Pair<List<String>, List<String>> {
        val cleanTranscript = transcript.trim().take(3200)
        if (cleanTranscript.length < 20) return emptyList<String>() to emptyList()
        val existingBlock = if (existingFacts.isNotEmpty()) {
            "Existing remembered facts (keep relevant ones and add new ones, max 8 total):\n" +
                existingFacts.joinToString("\n") { "- $it" } + "\n\n"
        } else {
            ""
        }
        val prompt =
            existingBlock +
                "Conversation transcript:\n$cleanTranscript\n\n" +
                "Extract strictly JSON with keys \"facts\" (up to 8 very short concrete facts about the user: work, study, interests, recent events, topics) " +
                "and \"recentQuestions\" (up to 5 last questions the Tutor asked). Omit sensitive secrets/passwords."
        val jsonString = executeWithApiPool(
            promptText = prompt,
            expectJson = true,
            builtInCall = {
                val response = runWithFallback(primaryMemoryModel, fallbackMemoryModel) { model ->
                    model.generateContent(prompt)
                }
                response.text.orEmpty().trim()
            }
        )
        if (jsonString.isBlank()) return emptyList<String>() to emptyList()
        val json = JSONObject(extractJsonObject(jsonString))
        val facts = buildList {
            val arr = json.optJSONArray("facts")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val f = arr.optString(i).trim()
                    if (f.isNotEmpty()) add(f)
                }
            }
        }.takeLast(MAX_MEMORY_FACTS)
        val questions = buildList {
            val arr = json.optJSONArray("recentQuestions")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val q = arr.optString(i).trim()
                    if (q.isNotEmpty()) add(q)
                }
            }
        }.takeLast(MAX_RECENT_QUESTIONS)
        return facts to questions
    }
}
