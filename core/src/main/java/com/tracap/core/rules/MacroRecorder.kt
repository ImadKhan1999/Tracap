package com.tracap.core.rules

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Records a sequence of manipulation actions (rule edits, breakpoint resolutions,
 * replays) so they can be replayed as a macro.
 */
class MacroRecorder {

    data class Action(val type: String, val payload: String, val timestampMs: Long = System.currentTimeMillis())
    data class Macro(val name: String, val actions: List<Action>)

    private val _recording = MutableStateFlow(false)
    val recording: StateFlow<Boolean> = _recording
    private val buffer = mutableListOf<Action>()
    private val macros = mutableMapOf<String, Macro>()

    fun start() { buffer.clear(); _recording.value = true }

    fun record(type: String, payload: String) {
        if (_recording.value) buffer.add(Action(type, payload))
    }

    fun stopAndSave(name: String): Macro {
        _recording.value = false
        val macro = Macro(name, buffer.toList())
        macros[name] = macro
        buffer.clear()
        return macro
    }

    fun saved(): List<Macro> = macros.values.toList()
    fun get(name: String): Macro? = macros[name]

    /** Replay a macro by invoking [executor] for each recorded action in order. */
    suspend fun replay(name: String, executor: suspend (Action) -> Unit) {
        macros[name]?.actions?.forEach { executor(it) }
    }
}
