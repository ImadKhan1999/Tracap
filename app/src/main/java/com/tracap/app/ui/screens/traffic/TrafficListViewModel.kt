package com.tracap.app.ui.screens.traffic

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tracap.data.model.TrafficEntry
import com.tracap.data.repository.TrafficRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class TrafficFilter(
    val query: String = "",
    val useRegex: Boolean = false,
    val methods: Set<String> = emptySet(),
    val onlyErrors: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TrafficListViewModel @Inject constructor(
    private val repository: TrafficRepository,
) : ViewModel() {

    private val _filter = MutableStateFlow(TrafficFilter())
    val filter: StateFlow<TrafficFilter> = _filter

    private val _pinned = MutableStateFlow<Set<Long>>(emptySet())
    val pinned: StateFlow<Set<Long>> = _pinned

    private val source = _filter.flatMapLatest { f ->
        if (f.query.isBlank()) repository.observeRecent(1000) else repository.search(f.query)
    }

    val entries: StateFlow<List<TrafficEntry>> =
        combine(source, _filter, _pinned) { list, f, pins ->
            list.filter { entry ->
                (f.methods.isEmpty() || entry.method.uppercase() in f.methods) &&
                    (!f.onlyErrors || entry.statusCode >= 400) &&
                    (f.query.isBlank() || !f.useRegex || matchesRegex(entry, f.query))
            }.sortedByDescending { it.id in pins }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private fun matchesRegex(entry: TrafficEntry, pattern: String): Boolean =
        runCatching { Regex(pattern).containsMatchIn(entry.url) }.getOrDefault(true)

    fun setQuery(query: String) { _filter.value = _filter.value.copy(query = query) }
    fun toggleRegex() { _filter.value = _filter.value.copy(useRegex = !_filter.value.useRegex) }
    fun toggleMethod(method: String) {
        val methods = _filter.value.methods.toMutableSet()
        if (!methods.add(method)) methods.remove(method)
        _filter.value = _filter.value.copy(methods = methods)
    }
    fun toggleOnlyErrors() { _filter.value = _filter.value.copy(onlyErrors = !_filter.value.onlyErrors) }
    fun togglePin(id: Long) {
        val pins = _pinned.value.toMutableSet()
        if (!pins.add(id)) pins.remove(id)
        _pinned.value = pins
    }
}
