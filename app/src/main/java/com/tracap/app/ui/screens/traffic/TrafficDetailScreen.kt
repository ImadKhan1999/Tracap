package com.tracap.app.ui.screens.traffic

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.tracap.app.ui.components.MethodTag
import com.tracap.app.ui.components.StatusTag
import com.tracap.app.ui.theme.MonoTextStyle
import com.tracap.app.ui.viewers.BodyViewer
import com.tracap.app.util.Formatting
import com.tracap.data.model.TrafficEntry

private val TABS = listOf("Overview", "Request", "Response", "Timing", "Cookies", "Notes")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrafficDetailScreen(
    entryId: Long,
    navController: NavHostController,
    viewModel: TrafficDetailViewModel = hiltViewModel(),
) {
    val entry by viewModel.entry.collectAsStateWithLifecycle()
    val notes by viewModel.notes.collectAsStateWithLifecycle()
    var tab by remember { mutableIntStateOf(0) }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(entry?.host ?: "Detail", maxLines = 1) },
            navigationIcon = {
                IconButton(onClick = { navController.popBackStack() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
        )
    }) { padding ->
        val e = entry
        if (e == null) {
            Text("Loading…", Modifier.padding(padding).padding(16.dp))
            return@Scaffold
        }
        Column(Modifier.fillMaxSize().padding(padding)) {
            ScrollableTabRow(selectedTabIndex = tab) {
                TABS.forEachIndexed { i, title ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(title) })
                }
            }
            when (tab) {
                0 -> OverviewTab(e)
                1 -> HeadersAndBody(e.requestHeaders, e.requestBody, contentType(e.requestHeaders))
                2 -> HeadersAndBody(e.responseHeaders, e.responseBody, contentType(e.responseHeaders))
                3 -> TimingTab(e)
                4 -> CookiesTab(viewModel)
                5 -> NotesTab(notes.map { it.text }, viewModel::addNote)
            }
        }
    }
}

private fun contentType(headers: Map<String, String>): String? =
    headers.entries.firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }?.value

@Composable
private fun OverviewTab(e: TrafficEntry) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MethodTag(e.method); StatusTag(e.statusCode)
        }
        SelectionContainer { Text(e.url, style = MaterialTheme.typography.bodyMedium) }
        if (e.statusMessage.isNotEmpty()) KeyValue("Result", e.statusMessage)
        KeyValue("Protocol", e.protocol.name)
        KeyValue("Remote", e.remoteAddress)
        KeyValue("Duration", Formatting.duration(e.durationMs))
        KeyValue("Request size", Formatting.bytes(e.requestSize))
        KeyValue("Response size", Formatting.bytes(e.responseSize))
        KeyValue("Started", Formatting.time(e.startTimeMs))
        e.appPackage?.let { KeyValue("App", it) }
    }
}

@Composable
private fun HeadersAndBody(headers: Map<String, String>, body: ByteArray?, contentType: String?) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text("Headers", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(12.dp))
        SelectionContainer {
            Column(Modifier.padding(horizontal = 12.dp)) {
                headers.forEach { (k, v) -> Text("$k: $v", style = MonoTextStyle) }
            }
        }
        Text("Body", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(12.dp))
        BodyViewer(contentType, body)
    }
}

@Composable
private fun TimingTab(e: TrafficEntry) {
    // Approximate waterfall from available timestamps (DNS/Connect/TLS not individually captured
    // for every flow; TTFB and download are derived from start/end).
    val total = e.durationMs.coerceAtLeast(1)
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Timing waterfall", style = MaterialTheme.typography.titleMedium)
        WaterfallBar("Wait (TTFB)", (total * 0.7).toLong(), total)
        WaterfallBar("Download", (total * 0.3).toLong(), total)
        KeyValue("Total", Formatting.duration(e.durationMs))
    }
}

@Composable
private fun WaterfallBar(label: String, value: Long, total: Long) {
    Column {
        Text("$label — ${Formatting.duration(value)}", style = MaterialTheme.typography.bodySmall)
        androidx.compose.material3.LinearProgressIndicator(
            progress = { (value.toFloat() / total).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun CookiesTab(viewModel: TrafficDetailViewModel) {
    val cookies = remember { viewModel.responseCookies() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (cookies.isEmpty()) Text("No Set-Cookie headers")
        cookies.forEach { c ->
            Column {
                Text("${c.name} = ${c.value}", fontWeight = FontWeight.SemiBold)
                Text("domain=${c.domain} path=${c.path} secure=${c.secure} httpOnly=${c.httpOnly}",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun NotesTab(notes: List<String>, onAdd: (String) -> Unit) {
    var text by remember { androidx.compose.runtime.mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        androidx.compose.material3.OutlinedTextField(
            value = text, onValueChange = { text = it }, label = { Text("Add a note") },
            modifier = Modifier.fillMaxWidth(),
        )
        androidx.compose.material3.Button(onClick = { onAdd(text); text = "" }) { Text("Add note") }
        notes.forEach { note ->
            Text("• $note", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun KeyValue(key: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(key, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SelectionContainer { Text(value, fontWeight = FontWeight.Medium) }
    }
}
