package com.tracap.app.ui.screens.cert

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CertificateScreen(navController: NavHostController, viewModel: CertificateViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val rootStatus by viewModel.rootStatus.collectAsStateWithLifecycle()
    val rootEnabled by viewModel.rootFeaturesEnabled.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    val saveCa = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/x-x509-ca-cert"),
    ) { uri -> uri?.let(viewModel::saveCaCertificate) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Certificate") },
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
                "To decrypt HTTPS, your device must trust the Tracap CA. Follow these steps, then stop and start " +
                    "capture.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Step(1, "Save the certificate to your device.")
                    Button(onClick = { saveCa.launch("tracap-ca.crt") }, modifier = Modifier.fillMaxWidth()) { Text("Save CA certificate") }

                    Step(2, "Open certificate settings and install it under \"CA certificate\". Android will warn you; that warning is expected for a debugging CA.")
                    OutlinedButton(
                        onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) } },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Open security settings") }

                    Step(3, "Restart capture. HTTPS is now decrypted for apps that trust user certificates (most browsers; many apps do not).")
                }
            }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Share to another device", fontWeight = FontWeight.SemiBold)
                    OutlinedButton(
                        onClick = {
                            val file = viewModel.exportCaCertificate()
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "application/x-x509-ca-cert"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(intent, "Export Tracap CA"))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Share CA certificate") }
                }
            }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Trust in every app (rooted devices)", fontWeight = FontWeight.SemiBold)
                    Text(
                        "On a rooted device, Tracap can install the CA into the system trust store with a reversible " +
                            "Magisk overlay, so apps that ignore user-installed certificates trust it too.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text("Device rooted: ${rootStatus.isRooted}", style = MaterialTheme.typography.bodySmall)
                    Button(onClick = viewModel::installSystemCa, enabled = rootStatus.isRooted && rootEnabled, modifier = Modifier.fillMaxWidth()) {
                        Text("Install into system trust store")
                    }
                    if (rootStatus.isRooted && !rootEnabled) {
                        Text("Enable root features in Settings first.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

@Composable
private fun Step(number: Int, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("$number.", fontWeight = FontWeight.Bold)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
