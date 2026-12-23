package com.tracap.app.ui.screens.cert

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tracap.core.cert.CertificateManager
import com.tracap.core.root.RootDetector
import com.tracap.core.root.RootManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

@HiltViewModel
class CertificateViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val certManager: CertificateManager,
    private val rootManager: RootManager,
) : ViewModel() {

    val rootStatus: StateFlow<RootDetector.RootStatus> = rootManager.status
    val rootFeaturesEnabled: StateFlow<Boolean> = rootManager.rootFeaturesEnabled

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    init { viewModelScope.launch { rootManager.refreshStatus() } }

    /** Write the CA to a shareable cache file and return it. */
    fun exportCaCertificate(): File {
        val file = File(context.cacheDir, "tracap-ca.crt")
        file.writeText(certManager.caCertificatePem())
        return file
    }

    fun saveCaCertificate(target: android.net.Uri) = viewModelScope.launch(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openOutputStream(target)?.use { it.write(certManager.caCertificatePem().toByteArray()) }
                ?: error("cannot open file")
        }.onSuccess { _message.value = "Saved. Install it from system settings, then restart capture." }
            .onFailure { _message.value = "Could not save the certificate: ${it.message}" }
    }

    fun installSystemCa() = viewModelScope.launch {
        _message.value = when (val outcome = rootManager.installSystemCa()) {
            is RootManager.Outcome.Success -> "System CA installed: ${outcome.detail}"
            is RootManager.Outcome.FellBack -> "Fell back to manual install: ${outcome.detail}"
            RootManager.Outcome.NotEligible -> "Enable root features on a rooted device first."
        }
    }

    fun clearMessage() { _message.value = null }
}
