package com.tracap.app.ui.screens.script

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tracap.app.data.SettingsStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ScriptViewModel @Inject constructor(private val settings: SettingsStore) : ViewModel() {

    /** The saved script, loaded once so the editor can seed its field. */
    val savedScript: StateFlow<String> =
        settings.settings.map { it.scriptSource }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    private val _saved = MutableStateFlow(false)
    val saved: StateFlow<Boolean> = _saved

    fun save(source: String) = viewModelScope.launch {
        settings.setScriptSource(source)
        _saved.value = true
    }

    fun clearSavedFlag() { _saved.value = false }
}
