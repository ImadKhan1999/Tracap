package com.tracap.app.ui.screens.roottools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.tracap.app.ui.components.EnumDropdown
import com.tracap.app.ui.components.LabeledSwitch
import com.tracap.core.root.CertPinningBypass

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RootToolsScreen(navController: NavHostController, viewModel: RootToolsViewModel = hiltViewModel()) {
    val rootStatus by viewModel.rootStatus.collectAsStateWithLifecycle()
    val rootEnabled by viewModel.rootEnabled.collectAsStateWithLifecycle()
    val apps by viewModel.apps.collectAsStateWithLifecycle()
    val backends by viewModel.backends.collectAsStateWithLifecycle()
    val activeBypass by viewModel.activeBypass.collectAsStateWithLifecycle()
    val iptablesRules by viewModel.iptablesRules.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    var targetPackage by remember { mutableStateOf("") }
    var backend by remember { mutableStateOf(CertPinningBypass.Backend.SYSTEM_TRUST) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Root tools") },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(12.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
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
            LabeledSwitch("Enable root features", rootEnabled, enabled = rootStatus.isRooted) { viewModel.setRootEnabled(it) }
            Text(
                "Root features are off until the device is rooted and you turn them on. Every change is scoped, " +
                    "logged and reversible.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // -- Certificate pinning bypass --
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Certificate pinning bypass", fontWeight = FontWeight.SemiBold)
                    Text(
                        "For an app you are debugging, relax its TLS certificate check so Tracap can decrypt it even " +
                            "when it pins. Only that app's verification hooks are touched. The built-in backend needs " +
                            "root; Frida or LSPosed are used when you already have them installed.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    backends.forEach { b ->
                        Text(
                            "• ${b.backend}: ${if (b.available) "available" else "unavailable"} — ${b.detail}",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    EnumDropdown("Backend", CertPinningBypass.Backend.entries, backend) { backend = it }
                    EnumDropdown(
                        "Target app",
                        listOf("") + apps.map { it.packageName },
                        targetPackage,
                    ) { targetPackage = it }
                    Button(
                        onClick = { if (targetPackage.isNotBlank()) viewModel.toggleBypass(targetPackage, backend) },
                        enabled = rootEnabled && targetPackage.isNotBlank(),
                    ) { Text(if (targetPackage in activeBypass) "Disable for this app" else "Enable for this app") }
                    if (activeBypass.isNotEmpty()) {
                        Text("Active: ${activeBypass.keys.joinToString()}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            // -- iptables redirect rules --
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Root capture (iptables redirect)", fontWeight = FontWeight.SemiBold)
                    Text(
                        "On a rooted device Tracap can redirect outbound traffic to its proxy with iptables NAT rules " +
                            "instead of a VPN, which frees the VPN slot for another app. It only ever adds or removes " +
                            "its own tagged rules. Inspect or clean them here.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = viewModel::refreshIptables, enabled = rootEnabled) { Text("Inspect rules") }
                        OutlinedButton(onClick = viewModel::cleanIptables, enabled = rootEnabled) { Text("Clean up") }
                    }
                    if (iptablesRules.isNotBlank()) {
                        Text(
                            iptablesRules,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 160.dp).verticalScroll(rememberScrollState()),
                        )
                    }
                }
            }

            message?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                TextButton(onClick = viewModel::clearMessage) { Text("Dismiss") }
            }
        }
    }
}
