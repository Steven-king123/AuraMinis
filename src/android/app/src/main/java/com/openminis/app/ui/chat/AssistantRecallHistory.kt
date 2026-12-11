package com.openminis.app.ui.chat

import com.openminis.app.memory.AdvancedMemoryRecallSnapshot

/**
 * Bounded, VM-local UI state. No persisted payload and no ChatMessage/AgentMessage metadata.
 * A DB anchor only helps the *same* live VM restore the card if it reloads its transcript.
 */
internal class AssistantRecallHistory private constructor(private val entries: List<Entry>) {
    private data class Entry(
        val sessionId: String,
        val assistantId: String,
        val snapshot: AdvancedMemoryRecallSnapshot,
        val dbId: String? = null,
    )

    fun record(sessionId: String, assistantId: String, snapshot: AdvancedMemoryRecallSnapshot): AssistantRecallHistory {
        if (entries.any { it.sessionId == sessionId && it.assistantId == assistantId }) return this
        return AssistantRecallHistory((entries + Entry(sessionId, assistantId, snapshot)).takeLast(LIMIT))
    }

    fun bindDbRow(sessionId: String, assistantId: String, dbId: String): AssistantRecallHistory {
        val index = entries.indexOfFirst { it.sessionId == sessionId && it.assistantId == assistantId }
        if (index < 0 || entries[index].dbId != null) return this
        val updated = entries.toMutableList()
        updated[index] = updated[index].copy(dbId = dbId)
        return AssistantRecallHistory(updated)
    }

    /** Only look up stable IDs in this exact session. No fallback to position, content or last recall. */
    fun forSession(sessionId: String): Map<String, AdvancedMemoryRecallSnapshot> = buildMap {
        this@AssistantRecallHistory.entries.filter { it.sessionId == sessionId }.forEach { entry ->
            put(entry.assistantId, entry.snapshot)
            entry.dbId?.let { put(it, entry.snapshot) }
        }
    }

    companion object {
        private const val LIMIT = 64
        val EMPTY = AssistantRecallHistory(emptyList())
    }
}
