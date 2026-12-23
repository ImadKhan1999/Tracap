package com.tracap.app.ui.screens.mock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.tracap.data.model.MockRule
import com.tracap.data.model.RuleMatcher

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MockRulesScreen(navController: NavHostController, viewModel: MockRulesViewModel = hiltViewModel()) {
    val rules by viewModel.rules.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Mock responses") },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    "Answer matching requests from a canned response instead of the network. The body supports " +
                        "{{host}}, {{path}}, {{method}} and {{timestamp}} placeholders.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item { MockEditor(onSave = viewModel::save) }
            if (rules.isNotEmpty()) {
                item { Text("Mocks", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
            }
            items(rules, key = { it.id }) { rule ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(rule.name, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${rule.statusCode} · ${rule.matcher.hostPattern}${rule.matcher.pathPattern}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = rule.enabled, onCheckedChange = { viewModel.toggle(rule) })
                    IconButton(onClick = { viewModel.delete(rule) }) { Icon(Icons.Filled.Delete, contentDescription = "Delete") }
                }
            }
        }
    }
}

@Composable
private fun MockEditor(onSave: (MockRule) -> Unit) {
    var name by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("*") }
    var path by remember { mutableStateOf("*") }
    var status by remember { mutableStateOf("200") }
    var contentType by remember { mutableStateOf("application/json") }
    var body by remember { mutableStateOf("{}") }
    var delay by remember { mutableStateOf("0") }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("New mock", fontWeight = FontWeight.SemiBold)
            OutlinedTextField(name, { name = it }, label = { Text("Name") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(host, { host = it }, label = { Text("Host pattern") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(path, { path = it }, label = { Text("Path pattern") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(status, { status = it.filter(Char::isDigit) }, label = { Text("Status code") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(contentType, { contentType = it }, label = { Text("Content-Type") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(body, { body = it }, label = { Text("Response body") }, modifier = Modifier.fillMaxWidth(), minLines = 3)
            OutlinedTextField(delay, { delay = it.filter(Char::isDigit) }, label = { Text("Delay (ms)") }, modifier = Modifier.fillMaxWidth())
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        onSave(
                            MockRule(
                                name = name,
                                matcher = RuleMatcher(hostPattern = host.ifBlank { "*" }, pathPattern = path.ifBlank { "*" }),
                                statusCode = status.toIntOrNull() ?: 200,
                                headers = mapOf("Content-Type" to contentType.ifBlank { "application/json" }),
                                body = body,
                                delayMs = delay.toLongOrNull() ?: 0,
                            ),
                        )
                        name = ""
                    }
                },
            ) { Text("Add mock") }
        }
    }
}
