package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class CallHistoryMessage(
    val fromUser: Boolean,
    val text: String,
    val punjabiTranslation: String? = null
)

data class SavedCallRecord(
    val id: String = UUID.randomUUID().toString(),
    val scenarioTitle: String,
    val voiceEngineLabel: String,
    val durationSeconds: Int,
    val createdAtMs: Long = System.currentTimeMillis(),
    val messages: List<CallHistoryMessage>
)

/**
 * Private on-device storage (filesDir/call_history.json) for full Live Call chat transcripts.
 * Saves immediately when a call ends — works offline and needs zero storage permissions.
 */
class CallHistoryStore(context: Context) {
    private val file = File(context.applicationContext.filesDir, "call_history.json")
    private val _records = MutableStateFlow(readAll())
    val records: StateFlow<List<SavedCallRecord>> = _records.asStateFlow()

    fun saveCall(
        scenarioTitle: String,
        voiceEngineLabel: String,
        durationSeconds: Int,
        messages: List<CallHistoryMessage>
    ) {
        if (messages.isEmpty()) return
        val newRecord = SavedCallRecord(
            scenarioTitle = scenarioTitle,
            voiceEngineLabel = voiceEngineLabel,
            durationSeconds = durationSeconds,
            messages = messages
        )
        val updated = (listOf(newRecord) + _records.value).take(100)
        _records.value = updated
        writeAll(updated)
    }

    fun deleteCall(id: String) {
        val updated = _records.value.filterNot { it.id == id }
        _records.value = updated
        writeAll(updated)
    }

    fun deleteCalls(ids: Set<String>) {
        if (ids.isEmpty()) return
        val updated = _records.value.filterNot { it.id in ids }
        _records.value = updated
        writeAll(updated)
    }

    fun deleteAllCalls() {
        _records.value = emptyList()
        writeAll(emptyList())
    }

    private fun readAll(): List<SavedCallRecord> = runCatching {
        if (!file.exists()) return emptyList()
        val arr = JSONArray(file.readText())
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val msgsArr = obj.optJSONArray("messages") ?: JSONArray()
                val msgs = buildList {
                    for (j in 0 until msgsArr.length()) {
                        val m = msgsArr.optJSONObject(j) ?: continue
                        add(
                            CallHistoryMessage(
                                fromUser = m.optBoolean("fromUser", false),
                                text = m.optString("text"),
                                punjabiTranslation = m.optString("punjabiTranslation").takeIf { it.isNotBlank() }
                            )
                        )
                    }
                }
                add(
                    SavedCallRecord(
                        id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                        scenarioTitle = obj.optString("scenarioTitle").ifBlank { "Live Call" },
                        voiceEngineLabel = obj.optString("voiceEngineLabel").ifBlank { "Built-in" },
                        durationSeconds = obj.optInt("durationSeconds", 0),
                        createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
                        messages = msgs
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun writeAll(list: List<SavedCallRecord>) {
        runCatching {
            val arr = JSONArray()
            list.forEach { rec ->
                val msgsArr = JSONArray()
                rec.messages.forEach { m ->
                    msgsArr.put(
                        JSONObject().apply {
                            put("fromUser", m.fromUser)
                            put("text", m.text)
                            if (!m.punjabiTranslation.isNullOrBlank()) {
                                put("punjabiTranslation", m.punjabiTranslation)
                            }
                        }
                    )
                }
                arr.put(
                    JSONObject().apply {
                        put("id", rec.id)
                        put("scenarioTitle", rec.scenarioTitle)
                        put("voiceEngineLabel", rec.voiceEngineLabel)
                        put("durationSeconds", rec.durationSeconds)
                        put("createdAtMs", rec.createdAtMs)
                        put("messages", msgsArr)
                    }
                )
            }
            file.writeText(arr.toString())
        }
    }
}
