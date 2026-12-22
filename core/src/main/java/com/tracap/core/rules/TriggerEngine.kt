package com.tracap.core.rules

import com.tracap.data.model.TrafficEntry
import com.tracap.data.model.Trigger
import com.tracap.data.model.TriggerActionType
import com.tracap.data.model.TriggerCondition
import java.util.concurrent.CopyOnWriteArrayList

/** Evaluates triggers (condition -> action) against each exchange. */
class TriggerEngine {

    data class Fired(val trigger: Trigger, val entry: TrafficEntry)

    private val triggers = CopyOnWriteArrayList<Trigger>()
    fun setTriggers(list: List<Trigger>) { triggers.clear(); triggers.addAll(list) }
    fun add(t: Trigger) = triggers.add(t)
    fun all(): List<Trigger> = triggers.toList()

    /** Returns the triggers whose condition matches [entry]. */
    fun evaluate(entry: TrafficEntry): List<Fired> =
        triggers.filter { it.enabled && conditionMet(it, entry) }.map { Fired(it, entry) }

    private fun conditionMet(t: Trigger, e: TrafficEntry): Boolean = when (t.condition) {
        TriggerCondition.STATUS_CODE_EQUALS -> e.statusCode == t.conditionValue.toIntOrNull()
        TriggerCondition.STATUS_CODE_GTE -> e.statusCode >= (t.conditionValue.toIntOrNull() ?: Int.MAX_VALUE)
        TriggerCondition.HEADER_PRESENT -> e.responseHeaders.keys.any { it.equals(t.conditionValue, true) } ||
            e.requestHeaders.keys.any { it.equals(t.conditionValue, true) }
        TriggerCondition.HOST_MATCHES -> e.host.contains(t.conditionValue, ignoreCase = true)
        TriggerCondition.BODY_CONTAINS -> bodyText(e).contains(t.conditionValue, ignoreCase = true)
    }

    private fun bodyText(e: TrafficEntry): String =
        (e.responseBody?.let { String(it, Charsets.UTF_8) } ?: "") +
            (e.requestBody?.let { String(it, Charsets.UTF_8) } ?: "")

    fun isAutoBreakpoint(fired: Fired): Boolean = fired.trigger.action == TriggerActionType.AUTO_BREAKPOINT
}
