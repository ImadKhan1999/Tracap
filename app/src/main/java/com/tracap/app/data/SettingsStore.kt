package com.tracap.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore by preferencesDataStore(name = "tracap-settings")

/** The capture preferences that must survive restarts: decryption, the per-app filter and the script. */
data class AppSettings(
    val sslDecryptEnabled: Boolean = true,
    val perAppFilterEnabled: Boolean = false,
    /** When true the selected packages are the only ones captured; when false they are excluded. */
    val filterAllowMode: Boolean = true,
    val selectedPackages: Set<String> = emptySet(),
    val scriptSource: String = "",
)

/** Persists [AppSettings] in a DataStore and exposes it as a flow. */
@Singleton
class SettingsStore @Inject constructor(@ApplicationContext private val context: Context) {

    val settings: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            sslDecryptEnabled = prefs[SSL_DECRYPT] ?: true,
            perAppFilterEnabled = prefs[PER_APP] ?: false,
            filterAllowMode = prefs[ALLOW_MODE] ?: true,
            selectedPackages = prefs[PACKAGES] ?: emptySet(),
            scriptSource = prefs[SCRIPT] ?: "",
        )
    }

    suspend fun setSslDecrypt(enabled: Boolean) = edit { it[SSL_DECRYPT] = enabled }
    suspend fun setPerAppFilter(enabled: Boolean) = edit { it[PER_APP] = enabled }
    suspend fun setFilterAllowMode(allow: Boolean) = edit { it[ALLOW_MODE] = allow }
    suspend fun setSelectedPackages(packages: Set<String>) = edit { it[PACKAGES] = packages }
    suspend fun setScriptSource(source: String) = edit { it[SCRIPT] = source }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.dataStore.edit(block)
    }

    private companion object {
        val SSL_DECRYPT = booleanPreferencesKey("ssl_decrypt")
        val PER_APP = booleanPreferencesKey("per_app_filter")
        val ALLOW_MODE = booleanPreferencesKey("filter_allow_mode")
        val PACKAGES = stringSetPreferencesKey("filter_packages")
        val SCRIPT = stringPreferencesKey("script_source")
    }
}
