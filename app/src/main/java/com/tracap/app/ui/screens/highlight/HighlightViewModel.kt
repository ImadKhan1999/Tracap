package com.tracap.app.ui.screens.highlight

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tracap.data.dao.RuleDao
import com.tracap.data.entity.RuleEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HighlightViewModel @Inject constructor(private val ruleDao: RuleDao) : ViewModel() {

    companion object { const val TYPE = "HIGHLIGHT" }

    val rules: StateFlow<List<RuleEntity>> =
        ruleDao.observeByType(TYPE).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun add(name: String, hostPattern: String, colorArgb: Int) {
        viewModelScope.launch {
            ruleDao.insert(RuleEntity(name = name, type = TYPE, hostPattern = hostPattern, colorArgb = colorArgb))
        }
    }

    fun toggle(rule: RuleEntity) {
        viewModelScope.launch { ruleDao.update(rule.copy(enabled = !rule.enabled)) }
    }

    fun delete(rule: RuleEntity) {
        viewModelScope.launch { ruleDao.delete(rule) }
    }
}
