package com.tracap.app.ui.screens.settings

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
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val opLog by viewModel.operationLog.collectAsStateWithLifecycle()
    val message by viewModel.rootMessage.collectAsStateWithLifecycle()

    Scaffold(topBar = { TopAppBar(title = { Text("Settings") }) }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { SectionTitle("Capture") }
            item { ToggleRow("Decrypt HTTPS (TLS MITM)", settings.sslDecryptEnabled, viewModel::setSslDecrypt) }
            item { NavRow("Per-app filter", if (settings.perAppFilterEnabled) "On" else "Off") { navController.navigate(Routes.APP_FILTER) } }
            item { NavRow("Certificate setup") { navController.navigate(Routes.CERTIFICATE) } }

            item { SectionTitle("Traffic rules") }
            item { NavRow("Breakpoints") { navController.navigate(Routes.BREAKPOINT) } }
            item { NavRow("Rewrite rules") { navController.navigate(Routes.REWRITE) } }
            item { NavRow("Mock responses") { navController.navigate(Routes.MOCK) } }
            item { NavRow("Scripting") { navController.navigate(Routes.SCRIPT) } }
            item { NavRow("Highlight rules") { navController.navigate(Routes.HIGHLIGHT) } }

            item { SectionTitle("Root features") }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            buildString {
                                append("Device rooted: ${rootStatus.isRooted}")
                                if (rootStatus.hasMagisk) append(" · Magisk")
                                if (rootStatus.hasKernelSu) append(" · KernelSU")
                                if (rootStatus.hasApatch) append(" · APatch")
                                if (rootStatus.suReachable) append(" · su OK")
                            },
                            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                        )
                        Text(
                            "Root features are reversible, logged, and fall back silently on failure. They never write " +
                                "to /system directly, touch SELinux, or modify system partitions.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        ToggleRow("Enable root features", rootEnabled, viewModel::setRootFeaturesEnabled, enabled = rootStatus.isRooted)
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
            item { NavRow("Pinning bypass & root capture") { navController.navigate(Routes.ROOT_TOOLS) } }
            if (opLog.isNotEmpty()) {
                item { SectionTitle("System modification log") }
                items(opLog.reversed()) { entry ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.description, style = MaterialTheme.typography.bodySmall)
                            Text(
                                if (entry.undone) "undone" else if (entry.success) "applied" else "failed",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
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
    Text(
        text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 12.dp, start = 4.dp),
    )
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
private fun NavRow(label: String, trailing: String? = null, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        trailingContent = trailing?.let { { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp).clickable(onClick = onClick),
    )
}
