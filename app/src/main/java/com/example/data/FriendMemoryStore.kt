package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray

private const val PREFS_NAME = "friend_memory_prefs"
private const val KEY_FACTS = "memory_facts_json"
private const val KEY_RECENT_QUESTIONS = "recent_questions_json"

const val MAX_MEMORY_FACTS = 8
const val MAX_RECENT_QUESTIONS = 5
private const val MAX_FACT_LEN = 110
private const val MAX_QUESTION_LEN = 150

data class FriendMemorySnapshot(
    val facts: List<String> = emptyList(),
    val recentQuestions: List<String> = emptyList()
) {
    val totalCount: Int get() = facts.size + recentQuestions.size
}

/**
 * Device-local SharedPreferences store remembering up to 8 short facts about the user
 * (topics, work, interests, recent events) and the last 5 questions the AI asked so
 * conversations stay personal and never repeat the same questions across calls and chats.
 */
class FriendMemoryStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    private val _snapshot = MutableStateFlow(readSnapshotLocked())
    val snapshot: StateFlow<FriendMemorySnapshot> = _snapshot.asStateFlow()

    private fun readStringList(key: String, maxItems: Int): List<String> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val value = arr.optString(i).trim()
                    if (value.isNotEmpty()) add(value)
                }
            }.takeLast(maxItems)
        }.getOrDefault(emptyList())
    }

    private fun readSnapshotLocked(): FriendMemorySnapshot = FriendMemorySnapshot(
        facts = readStringList(KEY_FACTS, MAX_MEMORY_FACTS),
        recentQuestions = readStringList(KEY_RECENT_QUESTIONS, MAX_RECENT_QUESTIONS)
    )

    private fun writeStringList(key: String, items: List<String>) {
        val arr = JSONArray()
        items.forEach { arr.put(it) }
        prefs.edit().putString(key, arr.toString()).apply()
    }

    private fun mergeDedupTail(
        existing: List<String>,
        additions: List<String>,
        maxItems: Int,
        maxLen: Int
    ): List<String> {
        val merged = existing.toMutableList()
        for (raw in additions) {
            val clean = raw.replace("**", "").replace(Regex("""\s+"""), " ").trim().take(maxLen)
            if (clean.length < 3) continue
            val normalized = clean.lowercase().trimEnd('.', '!', '?')
            merged.removeAll { it.lowercase().trimEnd('.', '!', '?') == normalized }
            merged.add(clean)
        }
        return merged.takeLast(maxItems)
    }

    /**
     * Merges newly extracted user facts and tutor questions, keeping the latest 8 facts
     * and the latest 5 questions.
     */
    fun mergeMemory(newFacts: List<String>, newQuestions: List<String>) {
        if (newFacts.isEmpty() && newQuestions.isEmpty()) return
        synchronized(lock) {
            val current = _snapshot.value
            val updatedFacts = if (newFacts.isNotEmpty()) {
                mergeDedupTail(current.facts, newFacts, MAX_MEMORY_FACTS, MAX_FACT_LEN)
            } else {
                current.facts
            }
            val updatedQuestions = if (newQuestions.isNotEmpty()) {
                mergeDedupTail(current.recentQuestions, newQuestions, MAX_RECENT_QUESTIONS, MAX_QUESTION_LEN)
            } else {
                current.recentQuestions
            }
            if (updatedFacts != current.facts) writeStringList(KEY_FACTS, updatedFacts)
            if (updatedQuestions != current.recentQuestions) writeStringList(KEY_RECENT_QUESTIONS, updatedQuestions)
            _snapshot.value = FriendMemorySnapshot(facts = updatedFacts, recentQuestions = updatedQuestions)
        }
    }

    /**
     * Zero-latency helper that captures any question sentence(s) from a single AI reply.
     */
    fun recordTutorQuestionsFromText(text: String) {
        if (!text.contains('?')) return
        val questions = text
            .split(Regex("""(?<=[.!?])\s+"""))
            .map { it.trim() }
            .filter { it.endsWith('?') && it.length >= 10 }
        if (questions.isNotEmpty()) {
            mergeMemory(newFacts = emptyList(), newQuestions = questions)
        }
    }

    /**
     * Zero-latency helper that captures recent tutor questions from a finished live call transcript.
     */
    fun recordTutorQuestionsFromMessages(messages: List<Pair<Boolean, String>>) {
        val questions = messages
            .filter { !it.first && it.second.contains('?') }
            .flatMap { (_, text) ->
                text.split(Regex("""(?<=[.!?])\s+"""))
                    .map { it.trim() }
                    .filter { it.endsWith('?') && it.length >= 10 }
            }
            .takeLast(MAX_RECENT_QUESTIONS)
        if (questions.isNotEmpty()) {
            mergeMemory(newFacts = emptyList(), newQuestions = questions)
        }
    }

    fun clear() {
        synchronized(lock) {
            prefs.edit()
                .remove(KEY_FACTS)
                .remove(KEY_RECENT_QUESTIONS)
                .apply()
            _snapshot.value = FriendMemorySnapshot()
        }
    }

    /**
     * Returns a compact prompt block for Gemini chat, Fish.audio live turns, and Gemini Live calls.
     */
    fun buildPromptContext(): String {
        val current = _snapshot.value
        if (current.facts.isEmpty() && current.recentQuestions.isEmpty()) return ""
        return buildString {
            if (current.facts.isNotEmpty()) {
                append("\nWHAT YOU REMEMBER ABOUT THIS USER (reference naturally only when relevant, never list these out):\n")
                current.facts.forEach { fact ->
                    append("- ").append(fact).append('\n')
                }
            }
            if (current.recentQuestions.isNotEmpty()) {
                append("RECENT QUESTIONS ALREADY ASKED (NEVER repeat or rephrase any of these):\n")
                current.recentQuestions.forEach { q ->
                    append("- ").append(q).append('\n')
                }
            }
        }
    }
}
