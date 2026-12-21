package com.example.data

import kotlinx.coroutines.flow.Flow

/**
 * Common data interface implemented by:
 * - [TutorRepository] (Firebase Firestore when google-services.json is present, e.g. AI Studio builds)
 * - [LocalTutorRepository] (on-device SharedPreferences fallback when built without google-services.json)
 */
interface TutorDataSource {
    fun observeProfile(userId: String): Flow<UserProfile?>
    fun observeVocab(userId: String): Flow<List<VocabCard>>
    fun observeSessions(userId: String): Flow<List<PracticeSession>>
    suspend fun ensureProfileExists(): Result<Unit>
    suspend fun updatePreferences(
        level: String,
        dailyGoalMinutes: Int,
        preferredVoice: String,
        displayName: String? = null
    ): Result<Unit>
    suspend fun recordPracticeMinutes(minutesAdded: Int): Result<Unit>
    suspend fun saveVocabCard(
        word: String,
        phonetic: String,
        partOfSpeech: String,
        definition: String,
        example: String,
        source: String
    ): Result<Unit>
    suspend fun seedStarterVocabPack(onlyIfEmpty: Boolean = true): Result<Int>
    suspend fun toggleVocabStatus(cardId: String, currentStatus: String): Result<Unit>
    suspend fun deleteVocabCard(cardId: String): Result<Unit>
    suspend fun saveSession(
        mode: String,
        title: String,
        summary: String,
        transcript: String,
        feedback: String,
        durationSeconds: Int,
        score: Int
    ): Result<Unit>
    suspend fun deleteSession(sessionId: String): Result<Unit>
}
