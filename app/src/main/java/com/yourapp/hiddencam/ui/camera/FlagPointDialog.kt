package com.yourapp.hiddencam.ui.camera

import android.content.Context
import androidx.camera.view.PreviewView
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.yourapp.hiddencam.fusion.Finding
import com.yourapp.hiddencam.fusion.ScanSession
import com.yourapp.hiddencam.fusion.SignalType
import com.yourapp.hiddencam.scan.GlintAnalyzer
import com.yourapp.hiddencam.scan.GlintPoint
import com.yourapp.hiddencam.scan.saveGlintFlagPhoto
import com.yourapp.hiddencam.scan.SweepMode

@Composable
fun FlagPointDialog(
    context: Context,
    point: GlintPoint,
    mode: SweepMode,
    previewView: PreviewView?,
    analyzer: GlintAnalyzer?,
    onDismiss: () -> Unit,
    onFailure: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (point.confirmed) "Persistent reflection" else "Unconfirmed reflection") },
        text = {
            Text(
                "Position: ${(point.x * 100).toInt()}%, ${(point.y * 100).toInt()}%. " +
                    "A reflection is not proof of a camera.",
            )
        },
        dismissButton = {
            OutlinedButton(onClick = {
                analyzer?.dismiss(point.id)
                onDismiss()
            }) { Text("Dismiss") }
        },
        confirmButton = {
            Button(onClick = {
                val path = previewView?.bitmap?.let { saveGlintFlagPhoto(context, it, point) }
                if (path == null) {
                    onFailure()
                } else {
                    val ir = mode == SweepMode.IR
                    ScanSession.publish(
                        "glint-${point.id}",
                        listOf(
                            Finding(
                                id = "glint-${point.id}",
                                type = if (ir) SignalType.IR else SignalType.GLINT,
                                title = if (ir) "Flagged IR reflection" else "Flagged glint",
                                detail = "A persistent point was manually flagged at " +
                                    "${(point.x * 100).toInt()}%, ${(point.y * 100).toInt()}% of the frame.",
                                weight = if (ir) 15 else 20,
                                photoPath = path,
                                strong = true,
                            ),
                        ),
                    )
                    analyzer?.dismiss(point.id)
                    onDismiss()
                }
            }) { Text("Flag") }
        },
    )
}
