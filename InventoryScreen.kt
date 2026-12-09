package com.assetinventory.app

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.launch

@Composable
fun InventoryScreen(vm: AssetViewModel, modifier: Modifier = Modifier) {
    val assets by vm.assets.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var toDelete by remember { mutableStateOf<Asset?>(null) }

    val filtered = remember(assets, query) {
        if (query.isBlank()) assets
        else assets.filter { a ->
            listOf(a.barcode, a.category, a.brand, a.desk, a.section)
                .any { it.contains(query.trim(), ignoreCase = true) }
        }
    }

    Column(modifier.fillMaxSize().padding(16.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("${assets.size} assets", style = MaterialTheme.typography.titleLarge)
            Button(
                onClick = {
                    if (assets.isEmpty()) {
                        Toast.makeText(context, "Nothing to export yet", Toast.LENGTH_SHORT).show()
                    } else {
                        scope.launch {
                            try {
                                val file = vm.exportCsv()
                                val uri = FileProvider.getUriForFile(
                                    context, "${context.packageName}.fileprovider", file
                                )
                                val send = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/csv"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(send, "Export to Excel"))
                            } catch (e: Exception) {
                                Toast.makeText(context, "Export failed: ${e.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                },
                modifier = Modifier.height(48.dp)
            ) { Text("Export to Excel") }
        }

        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            label = { Text("Search barcode, desk, section, brand") },
            singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))

        if (filtered.isEmpty()) {
            Text(
                if (assets.isEmpty()) "No assets yet. Go to Scan." else "No matches.",
                modifier = Modifier.padding(top = 24.dp)
            )
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filtered, key = { it.id }) { a ->
                Card(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${a.brand} ${a.category}",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(a.barcode, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Desk ${a.desk}" +
                                    if (a.section.isNotBlank()) "  •  Section ${a.section}" else "",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        IconButton(onClick = { toDelete = a }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete")
                        }
                    }
                }
            }
        }
    }

    toDelete?.let { a ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Delete this asset?") },
            text = { Text("${a.brand} ${a.category}\n${a.barcode}") },
            confirmButton = {
                TextButton(onClick = { vm.delete(a); toDelete = null }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } }
        )
    }
}
