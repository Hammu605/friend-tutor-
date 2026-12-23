package com.example.ui.controllers

import android.util.Log
import com.example.audio.VoiceClipRecorder
import com.example.data.ChatMessage
import com.example.data.DEFAULT_SCENARIOS
import com.example.data.FriendMemoryStore
import com.example.data.GeminiTutorService
import com.example.data.LocalTutorPreferences
import com.example.data.TutorRepository
import com.example.data.TutorScenario
import com.example.data.UiState
import com.example.data.WordLookupResult
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

private const val TAG = "ChatController"

/**
 * Isolated Tutor Chat module: messages, streaming replies, voice-to-send mic,
 * Punjabi translations, and instant word-tap dictionary lookup.
 */
class ChatController(
    private val scope: CoroutineScope,
    private val aiService: GeminiTutorService,
    private val repository: TutorRepository,
    private val voiceRecorder: VoiceClipRecorder,
    private val speechController: SpeechController,
    private val prefsProvider: () -> LocalTutorPreferences,
    private val levelProvider: () -> String,
    private val emitEvent: (String) -> Unit,
    private val friendMemoryStore: FriendMemoryStore? = null
) {
    private val _selectedScenario = MutableStateFlow(DEFAULT_SCENARIOS.first())
    val selectedScenario: StateFlow<TutorScenario> = _selectedScenario.asStateFlow()

    private var lastStarter: String = DEFAULT_SCENARIOS.first().pickRandomStarter()

    private val _chatMessages = MutableStateFlow(
        listOf(
            ChatMessage(
                id = UUID.randomUUID().toString(),
                fromUser = false,
                text = lastStarter
            )
        )
    )
    val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages.asStateFlow()

    private val _isChatSending = MutableStateFlow(false)
    val isChatSending: StateFlow<Boolean> = _isChatSending.asStateFlow()

    private val _chatError = MutableStateFlow<String?>(null)
    val chatError: StateFlow<String?> = _chatError.asStateFlow()

    private val _translatingChatId = MutableStateFlow<String?>(null)
    val translatingChatId: StateFlow<String?> = _translatingChatId.asStateFlow()

    private val _fullChatTranslation = MutableStateFlow<String?>(null)
    val fullChatTranslation: StateFlow<String?> = _fullChatTranslation.asStateFlow()

    private val _isTranslatingFullChat = MutableStateFlow(false)
    val isTranslatingFullChat: StateFlow<Boolean> = _isTranslatingFullChat.asStateFlow()

    private val _isChatMicRecording = MutableStateFlow(false)
    val isChatMicRecording: StateFlow<Boolean> = _isChatMicRecording.asStateFlow()

    private val _isChatTranscribing = MutableStateFlow(false)
    val isChatTranscribing: StateFlow<Boolean> = _isChatTranscribing.asStateFlow()

    private val _wordLookupState = MutableStateFlow<UiState<WordLookupResult>?>(null)
    val wordLookupState: StateFlow<UiState<WordLookupResult>?> = _wordLookupState.asStateFlow()

    private val _wordLookupContext = MutableStateFlow("")
    val wordLookupContext: StateFlow<String> = _wordLookupContext.asStateFlow()

    private val chatHistory = mutableListOf<Content>()
    private var chatStartedAtMs: Long = System.currentTimeMillis()
    private var userTurnsSinceMemoryExtract: Int = 0
    private var lastLookupWord: String? = null
    private var lastLookupContext: String = ""

    fun selectScenario(scenario: TutorScenario) {
        _selectedScenario.value = scenario
        chatHistory.clear()
        chatStartedAtMs = System.currentTimeMillis()
        _chatError.value = null
        _fullChatTranslation.value = null
        lastStarter = scenario.pickRandomStarter(exclude = lastStarter)
        _chatMessages.value = listOf(
            ChatMessage(
                id = UUID.randomUUID().toString(),
                fromUser = false,
                text = lastStarter
            )
        )
    }

    fun sendChatMessage(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty() || _isChatSending.value) return
        _chatError.value = null
        _isChatSending.value = true

        val userMsg = ChatMessage(id = UUID.randomUUID().toString(), fromUser = true, text = text)
        val placeholderId = UUID.randomUUID().toString()
        _chatMessages.value = _chatMessages.value + userMsg + ChatMessage(
            id = placeholderId,
            fromUser = false,
            text = "",
            streaming = true
        )

        scope.launch {
            try {
                val reply = aiService.sendTutorChatTurn(
                    history = chatHistory.toList(),
                    userMessage = text,
                    scenario = _selectedScenario.value,
                    level = levelProvider(),
                    styleMode = prefsProvider().tutorStyleMode
                )
                chatHistory.add(content("user") { text(text) })
                chatHistory.add(content("model") { text(reply.reply) })

                friendMemoryStore?.recordTutorQuestionsFromText(reply.reply)
                userTurnsSinceMemoryExtract += 1
                if (friendMemoryStore != null && userTurnsSinceMemoryExtract >= 3) {
                    userTurnsSinceMemoryExtract = 0
                    val transcriptSnapshot = _chatMessages.value
                        .filter { it.text.isNotBlank() && !it.streaming }
                        .takeLast(12)
                        .joinToString("\n") { (if (it.fromUser) "You: " else "Tutor: ") + it.text }
                    scope.launch {
                        runCatching {
                            val (facts, questions) = aiService.extractFriendMemory(
                                transcript = transcriptSnapshot,
                                existingFacts = friendMemoryStore.snapshot.value.facts
                            )
                            friendMemoryStore.mergeMemory(facts, questions)
                        }.onFailure { err ->
                            if (err is CancellationException) throw err
                            Log.w(TAG, "Background friend memory update skipped", err)
                        }
                    }
                }

                _chatMessages.value = _chatMessages.value.map { msg ->
                    when (msg.id) {
                        placeholderId -> msg.copy(text = reply.reply, streaming = false)
                        userMsg.id -> msg.copy(correction = reply.correction, naturalUpgrade = reply.naturalUpgrade)
                        else -> msg
                    }
                }
                if (prefsProvider().autoReadTutorReplies && reply.reply.isNotBlank()) {
                    speechController.toggleSpeakText("chat_$placeholderId", reply.reply, expressive = false)
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Chat timed out", e)
                _chatMessages.value = _chatMessages.value.filterNot { it.id == placeholderId }
                _chatError.value = "Tutor timed out. Please try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chat turn failed", e)
                _chatMessages.value = _chatMessages.value.filterNot { it.id == placeholderId }
                _chatError.value = e.localizedMessage ?: "Failed to reach tutor."
            } finally {
                _isChatSending.value = false
            }
        }
    }

    fun translateChatMessage(msg: ChatMessage) {
        if (!msg.punjabiTranslation.isNullOrBlank()) {
            _chatMessages.value = _chatMessages.value.map {
                if (it.id == msg.id) it.copy(punjabiTranslation = null) else it
            }
            return
        }
        scope.launch {
            _translatingChatId.value = msg.id
            try {
                val translated = aiService.translateText(msg.text, targetLanguage = prefsProvider().preferredLanguage)
                _chatMessages.value = _chatMessages.value.map {
                    if (it.id == msg.id) it.copy(punjabiTranslation = translated) else it
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emitEvent(e.localizedMessage ?: "Translation failed.")
            } finally {
                if (_translatingChatId.value == msg.id) _translatingChatId.value = null
            }
        }
    }

    fun toggleTranslateFullChat() {
        if (_fullChatTranslation.value != null) {
            _fullChatTranslation.value = null
            return
        }
        val conversation = _chatMessages.value
            .filter { it.text.isNotBlank() && !it.streaming }
            .joinToString("\n") { (if (it.fromUser) "You: " else "Tutor: ") + it.text }
        if (conversation.isBlank()) return
        scope.launch {
            _isTranslatingFullChat.value = true
            try {
                _fullChatTranslation.value = aiService.translateText(conversation, targetLanguage = prefsProvider().preferredLanguage)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emitEvent(e.localizedMessage ?: "Could not translate conversation.")
            } finally {
                _isTranslatingFullChat.value = false
            }
        }
    }

    fun lookupWord(word: String, contextSentence: String, targetLanguage: String? = null) {
        val cleaned = word.trim().trim { !it.isLetterOrDigit() && it != '\'' && it != '-' }
        if (cleaned.isEmpty()) return
        val lang = targetLanguage?.trim()?.takeIf { it.isNotEmpty() } ?: prefsProvider().preferredLanguage
        lastLookupWord = cleaned
        lastLookupContext = contextSentence
        _wordLookupContext.value = contextSentence.trim()
        _wordLookupState.value = UiState.Loading
        scope.launch {
            try {
                val result = aiService.lookupWord(
                    word = cleaned,
                    contextSentence = contextSentence,
                    targetLanguage = lang,
                    level = levelProvider()
                )
                _wordLookupState.value = UiState.Success(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Word lookup failed", e)
                _wordLookupState.value = UiState.Error(e.localizedMessage ?: "Could not look up \"$cleaned\".")
            }
        }
    }

    fun refreshLastWordLookup(targetLanguage: String) {
        val word = lastLookupWord ?: return
        if (_wordLookupState.value == null) return
        lookupWord(word = word, contextSentence = lastLookupContext, targetLanguage = targetLanguage)
    }

    fun dismissWordLookup() {
        _wordLookupState.value = null
        _wordLookupContext.value = ""
    }

    fun toggleChatMicAndAutoSend() {
        if (_isChatMicRecording.value) {
            _isChatMicRecording.value = false
            voiceRecorder.stopAndReadBytes().onSuccess { (bytes, mime) ->
                scope.launch {
                    _isChatTranscribing.value = true
                    try {
                        val transcript = aiService.transcribeOnly(bytes, mime)
                        if (transcript.isNotBlank()) sendChatMessage(transcript)
                        else emitEvent("Could not hear clear English speech. Try speaking closer to the mic.")
                    } catch (e: TimeoutCancellationException) {
                        emitEvent("Voice transcription timed out.")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        emitEvent(e.localizedMessage ?: "Audio transcription failed.")
                    } finally {
                        _isChatTranscribing.value = false
                    }
                }
            }.onFailure {
                emitEvent(it.message ?: "Could not capture voice message.")
            }
        } else {
            speechController.stop()
            voiceRecorder.startRecording()
                .onSuccess { _isChatMicRecording.value = true }
                .onFailure { emitEvent(it.message ?: "Microphone unavailable.") }
        }
    }

    fun cancelChatMicRecording() {
        _isChatMicRecording.value = false
        voiceRecorder.stopAndDiscard()
    }

    fun saveCurrentChatSession() {
        val msgs = _chatMessages.value
        if (msgs.size <= 1) {
            emitEvent("Send at least one message before saving this session.")
            return
        }
        val durationSec = ((System.currentTimeMillis() - chatStartedAtMs) / 1000L).toInt().coerceAtLeast(30)
        val transcript = msgs.joinToString("\n") {
            (if (it.fromUser) "You: " else "Tutor: ") + it.text
        }.take(3900)
        val tips = msgs.mapNotNull { it.correction }.take(4).joinToString(" • ").take(1400)
        scope.launch {
            repository.saveSession(
                mode = "chat",
                title = "${_selectedScenario.value.title} Chat",
                summary = "${msgs.count { it.fromUser }} speaking turns at ${levelProvider()} level.",
                transcript = transcript,
                feedback = tips.ifBlank { "Great natural conversation flow!" },
                durationSeconds = durationSec,
                score = 86
            ).onSuccess {
                emitEvent("Saved to Home → Recent Sessions!")
            }.onFailure {
                emitEvent(it.message ?: "Could not save session.")
            }
        }
    }
}
