package com.tracap.app.ui.screens.roottools

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tracap.core.root.CertPinningBypass
import com.tracap.core.root.RootDetector
import com.tracap.core.root.RootManager
import com.tracap.core.util.InstalledAppsProvider
import com.tracap.data.model.AppInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class RootToolsViewModel @Inject constructor(
    private val rootManager: RootManager,
    private val appsProvider: InstalledAppsProvider,
) : ViewModel() {

    val rootStatus: StateFlow<RootDetector.RootStatus> = rootManager.status
    val rootEnabled: StateFlow<Boolean> = rootManager.rootFeaturesEnabled

    private val _apps = MutableStateFlow<List<AppInfo>>(emptyList())
    val apps: StateFlow<List<AppInfo>> = _apps

    private val _backends = MutableStateFlow<List<CertPinningBypass.BackendStatus>>(emptyList())
    val backends: StateFlow<List<CertPinningBypass.BackendStatus>> = _backends

    /** Package -> active bypass handle, for the apps currently being unpinned. */
    private val _activeBypass = MutableStateFlow<Map<String, String>>(emptyMap())
    val activeBypass: StateFlow<Map<String, String>> = _activeBypass

    private val _iptablesRules = MutableStateFlow("")
    val iptablesRules: StateFlow<String> = _iptablesRules

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    init {
        viewModelScope.launch {
            rootManager.refreshStatus()
            _apps.value = appsProvider.list(includeSystem = false)
            refreshBackends()
        }
    }

    fun setRootEnabled(enabled: Boolean) {
        rootManager.setRootFeaturesEnabled(enabled)
        if (enabled) viewModelScope.launch { refreshBackends() }
    }

    private suspend fun refreshBackends() {
        _backends.value = runCatching { rootManager.certPinningBypass.availableBackends() }.getOrDefault(emptyList())
    }

    fun toggleBypass(pkg: String, backend: CertPinningBypass.Backend) = viewModelScope.launch {
        val current = _activeBypass.value
        val handle = current[pkg]
        if (handle != null) {
            rootManager.certPinningBypass.disable(handle)
            _activeBypass.value = current - pkg
            _message.value = "Pinning bypass disabled for $pkg"
        } else {
            val newHandle = rootManager.certPinningBypass.enable(pkg, backend)
            if (newHandle != null) {
                _activeBypass.value = current + (pkg to newHandle)
                _message.value = "Pinning bypass enabled for $pkg ($backend)"
            } else {
                _message.value = "Could not enable pinning bypass for $pkg"
            }
        }
    }

    fun refreshIptables() = viewModelScope.launch {
        _iptablesRules.value = runCatching { rootManager.iptablesCapture.listTracapRules() }.getOrDefault("")
            .ifBlank { "No Tracap redirect rules are present." }
    }

    fun cleanIptables() = viewModelScope.launch {
        rootManager.iptablesCapture.stop()
        _message.value = "Removed Tracap's iptables redirect rules."
        refreshIptables()
    }

    fun clearMessage() { _message.value = null }
}
