package com.yourapp.hiddencam.ui.report

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yourapp.hiddencam.fusion.ReportData

@Composable
fun ReportScreen(report: ReportData) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Final risk report",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
        )

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(text = "Risk score: ${report.score}/100")
                Text(text = "Level: ${report.level}")
                Text("Checked", fontWeight = FontWeight.SemiBold)
                CheckedList(report.coverage)
                Text("Not checked / cannot be detected by phone", fontWeight = FontWeight.SemiBold)
                NotCheckedList(report.coverage)
                report.notes["lan"]?.let { Text("LAN note: $it", style = MaterialTheme.typography.bodySmall) }
                Text(
                    text = "Disclaimer: This application estimates hidden-camera risk and never claims that a room is safe. Risk output is LOW, MEDIUM, or HIGH.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            report.findings.groupBy { it.type }.forEach { (type, findings) ->
                item { Text(type.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                items(findings) { finding ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(text = finding.title, fontWeight = FontWeight.SemiBold)
                            Text(text = finding.detail)
                            if (finding.weight > 0) Text(text = "Weight: ${finding.weight}")
                        }
                    }
                }
            }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("What to do if you find a camera", fontWeight = FontWeight.Bold)
                        Text("Don't touch it. Photograph it in place, document the location and time, and contact the property owner or police.")
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckedList(coverage: com.yourapp.hiddencam.fusion.ScanCoverage) {
    val checked = buildList {
        if (coverage.wifiChecked) add("Wi‑Fi")
        if (coverage.bleChecked) add("Bluetooth LE")
        if (coverage.lanChecked) add("Local network")
        if (coverage.glintChecked) add("Glint sweep")
        if (coverage.irChecked) add("IR sweep")
        if (coverage.checklistChecked) add("Manual checklist")
    }
    Text(checked.ifEmpty { listOf("None yet") }.joinToString("\n") { "• $it" })
}

@Composable
private fun NotCheckedList(coverage: com.yourapp.hiddencam.fusion.ScanCoverage) {
    val unchecked = buildList {
        if (!coverage.wifiChecked) add("Wi‑Fi scan")
        if (!coverage.bleChecked) add("Bluetooth LE scan")
        if (!coverage.lanChecked) add("LAN scan")
        if (!coverage.glintChecked) add("Glint sweep")
        if (!coverage.irChecked) add("IR sweep")
        if (!coverage.checklistChecked) add("Manual checklist")
        add("Cellular cameras")
        add("Offline SD-card cameras without IR LEDs")
        add("Wired cameras on other network segments")
    }
    Text(unchecked.joinToString("\n") { "• $it" }, style = MaterialTheme.typography.bodySmall)
}
