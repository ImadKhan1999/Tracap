package com.tracap.app.ui.screens.diff

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.tracap.app.ui.theme.MonoTextStyle
import com.tracap.data.model.TrafficEntry
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiffScreen(navController: NavHostController, viewModel: DiffViewModel = hiltViewModel()) {
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var left by remember { mutableStateOf<TrafficEntry?>(null) }
    var right by remember { mutableStateOf<TrafficEntry?>(null) }

    Scaffold(topBar = { TopAppBar(title = { Text("Diff") }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text("Pick two requests", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(12.dp))
            LazyColumn(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                items(entries.take(50), key = { it.id }) { e ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        FilterChip(selected = left?.id == e.id, onClick = { scope.launch { left = viewModel.load(e) } }, label = { Text("A") })
                        Text("  ", Modifier.padding(2.dp))
                        FilterChip(selected = right?.id == e.id, onClick = { scope.launch { right = viewModel.load(e) } }, label = { Text("B") })
                        Text("  ${e.method} ${e.host}${e.path}".take(60),
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 6.dp))
                    }
                }
                val diff = viewModel.diff(left, right)
                if (diff.isNotEmpty()) {
                    item { Text("Diff", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp)) }
                    itemsIndexed(diff) { _, line ->
                        val bg = when (line.op) {
                            DiffViewModel.Op.ADDED -> Color(0x3300C853)
                            DiffViewModel.Op.REMOVED -> Color(0x33D50000)
                            DiffViewModel.Op.SAME -> Color.Transparent
                        }
                        val prefix = when (line.op) {
                            DiffViewModel.Op.ADDED -> "+ "; DiffViewModel.Op.REMOVED -> "- "; else -> "  "
                        }
                        Text(prefix + line.text, style = MonoTextStyle,
                            modifier = Modifier.fillMaxWidth().background(bg).padding(horizontal = 4.dp))
                    }
                }
            }
        }
    }
}
