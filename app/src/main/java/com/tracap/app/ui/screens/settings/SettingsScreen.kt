package com.tracap.app.ui.screens.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.tracap.app.BuildConfig
import com.tracap.app.ui.brand.ImadLabsMark
import com.tracap.app.ui.brand.openImadLabsTelegram
import com.tracap.app.ui.navigation.Routes

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(navController: NavHostController, viewModel: SettingsViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val rootStatus by viewModel.rootStatus.collectAsStateWithLifecycle()
    val rootEnabled by viewModel.rootFeaturesEnabled.collectAsStateWithLifecycle()
    val config by viewModel.config.collectAsStateWithLifecycle()
    val opLog by viewModel.operationLog.collectAsStateWithLifecycle()
    val message by viewModel.rootMessage.collectAsStateWithLifecycle()

    val certMessage by viewModel.certMessage.collectAsStateWithLifecycle()
    val saveCa = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/x-x509-ca-cert"),
    ) { uri -> uri?.let(viewModel::saveCaCertificate) }

    Scaffold(topBar = { TopAppBar(title = { Text("Settings") }) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {

            item { SectionTitle("Capture") }
            item {
                ToggleRow("Decrypt HTTPS (TLS MITM)", config.sslDecryptEnabled, viewModel::setSslDecrypt)
            }
            item {
                ToggleRow("Per-app filtering", config.perAppFilterEnabled, viewModel::setPerAppFilter)
            }

            item { SectionTitle("Certificate") }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("To decrypt HTTPS, save the Tracap CA, then in system settings search for \"CA certificate\" and install the saved file. Restart capture afterwards. Only apps that trust user certificates can be decrypted; others are passed through.",
                            style = MaterialTheme.typography.bodySmall)
                        Button(onClick = { saveCa.launch("tracap-ca.crt") }) { Text("Save CA certificate") }
                        certMessage?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                        OutlinedButton(onClick = {
                            val file = viewModel.exportCaCertificate()
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                            val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "application/x-x509-ca-cert"
                                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(android.content.Intent.createChooser(intent, "Export Tracap CA"))
                        }) { Text("Share CA certificate") }
                    }
                }
            }

            item { SectionTitle("Proxy chain") }
            item {
                Text("Forward captured traffic through an upstream HTTP, SOCKS5, or Tor proxy. Configure under advanced build; defaults to direct.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 4.dp))
            }

            item { SectionTitle("Root features") }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            buildString {
                                append("Device rooted: ${rootStatus.isRooted}")
                                if (rootStatus.hasMagisk) append(" · Magisk")
                                if (rootStatus.suReachable) append(" · su OK")
                            },
                            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                        )
                        Text("Root features are reversible, logged, and fall back silently on failure. They never write to /system directly, touch SELinux, or modify system partitions.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        ToggleRow("Enable root features", rootEnabled, viewModel::setRootFeaturesEnabled,
                            enabled = rootStatus.isRooted)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = viewModel::installSystemCa, enabled = rootEnabled) { Text("Install system CA") }
                            OutlinedButton(onClick = viewModel::uninstallSystemCa, enabled = rootEnabled) { Text("Remove") }
                        }
                        TextButton(onClick = viewModel::refreshRoot) { Text("Re-check root status") }
                        message?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            TextButton(onClick = viewModel::clearMessage) { Text("Dismiss") }
                        }
                    }
                }
            }
            if (opLog.isNotEmpty()) {
                item { SectionTitle("System modification log") }
                items(opLog.reversed()) { entry ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.description, style = MaterialTheme.typography.bodySmall)
                            Text(if (entry.undone) "undone" else if (entry.success) "applied" else "failed",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (entry.undoCommand != null && !entry.undone && entry.success) {
                            TextButton(onClick = { viewModel.undo(entry.id) }) { Text("Undo") }
                        }
                    }
                }
            }

            item { SectionTitle("More tools") }
            item { NavRow("Composer") { navController.navigate(Routes.COMPOSER) } }
            item { NavRow("Diff requests") { navController.navigate(Routes.DIFF) } }
            item { NavRow("Highlight rules") { navController.navigate(Routes.HIGHLIGHT) } }
            item { NavRow("Sessions") { navController.navigate(Routes.SESSIONS) } }
            item { HorizontalDivider(Modifier.padding(vertical = 12.dp)) }
            item { SectionTitle("About") }
            item {
                Card(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ImadLabsMark()
                        Text("Tracap ${BuildConfig.VERSION_NAME}, made by ImadLabs", style = MaterialTheme.typography.bodyMedium)
                        Button(onClick = viewModel::checkForUpdates) { Text("Check for updates") }
                        OutlinedButton(onClick = { openImadLabsTelegram(context) }) { Text("Join ImadLabs on Telegram") }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 12.dp, start = 4.dp))
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NavRow(label: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp).clickable(onClick = onClick),
    )
}
