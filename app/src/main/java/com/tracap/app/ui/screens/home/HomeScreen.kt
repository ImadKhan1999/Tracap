package com.tracap.app.ui.screens.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.tracap.app.util.Formatting
import com.tracap.core.vpn.VpnState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(navController: NavHostController, viewModel: HomeViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val topHosts by viewModel.topHosts.collectAsStateWithLifecycle()
    val protocols by viewModel.protocolBreakdown.collectAsStateWithLifecycle()

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            viewModel.vpnManager.start(context)
        }
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Tracap") }) }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                CaptureControlCard(
                    state = state,
                    onStart = {
                        val prepare = viewModel.vpnManager.prepare(context)
                        if (prepare != null) vpnPermissionLauncher.launch(prepare)
                        else viewModel.vpnManager.start(context)
                    },
                    onStop = { viewModel.vpnManager.stop(context) },
                )
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatCard("Requests", stats.totalRequests.toString(), Modifier.weight(1f))
                    StatCard("Active", stats.activeConnections.toString(), Modifier.weight(1f))
                    StatCard("Errors", stats.errors.toString(), Modifier.weight(1f))
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatCard("Uploaded", Formatting.bytes(stats.bytesUp), Modifier.weight(1f))
                    StatCard("Downloaded", Formatting.bytes(stats.bytesDown), Modifier.weight(1f))
                }
            }
            item { SectionHeader("Protocol breakdown") }
            items(protocols) { p ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(p.protocol.name, style = MaterialTheme.typography.bodyMedium)
                    Text(p.count.toString(), fontWeight = FontWeight.SemiBold)
                }
            }
            item { SectionHeader("Top hosts") }
            items(topHosts) { host ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(host.host.ifEmpty { "(unknown)" }, style = MaterialTheme.typography.bodyMedium)
                    Text(host.count.toString(), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun CaptureControlCard(state: VpnState, onStart: () -> Unit, onStop: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Capture", style = MaterialTheme.typography.titleMedium)
            Text("Status: ${state.name}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (state == VpnState.STARTING || state == VpnState.STOPPING) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            val running = state == VpnState.RUNNING
            Button(onClick = { if (running) onStop() else onStart() }, modifier = Modifier.fillMaxWidth()) {
                Icon(if (running) Icons.Filled.Stop else Icons.Filled.PlayArrow, contentDescription = null)
                Text(if (running) "  Stop capture" else "  Start capture")
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 8.dp))
}
