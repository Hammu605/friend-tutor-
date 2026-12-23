package com.example.data

import android.content.Context
import android.util.Log
import org.json.JSONObject
import kotlin.random.Random

private const val TAG = "Humanizer"
private const val STYLE_PACK_ASSET = "human_style_pack.json"

private data class HumanStylePack(
    val bannedOpeners: List<String>,
    val bannedClicheQuestions: List<String>,
    val formalReplacements: Map<String, String>,
    val friendReactions: List<String>,
    val teachingOpeners: List<String>
)

/**
 * Zero-latency text cleaner and prompt-style builder that removes robotic AI habits
 * ("Great question!", "Certainly!", "delve/crucial/utilize", markdown **, cliché questions)
 * and guides Gemini into either Friend Mode or Teaching Mode.
 */
object Humanizer {
    @Volatile
    private var pack: HumanStylePack = defaultPack()

    private val openerRegexes: MutableList<Regex> = buildOpenerRegexes(pack.bannedOpeners).toMutableList()
    private val wordReplaceRegexes: MutableList<Pair<Regex, String>> = buildWordRegexes(pack.formalReplacements).toMutableList()

    private fun defaultPack() = HumanStylePack(
        bannedOpeners = listOf(
            "great question",
            "that's a great question",
            "that is a great question",
            "what a great question",
            "certainly",
            "absolutely",
            "definitely",
            "of course",
            "i'd be happy to",
            "i would be happy to",
            "i'd love to help",
            "happy to help",
            "sure thing",
            "no problem at all",
            "let's dive in",
            "let's delve in",
            "wonderful point",
            "great point",
            "thank you for sharing",
            "thanks for sharing"
        ),
        bannedClicheQuestions = listOf(
            "what's been the highlight of your day",
            "what is the highlight of your day",
            "highlight of your day",
            "how does that make you feel",
            "what are your hobbies",
            "tell me more about your hobbies",
            "how can i assist you today",
            "is there anything else i can help you with",
            "what else can i help you with"
        ),
        formalReplacements = mapOf(
            "delve" to "dig",
            "delving" to "digging",
            "crucial" to "key",
            "utilize" to "use",
            "utilizing" to "using",
            "utilized" to "used",
            "furthermore" to "also",
            "moreover" to "plus",
            "additionally" to "also",
            "commence" to "start",
            "assist" to "help",
            "purchase" to "buy",
            "reside" to "live",
            "regarding" to "about",
            "nevertheless" to "still",
            "comprehend" to "get",
            "demonstrate" to "show",
            "endeavor" to "try"
        ),
        friendReactions = listOf(
            "Oh nice!",
            "Haha, fair enough.",
            "No way, really?",
            "Oof, I feel that.",
            "Yeah, that makes total sense.",
            "Honestly, same here.",
            "Wait, seriously?",
            "That actually sounds fun."
        ),
        teachingOpeners = listOf(
            "Good try.",
            "Nice one.",
            "Almost there.",
            "Close!",
            "Solid sentence.",
            "You're getting it."
        )
    )

    private fun buildOpenerRegexes(openers: List<String>): List<Regex> =
        openers
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .sortedByDescending { it.length }
            .map { phrase ->
                val escaped = Regex.escape(phrase)
                Regex("""^\s*$escaped[!.,:;—–\-]*\s*""", RegexOption.IGNORE_CASE)
            }

    private fun buildWordRegexes(replacements: Map<String, String>): List<Pair<Regex, String>> =
        replacements.entries.map { (from, to) ->
            Regex("""\b${Regex.escape(from)}\b""", RegexOption.IGNORE_CASE) to to
        }

    /**
     * Loads human_style_pack.json once at app start so cleaning stays zero-latency.
     */
    fun loadStylePack(context: Context) {
        runCatching {
            val raw = context.assets.open(STYLE_PACK_ASSET).bufferedReader().use { it.readText() }
            val json = JSONObject(raw)

            fun readStringList(key: String, fallback: List<String>): List<String> {
                val arr = json.optJSONArray(key) ?: return fallback
                return buildList {
                    for (i in 0 until arr.length()) {
                        arr.optString(i).trim().takeIf { it.isNotEmpty() }?.let(::add)
                    }
                }.ifEmpty { fallback }
            }

            val fallback = defaultPack()
            val replacements = buildMap<String, String> {
                val obj = json.optJSONObject("formalReplacements")
                if (obj != null) {
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = obj.optString(k).trim()
                        if (k.isNotBlank() && v.isNotBlank()) put(k.trim(), v)
                    }
                }
            }.ifEmpty { fallback.formalReplacements }

            val loaded = HumanStylePack(
                bannedOpeners = readStringList("bannedOpeners", fallback.bannedOpeners),
                bannedClicheQuestions = readStringList("bannedClicheQuestions", fallback.bannedClicheQuestions),
                formalReplacements = replacements,
                friendReactions = readStringList("friendReactions", fallback.friendReactions),
                teachingOpeners = readStringList("teachingOpeners", fallback.teachingOpeners)
            )
            synchronized(this) {
                pack = loaded
                openerRegexes.clear()
                openerRegexes.addAll(buildOpenerRegexes(loaded.bannedOpeners))
                wordReplaceRegexes.clear()
                wordReplaceRegexes.addAll(buildWordRegexes(loaded.formalReplacements))
            }
        }.onFailure {
            Log.w(TAG, "Using built-in human style defaults", it)
        }
    }

    /**
     * Zero-latency cleaner for live voice and chat replies.
     */
    fun clean(raw: String, mode: TutorStyleMode = TutorStyleMode.FRIEND): String {
        if (raw.isBlank()) return ""
        var text = raw.trim()

        // Strip markdown emphasis/code formatting that sounds unnatural in speech and chat.
        text = text
            .replace("**", "")
            .replace("__", "")
            .replace("`", "")
            .replace(Regex("""(?<!\w)\*(?!\s)(.*?)(?<!\s)\*(?!\w)"""), "$1")
            .replace(Regex("""(?m)^\s*[-*•]\s+"""), "")

        val currentPack: HumanStylePack
        val openers: List<Regex>
        val replacements: List<Pair<Regex, String>>
        synchronized(this) {
            currentPack = pack
            openers = openerRegexes.toList()
            replacements = wordReplaceRegexes.toList()
        }

        // Strip up to 2 stacked cliché AI openers ("Certainly! I'd be happy to...").
        repeat(2) {
            var changed = false
            for (rx in openers) {
                val stripped = rx.replaceFirst(text, "")
                if (stripped.length != text.length) {
                    text = stripped.trimStart()
                    changed = true
                    break
                }
            }
            if (!changed) return@repeat
        }

        // Replace stiff/formal AI words while matching simple capitalization.
        for ((rx, replacement) in replacements) {
            text = rx.replace(text) { match ->
                val src = match.value
                if (src.isNotEmpty() && src[0].isUpperCase()) {
                    replacement.replaceFirstChar { it.uppercase() }
                } else {
                    replacement
                }
            }
        }

        // Drop sentences containing banned cliché questions.
        val sentences = text.split(Regex("""(?<=[.!?])\s+""")).map { it.trim() }.filter { it.isNotEmpty() }
        if (sentences.size > 1) {
            val filtered = sentences.filterNot { sentence ->
                val lower = sentence.lowercase()
                currentPack.bannedClicheQuestions.any { banned -> lower.contains(banned) }
            }
            if (filtered.isNotEmpty()) {
                text = filtered.joinToString(" ")
            }
        } else if (sentences.size == 1) {
            val lower = sentences[0].lowercase()
            if (currentPack.bannedClicheQuestions.any { lower.contains(it) }) {
                text = if (mode == TutorStyleMode.FRIEND) {
                    currentPack.friendReactions.random()
                } else {
                    currentPack.teachingOpeners.random()
                }
            }
        }

        text = text.replace(Regex("""\s{2,}"""), " ").trim()
        if (text.isNotEmpty() && text[0].isLowerCase()) {
            text = text.replaceFirstChar { it.uppercase() }
        }
        return text
    }

    /**
     * Rolls the ~75% follow-up question pacing for text/voice turns.
     */
    fun shouldAskFollowUpThisTurn(): Boolean = Random.nextInt(4) != 0

    /**
     * Builds the system/turn style prompt for Friend Mode vs Teaching Mode.
     */
    fun styleInstruction(
        mode: TutorStyleMode,
        askFollowUpThisTurn: Boolean? = null
    ): String {
        val currentPack = synchronized(this) { pack }
        val sampleReactions = currentPack.friendReactions.take(4).joinToString(" / ")
        val bannedLine =
            "Never use cliché AI openers (\"Great question!\", \"Certainly!\", \"Absolutely!\", \"I'd be happy to\"), " +
                "formal words (delve, crucial, utilize), markdown **, or cliché questions " +
                "(\"what's been the highlight of your day\", \"how does that make you feel\", \"what are your hobbies\")."

        return when (mode) {
            TutorStyleMode.FRIEND -> buildString {
                append("MODE: FRIEND. Talk like a real human friend — warm, relaxed, casual contractions (I'm, don't, that's, you're), ")
                append("and genuine reactions (like: $sampleReactions). ")
                append("If the learner says a wrong sentence or awkward word, correct it gently and casually right inside the chat ")
                append("(e.g., \"Btw, say 'X' instead of 'Y' — sounds more natural\"). ")
                when (askFollowUpThisTurn) {
                    true -> append("End with one short, natural follow-up question. ")
                    false -> append("Do NOT ask a question this turn — just react or share a quick natural comment. ")
                    null -> append("Ask a natural follow-up question in about 75% of your replies, and just react or comment naturally in the other ~25%. ")
                }
                append(bannedLine)
            }
            TutorStyleMode.TEACHING -> buildString {
                append("MODE: TEACHING. Act as a clear, encouraging English coach — keep your tone human and natural with contractions, ")
                append("and actively coach grammar, word choice, and pronunciation when helpful ")
                append("(e.g., \"You said X — better way: Y. Try saying it like...\"). ")
                when (askFollowUpThisTurn) {
                    true -> append("End with one short practice question or prompt to try the improved phrase. ")
                    false -> append("Do NOT ask a question this turn — give clear, encouraging coaching and a quick example. ")
                    null -> append("Ask a short practice question in about 75% of your replies, and just coach/give an example in the other ~25%. ")
                }
                append(bannedLine)
            }
        }
    }
}
