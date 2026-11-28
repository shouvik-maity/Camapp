package com.yourapp.hiddencam.ui.report

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yourapp.hiddencam.fusion.CoverageState
import com.yourapp.hiddencam.fusion.ReportData
import kotlinx.coroutines.launch

@Composable
fun ReportScreen(
    report: ReportData,
    onSaveReport: suspend () -> Unit = {},
    onSaveBaseline: suspend (String) -> Unit = {},
    onSharePdf: () -> Unit = {},
) {
    var placeName by rememberSaveable { mutableStateOf("") }
    var actionMessage by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val modules = listOf(
        Triple("wifi", "Wi-Fi", report.coverage.wifi),
        Triple("ble", "Bluetooth LE", report.coverage.ble),
        Triple("lan", "Local network", report.coverage.lan),
        Triple("glint", "Glint sweep", report.coverage.glint),
        Triple("ir", "IR sweep", report.coverage.ir),
        Triple("checklist", "Manual checklist", report.coverage.checklist),
    )
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Text("Final risk report", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Card(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Risk score: ${report.score}/100")
                    Text("Level: ${report.level}")
                    Text("Started: ${java.text.DateFormat.getDateTimeInstance().format(report.startedAt)}")
                    Button(onClick = {
                        scope.launch {
                            actionMessage = runCatching { onSaveReport(); "Report saved." }
                                .getOrElse { it.message ?: "Could not save report." }
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Save report") }
                    Button(onClick = {
                        actionMessage = runCatching { onSharePdf(); "PDF is ready to share." }
                            .getOrElse { it.message ?: "Could not create or share PDF." }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Share as PDF") }
                    OutlinedTextField(
                        value = placeName,
                        onValueChange = { placeName = it },
                        label = { Text("Place name for baseline") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    Button(
                        onClick = {
                            scope.launch {
                                actionMessage = runCatching { onSaveBaseline(placeName.trim()); "Baseline saved and selected." }
                                    .getOrElse { it.message ?: "Could not save baseline." }
                            }
                        },
                        enabled = placeName.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Save current scan as baseline for ${placeName.ifBlank { "this place" }}") }
                    actionMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    CoverageGroup("Checked", modules.filter { it.third == CoverageState.DONE }.map { it.second })
                    CoverageGroup(
                        "Partially checked",
                        modules.filter { it.third == CoverageState.PARTIAL }.map { (key, name, _) ->
                            "$name: ${report.notes[key] ?: "incomplete"}"
                        },
                    )
                    CoverageGroup("Not checked", modules.filter { it.third == CoverageState.NOT_RUN }.map { it.second })
                    Text("Cannot be detected by these phone checks", fontWeight = FontWeight.SemiBold)
                    Text("• Cellular cameras\n• Offline SD-card cameras without IR LEDs\n• Wired cameras on other network segments")
                    Text(
                        "Disclaimer: This is an on-device risk estimate, not proof of a camera and not a guarantee of safety.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        if (report.findings.isEmpty()) {
            item { Text("No findings recorded in this scan.") }
        } else {
            report.findings.groupBy { it.type }.forEach { (type, findings) ->
                item { Text(type.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                items(findings) { finding ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(finding.title, fontWeight = FontWeight.SemiBold)
                            Text(finding.detail)
                            if (finding.weight > 0) Text("Weight: ${finding.weight}")
                        }
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("What to do if you find a camera", fontWeight = FontWeight.Bold)
                    Text("Don't touch it. Photograph it in place, document the location and time, and contact the property owner or police.")
                }
            }
        }
    }
}

@Composable
private fun CoverageGroup(title: String, entries: List<String>) {
    Column {
        Text(title, fontWeight = FontWeight.SemiBold)
        Text(entries.ifEmpty { listOf("None") }.joinToString("\n") { "• $it" })
    }
}
