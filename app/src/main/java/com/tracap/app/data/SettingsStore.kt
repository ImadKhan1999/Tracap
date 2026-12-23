package com.tracap.app.data

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** The capture preferences that must survive restarts: decryption, the per-app filter and the script. */
data class AppSettings(
    val sslDecryptEnabled: Boolean = true,
    val perAppFilterEnabled: Boolean = false,
    /** When true the selected packages are the only ones captured; when false they are excluded. */
    val filterAllowMode: Boolean = true,
    val selectedPackages: Set<String> = emptySet(),
    val scriptSource: String = "",
)

/**
 * Persists [AppSettings] in SharedPreferences and exposes it as a flow. SharedPreferences is used
 * rather than DataStore to avoid a bundled native library that is not aligned for 16 KB memory
 * pages (required on Android 15+). All writes go through this class, so an in-memory state flow
 * stays authoritative without a change listener.
 */
@Singleton
class SettingsStore @Inject constructor(@ApplicationContext context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences("tracap-settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun load() = AppSettings(
        sslDecryptEnabled = prefs.getBoolean(SSL_DECRYPT, true),
        perAppFilterEnabled = prefs.getBoolean(PER_APP, false),
        filterAllowMode = prefs.getBoolean(ALLOW_MODE, true),
        selectedPackages = prefs.getStringSet(PACKAGES, emptySet()).orEmpty().toSet(),
        scriptSource = prefs.getString(SCRIPT, "").orEmpty(),
    )

    fun setSslDecrypt(enabled: Boolean) = update { it.copy(sslDecryptEnabled = enabled) }
    fun setPerAppFilter(enabled: Boolean) = update { it.copy(perAppFilterEnabled = enabled) }
    fun setFilterAllowMode(allow: Boolean) = update { it.copy(filterAllowMode = allow) }
    fun setSelectedPackages(packages: Set<String>) = update { it.copy(selectedPackages = packages) }
    fun setScriptSource(source: String) = update { it.copy(scriptSource = source) }

    private fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        prefs.edit()
            .putBoolean(SSL_DECRYPT, next.sslDecryptEnabled)
            .putBoolean(PER_APP, next.perAppFilterEnabled)
            .putBoolean(ALLOW_MODE, next.filterAllowMode)
            .putStringSet(PACKAGES, next.selectedPackages)
            .putString(SCRIPT, next.scriptSource)
            .apply()
    }

    private companion object {
        const val SSL_DECRYPT = "ssl_decrypt"
        const val PER_APP = "per_app_filter"
        const val ALLOW_MODE = "filter_allow_mode"
        const val PACKAGES = "filter_packages"
        const val SCRIPT = "script_source"
    }
}
