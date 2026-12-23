package com.tracap.core.rules

import com.tracap.data.model.BreakpointRule
import com.tracap.data.model.BreakpointStage
import com.tracap.data.model.TrafficEntry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Pauses a matching request or response and suspends until the UI resolves it with an
 * (optionally edited) entry. The UI observes [pending] and calls [resume]/[drop].
 */
class BreakpointEngine {

    data class Paused(
        val id: Long,
        val stage: BreakpointStage,
        val entry: TrafficEntry,
    )

    private val rules = java.util.concurrent.CopyOnWriteArrayList<BreakpointRule>()
    private val waiters = ConcurrentHashMap<Long, CompletableDeferred<TrafficEntry?>>()
    private val idGen = AtomicLong(0)

    private val _pending = MutableStateFlow<List<Paused>>(emptyList())
    val pending: StateFlow<List<Paused>> = _pending

    fun setRules(newRules: List<BreakpointRule>) { rules.clear(); rules.addAll(newRules) }
    fun add(rule: BreakpointRule) { rules.add(rule) }

    private fun shouldBreak(entry: TrafficEntry, stage: BreakpointStage): Boolean =
        rules.any {
            it.enabled && (it.stage == stage || it.stage == BreakpointStage.BOTH) &&
                RuleMatching.matches(it.matcher, entry)
        }

    /** True if [entry]'s response would be paused, so it has to be buffered first. */
    fun breaksResponse(entry: TrafficEntry): Boolean = shouldBreak(entry, BreakpointStage.RESPONSE)

    /** Force a breakpoint on a specific entry regardless of configured rules (used by triggers). */
    suspend fun forcePause(entry: TrafficEntry, stage: BreakpointStage): TrafficEntry? = pause(entry, stage)

    suspend fun interceptRequest(entry: TrafficEntry): TrafficEntry? {
        if (!shouldBreak(entry, BreakpointStage.REQUEST)) return entry
        return pause(entry, BreakpointStage.REQUEST)
    }

    suspend fun interceptResponse(entry: TrafficEntry): TrafficEntry? {
        if (!shouldBreak(entry, BreakpointStage.RESPONSE)) return entry
        return pause(entry, BreakpointStage.RESPONSE)
    }

    private suspend fun pause(entry: TrafficEntry, stage: BreakpointStage): TrafficEntry? {
        val id = idGen.incrementAndGet()
        val deferred = CompletableDeferred<TrafficEntry?>()
        waiters[id] = deferred
        _pending.value = _pending.value + Paused(id, stage, entry)
        return try {
            deferred.await()
        } finally {
            waiters.remove(id)
            _pending.value = _pending.value.filterNot { it.id == id }
        }
    }

    /** Resume a paused exchange, optionally with an edited [entry]. */
    fun resume(id: Long, entry: TrafficEntry?) { waiters[id]?.complete(entry) }

    /** Drop a paused exchange entirely (connection is aborted). */
    fun drop(id: Long) { waiters[id]?.complete(null) }
}
