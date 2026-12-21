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
    val streaming: Boolean = false,
)

data class TutorScenario(
    val id: String,
    val title: String,
    val subtitle: String,
    val promptContext: String,
    val starterMessage: String,
)

val DEFAULT_SCENARIOS = listOf(
    TutorScenario(
        id = "free",
        title = "Free Talk",
        subtitle = "Casual daily chat",
        promptContext = "a warm, friendly conversation about daily life, hobbies, news, and ideas",
        starterMessage = "Hey there! Welcome back to LinguaSpark. What's been the highlight of your day so far?"
    ),
    TutorScenario(
        id = "cafe",
        title = "Coffee Shop",
        subtitle = "Order & small talk",
        promptContext = "roleplaying as a friendly barista in a bustling Seattle coffee shop",
        starterMessage = "Good morning! Welcome to Harbor Roast. What can I get started for you today?"
    ),
    TutorScenario(
        id = "interview",
        title = "Job Interview",
        subtitle = "Career & confidence",
        promptContext = "conducting a realistic, encouraging English job interview",
        starterMessage = "Thanks for joining today. To kick things off, could you tell me a little about yourself and what excites you about this role?"
    ),
    TutorScenario(
        id = "travel",
        title = "Airport & Travel",
        subtitle = "Check-in & directions",
        promptContext = "roleplaying as an international airport desk agent helping a traveler",
        starterMessage = "Hello! May I see your passport and booking reference? Are you checking any bags today?"
    ),
    TutorScenario(
        id = "grammar",
        title = "Grammar Clinic",
        subtitle = "Precision & style",
        promptContext = "a supportive grammar coach helping the learner fix subtle errors and sound natural",
        starterMessage = "Share any English sentence you're unsure about—or write a quick paragraph—and I'll refine it with clear tips."
    )
)

data class VoiceOption(
    val name: String,
    val tone: String,
)

val AVAILABLE_VOICES = listOf(
    VoiceOption("Kore", "Warm & Clear"),
    VoiceOption("Aoede", "Bright & Expressive"),
    VoiceOption("Puck", "Upbeat & Friendly"),
    VoiceOption("Charon", "Calm & Deep"),
    VoiceOption("Fenrir", "Crisp & Confident"),
)

val CEFR_LEVELS = listOf("A1", "A2", "B1", "B2", "C1", "C2")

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

val DAILY_WORDS = listOf(
    DailyWord(
        word = "eloquent",
        phonetic = "/ˈɛl.ə.kwənt/",
        partOfSpeech = "adjective",
        definition = "Fluent, expressive, and persuasive in speaking or writing.",
        example = "She gave an eloquent toast that moved everyone at the table."
    ),
    DailyWord(
        word = "serendipity",
        phonetic = "/ˌsɛr.ənˈdɪp.ɪ.ti/",
        partOfSpeech = "noun",
        definition = "The occurrence of finding valuable or pleasant things by chance.",
        example = "Finding that hidden bookshop on a rainy Tuesday was pure serendipity."
    ),
    DailyWord(
        word = "resilient",
        phonetic = "/rɪˈzɪl.jənt/",
        partOfSpeech = "adjective",
        definition = "Able to recover quickly from difficulties or adapt well to change.",
        example = "Small daily habits help you become a more resilient speaker."
    ),
    DailyWord(
        word = "articulate",
        phonetic = "/ɑːrˈtɪk.jʊ.lət/",
        partOfSpeech = "verb",
        definition = "To express an idea or feeling clearly and effectively.",
        example = "Take a pause so you can articulate your main point clearly."
    ),
    DailyWord(
        word = "nuance",
        phonetic = "/ˈnuː.ɑːns/",
        partOfSpeech = "noun",
        definition = "A subtle difference in meaning, tone, or expression.",
        example = "Understanding nuance helps you sound natural in any conversation."
    )
)

data class SpeakingPrompt(
    val title: String,
    val category: String,
    val promptText: String,
)

val SPEAKING_PROMPTS = listOf(
    SpeakingPrompt(
        title = "Morning Routine",
        category = "Daily Life",
        promptText = "Describe your ideal slow morning from waking up to leaving the house."
    ),
    SpeakingPrompt(
        title = "Favorite Meal",
        category = "Storytelling",
        promptText = "Talk about a memorable meal you shared with friends or family and why it stood out."
    ),
    SpeakingPrompt(
        title = "Explain Your Goal",
        category = "Career",
        promptText = "Why are you learning English right now, and how do you hope to use it next year?"
    ),
    SpeakingPrompt(
        title = "Read Aloud Drill",
        category = "Pronunciation",
        promptText = "Thoughtful speakers pause briefly between phrases, letting every clear consonant and rhythmic vowel land naturally."
    )
)

enum class AppDestination(val label: String) {
    HOME("Home"),
    VOICE("Live"),
    CHAT("Tutor"),
    PHOTO("Photo"),
    SPEAK("Speak"),
    VOCAB("Words")
}
