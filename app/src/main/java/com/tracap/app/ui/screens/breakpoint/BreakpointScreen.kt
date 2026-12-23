package com.tracap.app.ui.screens.breakpoint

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
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.tracap.app.ui.components.EnumDropdown
import com.tracap.core.rules.BreakpointEngine
import com.tracap.data.model.BreakpointStage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BreakpointScreen(navController: NavHostController, viewModel: BreakpointViewModel = hiltViewModel()) {
    val rules by viewModel.rules.collectAsStateWithLifecycle()
    val paused by viewModel.paused.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Breakpoints") },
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
            if (paused.isNotEmpty()) {
                item { Text("Paused now", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
                items(paused, key = { it.id }) { p ->
                    PausedCard(p, onResume = viewModel::resume, onDrop = { viewModel.drop(p) })
                }
            }
            item {
                Text(
                    "Pause matching exchanges so you can inspect and edit them before they continue. A request " +
                        "breakpoint pauses before the server is contacted; a response breakpoint pauses before the " +
                        "app receives the reply.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item { BreakpointEditor(onSave = viewModel::save) }
            if (rules.isNotEmpty()) {
                item { Text("Rules", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
            }
            items(rules, key = { it.id }) { rule ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(rule.name, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${rule.stage} · ${rule.matcher.hostPattern}${rule.matcher.pathPattern}",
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
private fun PausedCard(
    paused: BreakpointEngine.Paused,
    onResume: (BreakpointEngine.Paused, Int?, String) -> Unit,
    onDrop: () -> Unit,
) {
    val entry = paused.entry
    val isResponse = paused.stage == BreakpointStage.RESPONSE
    val initialBody = (if (isResponse) entry.responseBody else entry.requestBody)?.let { String(it, Charsets.UTF_8) } ?: ""
    var body by remember(paused.id) { mutableStateOf(initialBody) }
    var status by remember(paused.id) { mutableStateOf(entry.statusCode.takeIf { it > 0 }?.toString() ?: "200") }

    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${paused.stage}: ${entry.method} ${entry.url}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            if (isResponse) {
                OutlinedTextField(status, { status = it.filter(Char::isDigit) }, label = { Text("Status code") }, modifier = Modifier.fillMaxWidth())
            }
            OutlinedTextField(body, { body = it }, label = { Text(if (isResponse) "Response body" else "Request body") }, modifier = Modifier.fillMaxWidth(), minLines = 3)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onResume(paused, status.toIntOrNull(), body) }) { Text("Resume") }
                OutlinedButton(onClick = onDrop) { Text("Drop") }
            }
        }
    }
}

@Composable
private fun BreakpointEditor(onSave: (String, String, String, BreakpointStage) -> Unit) {
    var name by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("*") }
    var path by remember { mutableStateOf("*") }
    var stage by remember { mutableStateOf(BreakpointStage.REQUEST) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("New breakpoint", fontWeight = FontWeight.SemiBold)
            OutlinedTextField(name, { name = it }, label = { Text("Name") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(host, { host = it }, label = { Text("Host pattern") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(path, { path = it }, label = { Text("Path pattern") }, modifier = Modifier.fillMaxWidth())
            EnumDropdown("Stage", BreakpointStage.entries, stage) { stage = it }
            Button(
                onClick = { if (name.isNotBlank()) { onSave(name, host, path, stage); name = "" } },
            ) { Text("Add breakpoint") }
        }
    }
}
