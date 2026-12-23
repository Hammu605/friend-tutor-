package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Learner",
    val email: String = "",
    val level: String = "B1",
    val dailyGoalMinutes: Long = 15L,
    val preferredVoice: String = "Kore",
    val streakCount: Long = 1L,
    val totalMinutes: Long = 0L,
    val totalWords: Long = 0L,
    val todayMinutes: Long = 0L,
    val lastPracticeDate: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class VocabCard(
    @DocumentId val id: String = "",
    val userId: String = "",
    val word: String = "",
    val phonetic: String = "",
    val partOfSpeech: String = "noun",
    val definition: String = "",
    val example: String = "",
    val source: String = "manual",
    val status: String = "learning",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class PracticeSession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val mode: String = "chat",
    val title: String = "",
    val summary: String = "",
    val transcript: String = "",
    val feedback: String = "",
    val durationSeconds: Long = 0L,
    val score: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class ChatMessage(
    val id: String,
    val fromUser: Boolean,
    val text: String,
    val correction: String? = null,
    val naturalUpgrade: String? = null,
    val punjabiTranslation: String? = null,
    val streaming: Boolean = false,
)

data class LiveTranscriptLine(
    val id: String,
    val fromUser: Boolean,
    val text: String,
    val punjabiTranslation: String? = null,
    val isFinal: Boolean = true,
    val isSystemNote: Boolean = false
)

val SUPPORTED_LANGUAGES = listOf(
    "Punjabi",
    "Hindi",
    "Urdu",
    "Spanish",
    "French",
    "Arabic",
    "German",
    "Japanese",
    "Korean"
)

data class WordLookupResult(
    val word: String,
    val phonetic: String,
    val partOfSpeech: String,
    val englishDefinition: String,
    val translatedMeaning: String,
    val meaningLanguage: String = "Punjabi",
    val example: String,
)

enum class DictationMode(val label: String) {
    WORDS("Single Words"),
    LINES("Sentences")
}

data class DictationPassage(
    val id: String,
    val title: String,
    val level: String,
    val lines: List<String>,
    val isWordList: Boolean = false
)

data class DictationMistake(
    val writtenWord: String,
    val correctWord: String,
    val tip: String,
)

data class DictationCheckResult(
    val accuracyScore: Int,
    val transcribedHandwriting: String,
    val summaryFeedback: String,
    val mistakes: List<DictationMistake>,
    val practiceWords: List<String>,
)

data class TutorScenario(
    val id: String,
    val title: String,
    val subtitle: String,
    val promptContext: String,
    val starterMessage: String,
    val starterMessages: List<String> = listOf(starterMessage),
) {
    fun pickRandomStarter(exclude: String? = null): String {
        val pool = starterMessages.ifEmpty { listOf(starterMessage) }
        val candidates = if (pool.size > 1 && exclude != null) pool.filterNot { it == exclude } else pool
        return candidates.random()
    }
}

data class VoiceOption(
    val name: String,
    val gender: String,
    val tone: String,
)

data class StarterVocabSeed(
    val word: String,
    val phonetic: String,
    val partOfSpeech: String,
    val definition: String,
    val example: String,
)

data class PhotoVocabItem(
    val word: String,
    val phonetic: String,
    val partOfSpeech: String,
    val definition: String,
    val example: String,
)

data class PhotoAnalysisResult(
    val sceneTitle: String,
    val description: String,
    val naturalSentence: String,
    val vocabulary: List<PhotoVocabItem>,
    val conversationQuestion: String,
)

data class AudioCoachingResult(
    val transcript: String,
    val fluencyScore: Int,
    val strengths: String,
    val grammarTips: String,
    val pronunciationTips: String,
    val naturalVersion: String,
)

data class DailyWord(
    val word: String,
    val phonetic: String,
    val partOfSpeech: String,
    val definition: String,
    val example: String,
)

data class SpeakingPrompt(
    val title: String,
    val category: String,
    val promptText: String,
)

enum class TutorStyleMode(val label: String) {
    FRIEND("Friend"),
    TEACHING("Teaching")
}

enum class AppDestination(val label: String) {
    HOME("Home"),
    VOICE("Live"),
    CHAT("Tutor"),
    DICTATE("Dictate"),
    PHOTO("Photo"),
    SPEAK("Speak"),
    SPEAKERS("Voices"),
    SONGS("Songs"),
    VOCAB("Words"),
    SETTINGS("Settings"),
    VOICE_AUDIO("Audio"),
    CALL_HISTORY("History"),
    LEVEL_CHECK("Level"),
    AI_KEYS("AI Keys")
}
