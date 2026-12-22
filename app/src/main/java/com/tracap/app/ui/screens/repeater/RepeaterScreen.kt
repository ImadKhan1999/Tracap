package com.tracap.app.ui.screens.repeater

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.tracap.app.ui.components.StatusTag
import com.tracap.app.util.Formatting

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepeaterScreen(navController: NavHostController, viewModel: RepeaterViewModel = hiltViewModel()) {
    val history by viewModel.history.collectAsStateWithLifecycle()
    var method by remember { mutableStateOf("GET") }
    var url by remember { mutableStateOf("https://") }
    var headers by remember { mutableStateOf("Accept: */*") }
    var body by remember { mutableStateOf("") }

    Scaffold(topBar = { TopAppBar(title = { Text("Repeater") }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(method, { method = it.uppercase() }, label = { Text("Method") },
                    modifier = Modifier.width(110.dp), singleLine = true)
                OutlinedTextField(url, { url = it }, label = { Text("URL") }, modifier = Modifier.weight(1f), singleLine = true)
            }
            OutlinedTextField(headers, { headers = it }, label = { Text("Headers (one per line)") },
                modifier = Modifier.fillMaxWidth())
            OutlinedTextField(body, { body = it }, label = { Text("Body") }, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { viewModel.send(method, url, headers, body) }) { Text("Send") }
                OutlinedButton(onClick = viewModel::clear) { Text("Clear history") }
            }
            Text("Responses (${history.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            history.reversed().forEach { attempt ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("#${attempt.index}", fontWeight = FontWeight.Bold)
                            StatusTag(attempt.response.statusCode)
                            Text(Formatting.duration(attempt.response.durationMs))
                            Text(Formatting.bytes(attempt.response.responseSize))
                        }
                        val preview = attempt.response.responseBody?.decodeToString()?.take(300) ?: ""
                        if (preview.isNotEmpty()) Text(preview, style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
        }
    }
}
