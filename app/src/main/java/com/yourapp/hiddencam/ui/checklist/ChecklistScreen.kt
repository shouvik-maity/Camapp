package com.yourapp.hiddencam.ui.checklist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yourapp.hiddencam.fusion.Finding
import com.yourapp.hiddencam.fusion.ScanSession
import com.yourapp.hiddencam.fusion.SignalType
import org.json.JSONArray

private data class ChecklistItem(val id: String, val label: String, val hint: String)

@Composable
fun ChecklistScreen() {
    val context = LocalContext.current
    val items = remember(context) {
        val json = context.assets.open("checklist_items.json").bufferedReader().use { it.readText() }
        val array = JSONArray(json)
        List(array.length()) { index ->
            val item = array.getJSONObject(index)
            ChecklistItem(item.getString("id"), item.getString("label"), item.getString("hint"))
        }
    }
    val session by ScanSession.state.collectAsState()

    Column(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Manual checklist", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Inspect these common objects. A suspicious mark adds a low-weight finding; it is not proof of a camera.")
        Text("${session.checklistReviewed.size} of ${items.size} reviewed")
        LazyColumn(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(items, key = { it.id }) { item ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(item.label, fontWeight = FontWeight.SemiBold)
                        Text(item.hint, style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { setItem(item, false, items.size) }) { Text("Clear") }
                            Button(onClick = { setItem(item, true, items.size) }) { Text("Suspicious") }
                        }
                        Text(
                            when (session.checklistReviewed[item.id]) {
                                true -> "Marked suspicious"
                                false -> "Marked clear"
                                null -> "Not reviewed"
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun setItem(
    item: ChecklistItem,
    isSuspicious: Boolean,
    totalItems: Int,
) {
    ScanSession.reviewChecklistItem(item.id, isSuspicious, totalItems)
    val findings = if (isSuspicious) {
        listOf(
            Finding(
                id = "checklist-${item.id}",
                type = SignalType.CHECKLIST,
                title = "Suspicious item: ${item.label}",
                detail = item.hint,
                weight = 10,
            ),
        )
    } else {
        emptyList()
    }
    ScanSession.publish("checklist-${item.id}", findings)
}
