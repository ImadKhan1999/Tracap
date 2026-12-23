package com.tracap.app.ui.update

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tracap.app.BuildConfig
import com.tracap.app.ui.brand.ImadLabsMark
import com.tracap.app.update.UpdateState
import com.tracap.app.update.Updater

/** Shows whatever the updater has to say, on top of any screen. */
@Composable
fun UpdateHost(updater: Updater) {
    val state by updater.state.collectAsStateWithLifecycle()
    when (val s = state) {
        UpdateState.Idle, UpdateState.Checking -> Unit
        is UpdateState.Available -> UpdateDialog(
            title = "Update available",
            onDismiss = updater::dismiss,
            action = "Update now" to { updater.download(s.release) },
            dismissLabel = "Later",
        ) {
            Text("Tracap ${s.release.version} is out. You have ${BuildConfig.VERSION_NAME}.")
            if (s.release.notes.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(s.release.notes, style = MaterialTheme.typography.bodySmall)
            }
        }
        is UpdateState.Downloading -> UpdateDialog(title = "Downloading Tracap ${s.release.version}", onDismiss = {}) {
            LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Text("${(s.progress * 100).toInt()}%")
        }
        is UpdateState.Ready -> UpdateDialog(
            title = "Tracap ${s.release.version} is ready",
            onDismiss = updater::dismiss,
            action = "Install" to { updater.install(s.file) },
            dismissLabel = "Later",
        ) { Text("If Android asks, allow Tracap to install apps, then come back and press Install.") }
        UpdateState.UpToDate -> UpdateDialog(
            title = "You're up to date", onDismiss = updater::dismiss, action = "OK" to updater::dismiss,
        ) { Text("Tracap ${BuildConfig.VERSION_NAME} is the latest version.") }
        is UpdateState.Failed -> UpdateDialog(
            title = "Update failed", onDismiss = updater::dismiss, action = "OK" to updater::dismiss,
        ) { Text(s.message) }
    }
}

@Composable
private fun UpdateDialog(
    title: String,
    onDismiss: () -> Unit,
    action: Pair<String, () -> Unit>? = null,
    dismissLabel: String? = null,
    content: @Composable () -> Unit,
) = AlertDialog(
    onDismissRequest = onDismiss,
    icon = { ImadLabsMark() },
    title = { Text(title) },
    text = { Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) { content() } },
    confirmButton = { action?.let { (label, run) -> Button(onClick = run) { Text(label) } } },
    dismissButton = { dismissLabel?.let { TextButton(onClick = onDismiss) { Text(it) } } },
)
