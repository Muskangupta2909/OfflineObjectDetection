package com.example.offlineobjectdetection.presentation.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.offlineobjectdetection.R
import com.example.offlineobjectdetection.presentation.viewmodel.LiveDetectionStatus
import com.example.offlineobjectdetection.presentation.viewmodel.LiveDetectionUiState
import com.example.offlineobjectdetection.ui.theme.OfflineObjectDetectionTheme
import kotlin.math.max
import kotlin.math.roundToInt

private val BoxColors = listOf(
    Color(0xFF00E676),
    Color(0xFF2979FF),
    Color(0xFFFF9100),
    Color(0xFFFF1744),
    Color(0xFFD500F9),
    Color(0xFF00E5FF),
    Color(0xFFFFEA00),
    Color(0xFF76FF03),
)

/**
 * Draws live detection boxes and labels over the camera preview, plus FPS and timing info.
 *
 * Box coordinates are normalised to the upright analysis frame. The preview uses
 * `PreviewView.ScaleType.FILL_CENTER` with the same 4:3 aspect ratio as the analysis frame,
 * so a box is mapped the same way the preview maps its frame: scale by
 * `max(viewWidth / frameWidth, viewHeight / frameHeight)`, then centre (cropping the overflow).
 */
@Composable
fun DetectionOverlay(
    state: LiveDetectionUiState,
    modifier: Modifier = Modifier,
) {
    val textMeasurer = rememberTextMeasurer()
    val labelFormat = stringResource(R.string.detection_label_format)
    val labelStyle = TextStyle(color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.Bold)

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val frameWidth = state.frameWidth.toFloat()
            val frameHeight = state.frameHeight.toFloat()
            if (frameWidth <= 0f || frameHeight <= 0f) return@Canvas

            // Same mapping as PreviewView FILL_CENTER.
            val scale = max(size.width / frameWidth, size.height / frameHeight)
            val offsetX = (size.width - frameWidth * scale) / 2f
            val offsetY = (size.height - frameHeight * scale) / 2f
            val strokeWidth = 3.dp.toPx()
            val padding = 4.dp.toPx()

            state.objects.forEach { detected ->
                val color = BoxColors[detected.classIndex % BoxColors.size]
                val left = detected.left * frameWidth * scale + offsetX
                val top = detected.top * frameHeight * scale + offsetY
                val right = detected.right * frameWidth * scale + offsetX
                val bottom = detected.bottom * frameHeight * scale + offsetY
                if (right <= left || bottom <= top) return@forEach

                drawRect(
                    color = color,
                    topLeft = Offset(left, top),
                    size = Size(right - left, bottom - top),
                    style = Stroke(width = strokeWidth),
                )

                val text = String.format(
                    labelFormat,
                    detected.label,
                    (detected.confidence * 100).roundToInt(),
                )
                val layout = textMeasurer.measure(text, labelStyle)
                val labelWidth = layout.size.width + padding * 2
                val labelHeight = layout.size.height.toFloat()
                // Above the box; inside it if there is no room at the top. Keep it on screen.
                val labelTop = (top - labelHeight).let { if (it < 0f) top else it }
                val labelLeft = left.coerceIn(0f, max(0f, size.width - labelWidth))

                drawRect(
                    color = color,
                    topLeft = Offset(labelLeft, labelTop),
                    size = Size(labelWidth, labelHeight),
                )
                drawText(layout, topLeft = Offset(labelLeft + padding, labelTop))
            }
        }

        val statusText = when (state.status) {
            LiveDetectionStatus.STARTING -> stringResource(R.string.detection_starting)
            LiveDetectionStatus.UNAVAILABLE -> stringResource(R.string.detection_unavailable)
            LiveDetectionStatus.RUNNING -> stringResource(
                R.string.detection_stats,
                state.fps,
                state.inferenceTimeMs,
                state.frameTimeMs,
                state.objects.size,
            )
        }
        Text(
            text = statusText,
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun DetectionOverlayStartingPreview() {
    OfflineObjectDetectionTheme {
        DetectionOverlay(state = LiveDetectionUiState(status = LiveDetectionStatus.STARTING))
    }
}

@Preview(showBackground = true)
@Composable
private fun DetectionOverlayUnavailablePreview() {
    OfflineObjectDetectionTheme {
        DetectionOverlay(state = LiveDetectionUiState(status = LiveDetectionStatus.UNAVAILABLE))
    }
}
