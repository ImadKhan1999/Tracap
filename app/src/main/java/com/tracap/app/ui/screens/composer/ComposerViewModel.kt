package com.tracap.app.ui.screens.composer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tracap.core.rules.RequestComposer
import com.tracap.data.model.TrafficEntry
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ComposerViewModel @Inject constructor(
    private val composer: RequestComposer,
) : ViewModel() {

    private val _response = MutableStateFlow<TrafficEntry?>(null)
    val response: StateFlow<TrafficEntry?> = _response

    private val _sending = MutableStateFlow(false)
    val sending: StateFlow<Boolean> = _sending

    fun send(
        method: String,
        url: String,
        headersText: String,
        body: String,
        authType: String,
        authA: String,
        authB: String,
    ) {
        val auth = when (authType) {
            "Basic" -> RequestComposer.Auth.Basic(authA, authB)
            "Bearer" -> RequestComposer.Auth.Bearer(authA)
            "Custom" -> RequestComposer.Auth.Custom(authA, authB)
            else -> RequestComposer.Auth.None
        }
        val entry = composer.build(method, url, parseHeaders(headersText), body.ifEmpty { null }, auth)
        viewModelScope.launch {
            _sending.value = true
            _response.value = composer.send(entry)
            _sending.value = false
        }
    }

    private fun parseHeaders(text: String): Map<String, String> =
        text.lines().mapNotNull { line ->
            val idx = line.indexOf(':')
            if (idx <= 0) null else line.substring(0, idx).trim() to line.substring(idx + 1).trim()
        }.toMap()
}
