package com.tracap.app.ui.screens.apps

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tracap.app.data.AppSettings
import com.tracap.app.data.SettingsStore
import com.tracap.core.util.InstalledAppsProvider
import com.tracap.data.model.AppInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AppPickerViewModel @Inject constructor(
    private val appsProvider: InstalledAppsProvider,
    private val settings: SettingsStore,
) : ViewModel() {

    private val _apps = MutableStateFlow<List<AppInfo>>(emptyList())
    val apps: StateFlow<List<AppInfo>> = _apps

    private val _loading = MutableStateFlow(true)
    val loading: StateFlow<Boolean> = _loading

    val settingsState: StateFlow<AppSettings> =
        settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    init {
        viewModelScope.launch {
            _apps.value = appsProvider.list(includeSystem = false)
            _loading.value = false
        }
    }

    fun setEnabled(enabled: Boolean) = viewModelScope.launch { settings.setPerAppFilter(enabled) }

    fun setAllowMode(allow: Boolean) = viewModelScope.launch { settings.setFilterAllowMode(allow) }

    fun togglePackage(pkg: String, selected: Set<String>) = viewModelScope.launch {
        settings.setSelectedPackages(if (pkg in selected) selected - pkg else selected + pkg)
    }
}
