package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * On-device fallback repository used automatically when google-services.json
 * is not bundled (e.g. standalone testing APKs built outside AI Studio).
 * When AI Studio injects google-services.json, [TutorRepository] (Firestore) is used instead.
 */
class LocalTutorRepository(context: Context) : TutorDataSource {
    private val prefs = context.applicationContext.getSharedPreferences(
        "linguaspark_local_store",
        Context.MODE_PRIVATE
    )

    private val profileFlow = MutableStateFlow<UserProfile?>(loadProfile())
    private val vocabFlow = MutableStateFlow<List<VocabCard>>(loadVocab())
    private val sessionsFlow = MutableStateFlow<List<PracticeSession>>(loadSessions())

    private fun todayIso(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    override fun observeProfile(userId: String): Flow<UserProfile?> = profileFlow.asStateFlow()
    override fun observeVocab(userId: String): Flow<List<VocabCard>> = vocabFlow.asStateFlow()
    override fun observeSessions(userId: String): Flow<List<PracticeSession>> = sessionsFlow.asStateFlow()

    override suspend fun ensureProfileExists(): Result<Unit> = runCatching {
        if (profileFlow.value == null) {
            val initial = UserProfile(
                id = "local_user",
                userId = "local_user",
                displayName = "Learner",
                email = "",
                level = "B1",
                dailyGoalMinutes = 15L,
                preferredVoice = "Kore",
                streakCount = 1L,
                totalMinutes = 0L,
                totalWords = 0L,
                todayMinutes = 0L,
                lastPracticeDate = todayIso()
            )
            saveProfile(initial)
        }
    }

    override suspend fun updatePreferences(
        level: String,
        dailyGoalMinutes: Int,
        preferredVoice: String,
        displayName: String?
    ): Result<Unit> = runCatching {
        ensureProfileExists()
        val current = profileFlow.value ?: UserProfile(id = "local_user", userId = "local_user")
        val safeLevel = if (level in CEFR_LEVELS) level else "B1"
        val safeVoice = if (AVAILABLE_VOICES.any { it.name == preferredVoice }) preferredVoice else "Kore"
        val updated = current.copy(
            level = safeLevel,
            dailyGoalMinutes = dailyGoalMinutes.coerceIn(5, 180).toLong(),
            preferredVoice = safeVoice,
            displayName = displayName?.trim()?.take(80)?.takeIf { it.isNotBlank() } ?: current.displayName
        )
        saveProfile(updated)
    }

    override suspend fun recordPracticeMinutes(minutesAdded: Int): Result<Unit> = runCatching {
        ensureProfileExists()
        val current = profileFlow.value ?: return@runCatching
        val delta = minutesAdded.coerceIn(1, 120).toLong()
        val today = todayIso()
        val newToday = if (current.lastPracticeDate == today) (current.todayMinutes + delta).coerceAtMost(1440L) else delta
        val newStreak = when {
            current.lastPracticeDate == today -> current.streakCount.coerceAtLeast(1L)
            current.streakCount == 0L -> 1L
            else -> (current.streakCount + 1L).coerceAtMost(10000L)
        }
        saveProfile(
            current.copy(
                streakCount = newStreak,
                todayMinutes = newToday,
                totalMinutes = (current.totalMinutes + delta).coerceAtMost(1000000L),
                lastPracticeDate = today
            )
        )
    }

    override suspend fun saveVocabCard(
        word: String,
        phonetic: String,
        partOfSpeech: String,
        definition: String,
        example: String,
        source: String
    ): Result<Unit> = runCatching {
        val cleanWord = word.trim().take(80)
        require(cleanWord.isNotBlank()) { "Word cannot be empty." }
        val cleanDef = definition.trim().take(500)
        require(cleanDef.isNotBlank()) { "Definition cannot be empty." }
        val card = VocabCard(
            id = UUID.randomUUID().toString(),
            userId = "local_user",
            word = cleanWord,
            phonetic = phonetic.trim().take(120),
            partOfSpeech = partOfSpeech.trim().take(40).ifBlank { "word" },
            definition = cleanDef,
            example = example.trim().take(500),
            source = source.ifBlank { "manual" },
            status = "learning"
        )
        val next = listOf(card) + vocabFlow.value
        saveVocab(next)
        profileFlow.value?.let { saveProfile(it.copy(totalWords = next.size.toLong())) }
    }

    override suspend fun seedStarterVocabPack(onlyIfEmpty: Boolean): Result<Int> = runCatching {
        val current = vocabFlow.value
        if (onlyIfEmpty && current.isNotEmpty()) return@runCatching 0
        val existingWords = current.map { it.word.trim().lowercase() }.toSet()
        val toAdd = STARTER_VOCAB_PACK
            .filter { it.word.trim().lowercase() !in existingWords }
            .map { seed ->
                VocabCard(
                    id = UUID.randomUUID().toString(),
                    userId = "local_user",
                    word = seed.word,
                    phonetic = seed.phonetic,
                    partOfSpeech = seed.partOfSpeech,
                    definition = seed.definition,
                    example = seed.example,
                    source = "daily",
                    status = "learning"
                )
            }
        if (toAdd.isEmpty()) return@runCatching 0
        val next = toAdd + current
        saveVocab(next)
        profileFlow.value?.let { saveProfile(it.copy(totalWords = next.size.toLong())) }
        toAdd.size
    }

    override suspend fun toggleVocabStatus(cardId: String, currentStatus: String): Result<Unit> = runCatching {
        val nextStatus = if (currentStatus == "mastered") "learning" else "mastered"
        val next = vocabFlow.value.map { if (it.id == cardId) it.copy(status = nextStatus) else it }
        saveVocab(next)
    }

    override suspend fun deleteVocabCard(cardId: String): Result<Unit> = runCatching {
        val next = vocabFlow.value.filterNot { it.id == cardId }
        saveVocab(next)
        profileFlow.value?.let { saveProfile(it.copy(totalWords = next.size.toLong())) }
    }

    override suspend fun saveSession(
        mode: String,
        title: String,
        summary: String,
        transcript: String,
        feedback: String,
        durationSeconds: Int,
        score: Int
    ): Result<Unit> = runCatching {
        val session = PracticeSession(
            id = UUID.randomUUID().toString(),
            userId = "local_user",
            mode = mode.ifBlank { "chat" },
            title = title.trim().take(120).ifBlank { "Practice Session" },
            summary = summary.trim().take(600),
            transcript = transcript.trim().take(4000),
            feedback = feedback.trim().take(1500),
            durationSeconds = durationSeconds.coerceIn(0, 7200).toLong(),
            score = score.coerceIn(0, 100).toLong()
        )
        val next = (listOf(session) + sessionsFlow.value).take(30)
        saveSessions(next)
        val minutesEarned = ((durationSeconds + 59) / 60).coerceAtLeast(1)
        recordPracticeMinutes(minutesEarned)
    }

    override suspend fun deleteSession(sessionId: String): Result<Unit> = runCatching {
        saveSessions(sessionsFlow.value.filterNot { it.id == sessionId })
    }

    private fun loadProfile(): UserProfile? {
        val raw = prefs.getString("profile_json", null) ?: return null
        return runCatching {
            val o = JSONObject(raw)
            UserProfile(
                id = o.optString("id", "local_user"),
                userId = o.optString("userId", "local_user"),
                displayName = o.optString("displayName", "Learner"),
                email = o.optString("email", ""),
                level = o.optString("level", "B1"),
                dailyGoalMinutes = o.optLong("dailyGoalMinutes", 15L),
                preferredVoice = o.optString("preferredVoice", "Kore"),
                streakCount = o.optLong("streakCount", 1L),
                totalMinutes = o.optLong("totalMinutes", 0L),
                totalWords = o.optLong("totalWords", 0L),
                todayMinutes = o.optLong("todayMinutes", 0L),
                lastPracticeDate = o.optString("lastPracticeDate", todayIso())
            )
        }.getOrNull()
    }

    private fun saveProfile(profile: UserProfile) {
        val o = JSONObject()
            .put("id", profile.id)
            .put("userId", profile.userId)
            .put("displayName", profile.displayName)
            .put("email", profile.email)
            .put("level", profile.level)
            .put("dailyGoalMinutes", profile.dailyGoalMinutes)
            .put("preferredVoice", profile.preferredVoice)
            .put("streakCount", profile.streakCount)
            .put("totalMinutes", profile.totalMinutes)
            .put("totalWords", profile.totalWords)
            .put("todayMinutes", profile.todayMinutes)
            .put("lastPracticeDate", profile.lastPracticeDate)
        prefs.edit().putString("profile_json", o.toString()).apply()
        profileFlow.value = profile
    }

    private fun loadVocab(): List<VocabCard> {
        val raw = prefs.getString("vocab_json", "[]").orEmpty()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        VocabCard(
                            id = o.optString("id"),
                            userId = "local_user",
                            word = o.optString("word"),
                            phonetic = o.optString("phonetic"),
                            partOfSpeech = o.optString("partOfSpeech", "word"),
                            definition = o.optString("definition"),
                            example = o.optString("example"),
                            source = o.optString("source", "manual"),
                            status = o.optString("status", "learning")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveVocab(list: List<VocabCard>) {
        val arr = JSONArray()
        list.forEach { c ->
            arr.put(
                JSONObject()
                    .put("id", c.id)
                    .put("word", c.word)
                    .put("phonetic", c.phonetic)
                    .put("partOfSpeech", c.partOfSpeech)
                    .put("definition", c.definition)
                    .put("example", c.example)
                    .put("source", c.source)
                    .put("status", c.status)
            )
        }
        prefs.edit().putString("vocab_json", arr.toString()).apply()
        vocabFlow.value = list
    }

    private fun loadSessions(): List<PracticeSession> {
        val raw = prefs.getString("sessions_json", "[]").orEmpty()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        PracticeSession(
                            id = o.optString("id"),
                            userId = "local_user",
                            mode = o.optString("mode", "chat"),
                            title = o.optString("title"),
                            summary = o.optString("summary"),
                            transcript = o.optString("transcript"),
                            feedback = o.optString("feedback"),
                            durationSeconds = o.optLong("durationSeconds", 0L),
                            score = o.optLong("score", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveSessions(list: List<PracticeSession>) {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("mode", s.mode)
                    .put("title", s.title)
                    .put("summary", s.summary)
                    .put("transcript", s.transcript)
                    .put("feedback", s.feedback)
                    .put("durationSeconds", s.durationSeconds)
                    .put("score", s.score)
            )
        }
        prefs.edit().putString("sessions_json", arr.toString()).apply()
        sessionsFlow.value = list
    }
}
