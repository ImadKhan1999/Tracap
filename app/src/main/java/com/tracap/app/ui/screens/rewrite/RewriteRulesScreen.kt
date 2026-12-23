package com.tracap.app.ui.screens.rewrite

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
import com.tracap.app.ui.components.EnumDropdown
import com.tracap.data.model.RewriteAction
import com.tracap.data.model.RewriteRule
import com.tracap.data.model.RewriteTarget
import com.tracap.data.model.RuleMatcher

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RewriteRulesScreen(navController: NavHostController, viewModel: RewriteRulesViewModel = hiltViewModel()) {
    val rules by viewModel.rules.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Rewrite rules") },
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
                    "Change matching requests and responses as they pass through: set, add, replace or remove " +
                        "a header, rewrite a body or URL, or override a status code.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item { RewriteEditor(onSave = viewModel::save) }
            if (rules.isNotEmpty()) {
                item { Text("Rules", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
            }
            items(rules, key = { it.id }) { rule ->
                RuleRow(rule, onToggle = { viewModel.toggle(rule) }, onDelete = { viewModel.delete(rule) })
            }
        }
    }
}

@Composable
private fun RewriteEditor(onSave: (RewriteRule) -> Unit) {
    var name by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("*") }
    var path by remember { mutableStateOf("*") }
    var target by remember { mutableStateOf(RewriteTarget.REQUEST_HEADER) }
    var action by remember { mutableStateOf(RewriteAction.SET) }
    var key by remember { mutableStateOf("") }
    var matchValue by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("New rule", fontWeight = FontWeight.SemiBold)
            OutlinedTextField(name, { name = it }, label = { Text("Name") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(host, { host = it }, label = { Text("Host pattern (* wildcards)") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(path, { path = it }, label = { Text("Path pattern") }, modifier = Modifier.fillMaxWidth())
            EnumDropdown("Target", RewriteTarget.entries, target) { target = it }
            EnumDropdown("Action", RewriteAction.entries, action) { action = it }
            OutlinedTextField(key, { key = it }, label = { Text("Header name (for header targets)") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(matchValue, { matchValue = it }, label = { Text("Match value (for body/URL replace)") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(replacement, { replacement = it }, label = { Text("Replacement / new value") }, modifier = Modifier.fillMaxWidth())
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        onSave(
                            RewriteRule(
                                name = name,
                                matcher = RuleMatcher(hostPattern = host.ifBlank { "*" }, pathPattern = path.ifBlank { "*" }),
                                target = target,
                                action = action,
                                key = key,
                                matchValue = matchValue,
                                replacement = replacement,
                            ),
                        )
                        name = ""; key = ""; matchValue = ""; replacement = ""
                    }
                },
            ) { Text("Add rule") }
        }
    }
}

@Composable
private fun RuleRow(rule: RewriteRule, onToggle: () -> Unit, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(rule.name, style = MaterialTheme.typography.bodyMedium)
            Text(
                "${rule.action} ${rule.target} · ${rule.matcher.hostPattern}${rule.matcher.pathPattern}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = rule.enabled, onCheckedChange = { onToggle() })
        IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, contentDescription = "Delete") }
    }
}
