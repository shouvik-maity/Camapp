package com.yourapp.hiddencam.ui.camera

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.yourapp.hiddencam.scan.GlintPoint

@Composable
fun GlintOverlay(
    points: List<GlintPoint>,
    onSelected: (GlintPoint?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier.fillMaxSize().semantics {
            contentDescription = if (points.isEmpty()) {
                "Reflection overlay: no points detected"
            } else {
                "Reflection overlay: ${points.size} points detected"
            }
        }.pointerInput(points) {
            detectTapGestures { tap ->
                onSelected(
                    points.firstOrNull { point ->
                        val dx = point.x * size.width - tap.x
                        val dy = point.y * size.height - tap.y
                        dx * dx + dy * dy < 2_500f
                    },
                )
            }
        },
    ) {
        points.forEach { point ->
            drawCircle(
                color = if (point.confirmed) Color.Cyan else Color.White.copy(alpha = 0.3f),
                radius = if (point.confirmed) 14f else 9f,
                center = Offset(point.x * size.width, point.y * size.height),
            )
        }
    }
}
