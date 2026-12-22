package com.tracap.app.ui.screens.repeater

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tracap.core.rules.Repeater
import com.tracap.data.model.Protocol
import com.tracap.data.model.TrafficEntry
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.net.URI
import javax.inject.Inject

@HiltViewModel
class RepeaterViewModel @Inject constructor(
    private val repeater: Repeater,
) : ViewModel() {

    val history: StateFlow<List<Repeater.Attempt>> = repeater.history

    fun send(method: String, url: String, headersText: String, body: String) {
        val uri = runCatching { URI(url) }.getOrNull() ?: return
        val entry = TrafficEntry(
            protocol = Protocol.HTTP_1_1,
            method = method,
            scheme = uri.scheme ?: "https",
            host = uri.host ?: "",
            port = uri.port.takeIf { it > 0 } ?: if (uri.scheme == "http") 80 else 443,
            path = (uri.rawPath?.ifEmpty { "/" } ?: "/") + (uri.rawQuery?.let { "?$it" } ?: ""),
            requestHeaders = parseHeaders(headersText),
            requestBody = body.takeIf { it.isNotEmpty() }?.toByteArray(),
        )
        viewModelScope.launch { repeater.send(entry) }
    }

    fun clear() = repeater.clear()

    private fun parseHeaders(text: String): Map<String, String> =
        text.lines().mapNotNull { line ->
            val idx = line.indexOf(':')
            if (idx <= 0) null else line.substring(0, idx).trim() to line.substring(idx + 1).trim()
        }.toMap()
}
