package com.tracap.core.rules

import com.tracap.data.model.TrafficEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Takes a captured request, lets the user modify it, and resends it any number of
 * times, keeping a response history for side-by-side comparison.
 */
class Repeater(private val sender: RequestSender = RequestSender()) {

    data class Attempt(val index: Int, val request: TrafficEntry, val response: TrafficEntry)

    private val _history = MutableStateFlow<List<Attempt>>(emptyList())
    val history: StateFlow<List<Attempt>> = _history

    /** Send [request] once; appends the result to [history] and returns it. */
    suspend fun send(request: TrafficEntry): Attempt {
        val response = sender.send(request)
        val attempt = Attempt(_history.value.size + 1, request, response)
        _history.value = _history.value + attempt
        return attempt
    }

    fun clear() { _history.value = emptyList() }
}
