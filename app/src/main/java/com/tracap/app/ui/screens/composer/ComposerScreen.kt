package com.tracap.app.ui.screens.composer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import com.tracap.app.ui.components.StatusTag
import com.tracap.app.ui.theme.MonoTextStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComposerScreen(navController: NavHostController, viewModel: ComposerViewModel = hiltViewModel()) {
    val response by viewModel.response.collectAsStateWithLifecycle()
    val sending by viewModel.sending.collectAsStateWithLifecycle()
    var method by remember { mutableStateOf("GET") }
    var url by remember { mutableStateOf("https://") }
    var headers by remember { mutableStateOf("Accept: application/json") }
    var body by remember { mutableStateOf("") }
    var authType by remember { mutableStateOf("None") }
    var authA by remember { mutableStateOf("") }
    var authB by remember { mutableStateOf("") }

    Scaffold(topBar = { TopAppBar(title = { Text("Composer") }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(method, { method = it.uppercase() }, label = { Text("Method") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(url, { url = it }, label = { Text("URL") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(headers, { headers = it }, label = { Text("Headers (one per line)") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(body, { body = it }, label = { Text("Body") }, modifier = Modifier.fillMaxWidth())

            Text("Auth", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("None", "Basic", "Bearer", "Custom").forEach { t ->
                    FilterChip(selected = authType == t, onClick = { authType = t }, label = { Text(t) })
                }
            }
            when (authType) {
                "Basic" -> {
                    OutlinedTextField(authA, { authA = it }, label = { Text("Username") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(authB, { authB = it }, label = { Text("Password") }, modifier = Modifier.fillMaxWidth())
                }
                "Bearer" -> OutlinedTextField(authA, { authA = it }, label = { Text("Token") }, modifier = Modifier.fillMaxWidth())
                "Custom" -> {
                    OutlinedTextField(authA, { authA = it }, label = { Text("Header name") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(authB, { authB = it }, label = { Text("Header value") }, modifier = Modifier.fillMaxWidth())
                }
            }

            Button(onClick = { viewModel.send(method, url, headers, body, authType, authA, authB) }, enabled = !sending) {
                Text(if (sending) "Sending…" else "Send")
            }

            response?.let { r ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusTag(r.statusCode); Text(r.statusMessage)
                        }
                        Text(r.responseBody?.decodeToString()?.take(2000) ?: "(no body)",
                            style = MonoTextStyle, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
        }
    }
}
