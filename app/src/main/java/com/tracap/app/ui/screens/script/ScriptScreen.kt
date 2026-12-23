package com.tracap.app.ui.screens.script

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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController

private const val TEMPLATE = """// Define either function; return the modified object.
function onRequest(req) {
  // req.method, req.host, req.path, req.requestHeaders, req.requestBody
  return req;
}

function onResponse(res) {
  // res.statusCode, res.responseBody
  return res;
}
"""

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScriptScreen(navController: NavHostController, viewModel: ScriptViewModel = hiltViewModel()) {
    val savedScript by viewModel.savedScript.collectAsStateWithLifecycle()
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    var source by remember { mutableStateOf<String?>(null) }

    // Seed the editor from the saved script once it loads.
    LaunchedEffect(savedScript) {
        if (source == null) source = savedScript.ifBlank { TEMPLATE }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Scripting") },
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "Transform each exchange with JavaScript (Mozilla Rhino). The script is sandboxed: no access to " +
                    "Java classes or the file system. Leave it empty to disable scripting.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = source ?: "",
                onValueChange = { source = it; viewModel.clearSavedFlag() },
                label = { Text("Script") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 12,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { viewModel.save(source.orEmpty()) }) { Text("Save") }
                OutlinedButton(onClick = { viewModel.save(""); source = "" }) { Text("Clear") }
            }
            if (saved) {
                Text("Saved. It applies to the next exchange.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}
