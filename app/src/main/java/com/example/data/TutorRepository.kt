package com.example.data

import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Repository for all user-scoped Firestore data.
 * Always receives a FirebaseFirestore instance created with R.string.firestore_database_id.
 */
class TutorRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun todayIso(): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }

    private fun profileRef(uid: String) = db.collection("users").document(uid)
    private fun vocabCol(uid: String) = profileRef(uid).collection("vocab")
    private fun sessionsCol(uid: String) = profileRef(uid).collection("sessions")

    fun observeProfile(userId: String): Flow<UserProfile?> = flow {
        val path = "users/$userId"
        emitAll(
            profileRef(userId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(firestoreError ?: error, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeVocab(userId: String): Flow<List<VocabCard>> = flow {
        val path = "users/$userId/vocab"
        emitAll(
            vocabCol(userId)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        VocabCard::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(firestoreError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeSessions(userId: String): Flow<List<PracticeSession>> = flow {
        val path = "users/$userId/sessions"
        emitAll(
            sessionsCol(userId)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(30)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        PracticeSession::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(firestoreError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureProfileExists(): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val user = auth.currentUser
                ?: throw IllegalStateException("User must be signed in with Google.")
            val uid = user.uid
            docPath = "users/$uid"
            val docRef = profileRef(uid)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                val safeName = (user.displayName?.trim()?.take(80)).takeUnless { it.isNullOrBlank() } ?: "Learner"
                val safeEmail = user.email?.trim()?.take(160)
                val payload = mutableMapOf<String, Any?>(
                    "userId" to uid,
                    "displayName" to safeName,
                    "email" to safeEmail,
                    "level" to "B1",
                    "dailyGoalMinutes" to 15L,
                    "preferredVoice" to "Kore",
                    "streakCount" to 1L,
                    "totalMinutes" to 0L,
                    "totalWords" to 0L,
                    "todayMinutes" to 0L,
                    "lastPracticeDate" to todayIso(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updatePreferences(
        level: String,
        dailyGoalMinutes: Int,
        preferredVoice: String,
        displayName: String? = null
    ): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            docPath = "users/$uid"
            val safeLevel = if (level in CEFR_LEVELS) level else "B1"
            val safeVoice = if (AVAILABLE_VOICES.any { it.name == preferredVoice }) preferredVoice else "Kore"
            val safeGoal = dailyGoalMinutes.coerceIn(5, 180).toLong()
            val updateMap = mutableMapOf<String, Any>(
                "level" to safeLevel,
                "dailyGoalMinutes" to safeGoal,
                "preferredVoice" to safeVoice,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!displayName.isNullOrBlank()) {
                updateMap["displayName"] = displayName.trim().take(80)
            }
            profileRef(uid).update(updateMap).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recordPracticeMinutes(minutesAdded: Int): Result<Unit> {
        var docPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            docPath = "users/$uid"
            val delta = minutesAdded.coerceIn(1, 120).toLong()
            val snap = profileRef(uid).get().await()
            val today = todayIso()
            val existingDate = snap.getString("lastPracticeDate").orEmpty()
            val existingStreak = snap.getLong("streakCount") ?: 0L
            val existingToday = snap.getLong("todayMinutes") ?: 0L
            val existingTotal = snap.getLong("totalMinutes") ?: 0L

            val newToday = if (existingDate == today) (existingToday + delta).coerceAtMost(1440L) else delta
            val newStreak = when {
                existingDate == today -> existingStreak.coerceAtLeast(1L)
                existingStreak == 0L -> 1L
                else -> (existingStreak + 1L).coerceAtMost(10000L)
            }
            val newTotal = (existingTotal + delta).coerceAtMost(1000000L)

            profileRef(uid).update(
                mapOf(
                    "streakCount" to newStreak,
                    "todayMinutes" to newToday,
                    "totalMinutes" to newTotal,
                    "lastPracticeDate" to today,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveVocabCard(
        word: String,
        phonetic: String,
        partOfSpeech: String,
        definition: String,
        example: String,
        source: String
    ): Result<Unit> {
        var docPath = "users/unauthenticated/vocab"
        return try {
            val uid = requireUserId()
            val cleanWord = word.trim().take(80)
            require(cleanWord.isNotBlank()) { "Word cannot be empty." }
            val cleanDefinition = definition.trim().take(500)
            require(cleanDefinition.isNotBlank()) { "Definition cannot be empty." }
            val allowedSources = setOf("photo", "chat", "daily", "voice", "manual")
            val safeSource = if (source in allowedSources) source else "manual"

            val docRef = vocabCol(uid).document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "word" to cleanWord,
                "phonetic" to phonetic.trim().take(120),
                "partOfSpeech" to partOfSpeech.trim().take(40).ifBlank { "word" },
                "definition" to cleanDefinition,
                "example" to example.trim().take(500),
                "source" to safeSource,
                "status" to "learning",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            // Keep totalWords metric synced
            runCatching {
                profileRef(uid).update(
                    mapOf(
                        "totalWords" to FieldValue.increment(1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveSentenceCard(
        sentence: String,
        translation: String = "",
        source: String = "chat"
    ): Result<Unit> {
        val fullSentence = sentence.trim().take(500)
        if (fullSentence.isBlank()) {
            return Result.failure(IllegalArgumentException("Sentence cannot be empty."))
        }
        val shortTitle = if (fullSentence.length <= 80) {
            fullSentence
        } else {
            fullSentence.take(77).trimEnd() + "..."
        }
        val cleanTranslation = translation.trim().take(500)
        val definition = if (cleanTranslation.isNotEmpty()) cleanTranslation else fullSentence
        val example = if (cleanTranslation.isNotEmpty()) fullSentence else ""
        return saveVocabCard(
            word = shortTitle,
            phonetic = "",
            partOfSpeech = "Sentence",
            definition = definition,
            example = example,
            source = source
        )
    }

    suspend fun seedStarterVocabPack(onlyIfEmpty: Boolean = true): Result<Int> {
        var docPath = "users/unauthenticated/vocab"
        return try {
            val uid = requireUserId()
            docPath = "users/$uid/vocab"
            val existingSnap = vocabCol(uid).get().await()
            if (onlyIfEmpty && !existingSnap.isEmpty) {
                return Result.success(0)
            }
            val existingWords = existingSnap.documents
                .mapNotNull { it.getString("word")?.trim()?.lowercase() }
                .toSet()
            val toAdd = STARTER_VOCAB_PACK.filter { it.word.trim().lowercase() !in existingWords }
            if (toAdd.isEmpty()) {
                return Result.success(0)
            }
            var added = 0
            val batch = db.batch()
            toAdd.forEach { seed ->
                val ref = vocabCol(uid).document()
                val payload = mapOf(
                    "userId" to uid,
                    "word" to seed.word,
                    "phonetic" to seed.phonetic,
                    "partOfSpeech" to seed.partOfSpeech,
                    "definition" to seed.definition,
                    "example" to seed.example,
                    "source" to "daily",
                    "status" to "learning",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                batch.set(ref, payload)
                added++
            }
            batch.commit().await()
            runCatching {
                profileRef(uid).update(
                    mapOf(
                        "totalWords" to FieldValue.increment(added.toLong()),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(added)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun toggleVocabStatus(cardId: String, currentStatus: String): Result<Unit> {
        var docPath = "users/unauthenticated/vocab/$cardId"
        return try {
            val uid = requireUserId()
            require(cardId.isNotBlank()) { "Word ID must not be blank." }
            val nextStatus = if (currentStatus == "mastered") "learning" else "mastered"
            val docRef = vocabCol(uid).document(cardId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "status" to nextStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteVocabCard(cardId: String): Result<Unit> {
        var docPath = "users/unauthenticated/vocab/$cardId"
        return try {
            val uid = requireUserId()
            require(cardId.isNotBlank()) { "Word ID must not be blank." }
            val docRef = vocabCol(uid).document(cardId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveSession(
        mode: String,
        title: String,
        summary: String,
        transcript: String,
        feedback: String,
        durationSeconds: Int,
        score: Int
    ): Result<Unit> {
        var docPath = "users/unauthenticated/sessions"
        return try {
            val uid = requireUserId()
            val allowedModes = setOf("chat", "voice", "photo", "transcribe")
            val safeMode = if (mode in allowedModes) mode else "chat"
            val docRef = sessionsCol(uid).document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "mode" to safeMode,
                "title" to title.trim().take(120).ifBlank { "Practice Session" },
                "summary" to summary.trim().take(600),
                "transcript" to transcript.trim().take(4000),
                "feedback" to feedback.trim().take(1500),
                "durationSeconds" to durationSeconds.coerceIn(0, 7200).toLong(),
                "score" to score.coerceIn(0, 100).toLong(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            val minutesEarned = ((durationSeconds + 59) / 60).coerceAtLeast(1)
            recordPracticeMinutes(minutesEarned)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteSession(sessionId: String): Result<Unit> {
        var docPath = "users/unauthenticated/sessions/$sessionId"
        return try {
            val uid = requireUserId()
            require(sessionId.isNotBlank()) { "Session ID must not be blank." }
            val docRef = sessionsCol(uid).document(sessionId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
