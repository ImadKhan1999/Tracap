package com.tracap.app.ui.screens.dns

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DnsScreen(navController: NavHostController, viewModel: DnsViewModel = hiltViewModel()) {
    val dns by viewModel.dns.collectAsStateWithLifecycle()
    val quic by viewModel.quic.collectAsStateWithLifecycle()

    Scaffold(topBar = {
        TopAppBar(title = { Text("DNS & QUIC") }, actions = { TextButton(onClick = viewModel::clear) { Text("Clear") } })
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item {
                Text("DNS queries (${dns.size})", fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(12.dp))
            }
            items(dns.reversed()) { record ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(record.recordType, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Text(record.queryName, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (record.resolvedAddresses.isNotEmpty()) {
                        Text("→ ${record.resolvedAddresses.joinToString(", ")} (TTL ${record.ttlSeconds}s)",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(record.responseCode, style = MaterialTheme.typography.labelSmall)
                }
                HorizontalDivider()
            }
            if (quic.isNotEmpty()) {
                item {
                    Text("QUIC / HTTP-3 flows (${quic.size}) — encrypted, labelled only",
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(12.dp))
                }
                items(quic.reversed()) { flow ->
                    Text("${flow.host} — QUIC v${flow.version}",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                    HorizontalDivider()
                }
            }
        }
    }
}
