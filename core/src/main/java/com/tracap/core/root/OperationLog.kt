package com.tracap.core.root

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Append-only, in-app log of every root/system modification Tracap performs, each paired
 * with the exact command needed to reverse it. The UI renders this so the user can undo
 * any change with a single tap.
 */
class OperationLog {

    data class Entry(
        val id: Long,
        val description: String,
        val command: String,
        val undoCommand: String?,
        val success: Boolean,
        val timestampMs: Long = System.currentTimeMillis(),
        val undone: Boolean = false,
    )

    private var counter = 0L
    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries

    fun record(description: String, command: String, undoCommand: String?, success: Boolean): Entry {
        val entry = Entry(++counter, description, command, undoCommand, success)
        _entries.value = _entries.value + entry
        return entry
    }

    fun markUndone(id: Long) {
        _entries.value = _entries.value.map { if (it.id == id) it.copy(undone = true) else it }
    }

    /** Entries that still have a reversible action available. */
    fun reversible(): List<Entry> = _entries.value.filter { it.undoCommand != null && !it.undone && it.success }
}
