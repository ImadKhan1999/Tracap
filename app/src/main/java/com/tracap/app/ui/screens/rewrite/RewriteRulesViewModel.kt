package com.tracap.app.ui.screens.rewrite

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tracap.data.model.RewriteRule
import com.tracap.data.repository.RulesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class RewriteRulesViewModel @Inject constructor(private val repository: RulesRepository) : ViewModel() {

    val rules: StateFlow<List<RewriteRule>> =
        repository.observeRewrites().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun save(rule: RewriteRule) = viewModelScope.launch { repository.upsert(rule) }

    fun toggle(rule: RewriteRule) = viewModelScope.launch { repository.upsert(rule.copy(enabled = !rule.enabled)) }

    fun delete(rule: RewriteRule) = viewModelScope.launch { repository.delete(rule.id) }
}
