package com.tracap.app.ui.screens.diff

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tracap.data.model.TrafficEntry
import com.tracap.data.repository.TrafficRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** Simple line-based diff between two captured exchanges. */
@HiltViewModel
class DiffViewModel @Inject constructor(private val repository: TrafficRepository) : ViewModel() {

    val entries: StateFlow<List<TrafficEntry>> =
        repository.observeRecent(500).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** List entries carry no bodies, so load the complete exchange to compare. */
    suspend fun load(entry: TrafficEntry): TrafficEntry = repository.getEntry(entry.id) ?: entry

    enum class Op { SAME, ADDED, REMOVED }
    data class DiffLine(val op: Op, val text: String)

    fun diff(left: TrafficEntry?, right: TrafficEntry?): List<DiffLine> {
        if (left == null || right == null) return emptyList()
        val a = render(left).lines()
        val b = render(right).lines()
        val result = ArrayList<DiffLine>()
        val max = maxOf(a.size, b.size)
        for (i in 0 until max) {
            val la = a.getOrNull(i)
            val lb = b.getOrNull(i)
            when {
                la == lb && la != null -> result += DiffLine(Op.SAME, la)
                la != null && (lb == null || la != lb) -> result += DiffLine(Op.REMOVED, la)
            }
            if (lb != null && la != lb) result += DiffLine(Op.ADDED, lb)
        }
        return result
    }

    private fun render(e: TrafficEntry): String = buildString {
        appendLine("${e.method} ${e.url}")
        appendLine("Status: ${e.statusCode} ${e.statusMessage}")
        e.responseHeaders.forEach { (k, v) -> appendLine("$k: $v") }
        appendLine()
        append(e.responseBody?.decodeToString() ?: "")
    }
}
