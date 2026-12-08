package com.example.offlineobjectdetection.data.model

/** One object found in a saved scan, exactly as reported by the model. */
data class ScannedObject(
    val label: String,
    val confidence: Float,
)

/**
 * A saved scan. Images are files in the app's internal storage; only their paths are stored
 * in the database.
 *
 * @param objects the detected objects, highest confidence first (never empty).
 */
data class ScanHistoryItem(
    val id: Long,
    val imagePath: String,
    val thumbnailPath: String,
    val objects: List<ScannedObject>,
    val createdAtMillis: Long,
    val source: ImageSource,
) {
    val primaryObject: ScannedObject get() = objects.first()
}
