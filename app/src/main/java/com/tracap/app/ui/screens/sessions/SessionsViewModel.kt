package com.tracap.app.ui.screens.sessions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tracap.data.entity.SessionEntity
import com.tracap.data.repository.TrafficRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SessionsViewModel @Inject constructor(private val repository: TrafficRepository) : ViewModel() {

    val sessions: StateFlow<List<SessionEntity>> =
        repository.observeSessions().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun startSession(name: String) {
        viewModelScope.launch { repository.startSession(name.ifBlank { "Session" }) }
    }

    fun endSession(id: Long) {
        viewModelScope.launch { repository.endSession(id) }
    }

    fun delete(id: Long) {
        viewModelScope.launch { repository.deleteSession(id) }
    }
}
