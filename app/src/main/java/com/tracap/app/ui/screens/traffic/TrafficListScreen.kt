package com.tracap.app.ui.screens.traffic

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.tracap.app.ui.components.MethodTag
import com.tracap.app.ui.components.StatusTag
import com.tracap.app.ui.navigation.Routes
import com.tracap.app.util.Formatting
import com.tracap.data.model.TrafficEntry

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrafficListScreen(navController: NavHostController, viewModel: TrafficListViewModel = hiltViewModel()) {
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val pinned by viewModel.pinned.collectAsStateWithLifecycle()

    Scaffold(topBar = { TopAppBar(title = { Text("Traffic (${entries.size})") }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = filter.query,
                onValueChange = viewModel::setQuery,
                label = { Text(if (filter.useRegex) "Search (regex)" else "Search host, path, body") },
                singleLine = true,
                trailingIcon = {
                    IconButton(onClick = viewModel::toggleRegex) {
                        Icon(Icons.Filled.FilterList, contentDescription = "Toggle regex",
                            tint = if (filter.useRegex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            )
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("GET", "POST", "PUT", "DELETE").forEach { method ->
                    FilterChip(
                        selected = method in filter.methods,
                        onClick = { viewModel.toggleMethod(method) },
                        label = { Text(method) },
                    )
                }
                FilterChip(selected = filter.onlyErrors, onClick = viewModel::toggleOnlyErrors, label = { Text("4xx/5xx") })
            }
            HorizontalDivider(Modifier.padding(top = 8.dp))
            LazyColumn(Modifier.fillMaxSize()) {
                items(entries, key = { it.id }) { entry ->
                    TrafficRow(entry, pinned = entry.id in pinned,
                        onClick = { navController.navigate(Routes.trafficDetail(entry.id)) },
                        onPin = { viewModel.togglePin(entry.id) })
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun TrafficRow(entry: TrafficEntry, pinned: Boolean, onClick: () -> Unit, onPin: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        MethodTag(entry.method)
        Column(Modifier.weight(1f)) {
            Text(entry.host, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(entry.path, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End) {
            StatusTag(entry.statusCode)
            Text("${Formatting.duration(entry.durationMs)} · ${Formatting.bytes(entry.totalSize)}",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = onPin) {
            Icon(Icons.Filled.PushPin, contentDescription = "Pin",
                tint = if (pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
