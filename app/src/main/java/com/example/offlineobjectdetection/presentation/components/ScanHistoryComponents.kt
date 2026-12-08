package com.example.offlineobjectdetection.presentation.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.offlineobjectdetection.R
import com.example.offlineobjectdetection.data.model.ScanHistoryItem
import com.example.offlineobjectdetection.ui.theme.AccentGreen
import com.example.offlineobjectdetection.ui.theme.Navy600
import com.example.offlineobjectdetection.ui.theme.Navy700
import com.example.offlineobjectdetection.ui.theme.Navy800
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

/** Result of loading an image file for display. */
sealed interface FileImageState {
    data object Loading : FileImageState
    data class Loaded(val bitmap: ImageBitmap) : FileImageState
    /** The file is missing or can't be decoded. */
    data object Missing : FileImageState
}

/**
 * Decodes an image file off the main thread, downsampled so its longest side is at most
 * about [maxDimension] pixels. Missing or unreadable files give [FileImageState.Missing].
 */
@Composable
fun rememberFileImage(path: String, maxDimension: Int): State<FileImageState> =
    produceState<FileImageState>(FileImageState.Loading, path, maxDimension) {
        value = withContext(Dispatchers.IO) {
            val file = File(path)
            if (!file.exists()) return@withContext FileImageState.Missing
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext FileImageState.Missing
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxDimension || bounds.outHeight / (sample * 2) >= maxDimension) {
                sample *= 2
            }
            BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
                ?.let { FileImageState.Loaded(it.asImageBitmap()) }
                ?: FileImageState.Missing
        }
    }

/** A square thumbnail with a placeholder while loading or if the file is missing. */
@Composable
fun ScanThumbnail(
    path: String,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val state by rememberFileImage(path, maxDimension = 256)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Navy700),
        contentAlignment = Alignment.Center,
    ) {
        when (val current = state) {
            FileImageState.Loading -> CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            is FileImageState.Loaded -> Image(
                bitmap = current.bitmap,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            FileImageState.Missing -> Icon(
                painter = painterResource(R.drawable.ic_image),
                contentDescription = stringResource(R.string.scan_image_missing),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

/** Formats a scan time in the user's locale, e.g. "8 Dec 2026, 14:05". */
fun formatScanTime(millis: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(millis))

/** Confidence as a whole percentage, as reported by the model. */
fun confidencePercent(confidence: Float): Int = (confidence.coerceIn(0f, 1f) * 100).roundToInt()

/** One scan in a list: thumbnail, main object, other-object count, time, confidence. */
@Composable
fun ScanHistoryRow(
    scan: ScanHistoryItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onDelete: (() -> Unit)? = null,
) {
    val primary = scan.primaryObject
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Navy800)
            .border(1.dp, Navy600.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScanThumbnail(path = scan.thumbnailPath, modifier = Modifier.size(64.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = primary.label,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (scan.objects.size > 1) {
                Text(
                    text = stringResource(R.string.scan_more_objects, scan.objects.size - 1),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Text(
                text = formatScanTime(scan.createdAtMillis),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = stringResource(R.string.labels_confidence, confidencePercent(primary.confidence)),
            style = MaterialTheme.typography.titleMedium,
            color = AccentGreen,
        )
        if (onDelete != null) {
            IconButton(onClick = onDelete) {
                Icon(
                    painter = painterResource(R.drawable.ic_delete),
                    contentDescription = stringResource(R.string.history_delete_scan, primary.label),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
