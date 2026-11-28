package com.yourapp.hiddencam.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yourapp.hiddencam.data.ScanDatabase
import kotlinx.coroutines.launch

@Composable
fun HistoryScreen(database: ScanDatabase) {
    val reports by database.scanDao().reports().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { Text("Scan history", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) }
        if (reports.isEmpty()) {
            item { Text("No saved reports yet. Save a report to see it here.") }
        }
        items(reports, key = { it.id }) { report ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(report.name, fontWeight = FontWeight.SemiBold)
                    Text("${report.level} risk · ${report.score}/100")
                    Text(java.text.DateFormat.getDateTimeInstance().format(report.timestamp))
                    Button(onClick = { scope.launch { database.scanDao().deleteReport(report) } }) {
                        Text("Delete report")
                    }
                }
            }
        }
    }
}
