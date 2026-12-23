package com.tracap.app.ui.screens.breakpoint

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tracap.core.rules.BreakpointEngine
import com.tracap.data.model.BreakpointRule
import com.tracap.data.model.BreakpointStage
import com.tracap.data.model.TrafficEntry
import com.tracap.data.repository.RulesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class BreakpointViewModel @Inject constructor(
    private val repository: RulesRepository,
    private val breakpointEngine: BreakpointEngine,
) : ViewModel() {

    val rules: StateFlow<List<BreakpointRule>> =
        repository.observeBreakpoints().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Exchanges currently paused and awaiting the user's decision. */
    val paused: StateFlow<List<BreakpointEngine.Paused>> = breakpointEngine.pending

    fun save(name: String, host: String, path: String, stage: BreakpointStage) = viewModelScope.launch {
        repository.upsert(
            BreakpointRule(
                name = name,
                matcher = com.tracap.data.model.RuleMatcher(hostPattern = host.ifBlank { "*" }, pathPattern = path.ifBlank { "*" }),
                stage = stage,
            ),
        )
    }

    fun toggle(rule: BreakpointRule) = viewModelScope.launch { repository.upsert(rule.copy(enabled = !rule.enabled)) }

    fun delete(rule: BreakpointRule) = viewModelScope.launch { repository.delete(rule.id) }

    /** Resume a paused exchange, replacing the editable body of whichever side is paused. */
    fun resume(paused: BreakpointEngine.Paused, statusCode: Int?, bodyText: String) {
        val bytes = bodyText.toByteArray()
        val edited: TrafficEntry = if (paused.stage == BreakpointStage.RESPONSE) {
            paused.entry.copy(
                statusCode = statusCode ?: paused.entry.statusCode,
                responseBody = bytes,
                responseSize = bytes.size.toLong(),
            )
        } else {
            paused.entry.copy(requestBody = bytes, requestSize = bytes.size.toLong())
        }
        breakpointEngine.resume(paused.id, edited)
    }

    fun drop(paused: BreakpointEngine.Paused) = breakpointEngine.drop(paused.id)
}
