package com.example.offlineobjectdetection.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.example.offlineobjectdetection.data.local.ScanHistoryDao
import com.example.offlineobjectdetection.data.local.ScanHistoryDatabase
import com.example.offlineobjectdetection.data.local.ScanHistoryEntity
import com.example.offlineobjectdetection.data.model.ImageSource
import com.example.offlineobjectdetection.data.model.ScanHistoryItem
import com.example.offlineobjectdetection.data.model.ScannedObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Saves and reads scan history.
 *
 * Images are copied into internal storage (`files/scan_history`), upright and downscaled, plus
 * a small thumbnail. Only file paths go into Room. Deleting a scan also deletes its files.
 */
class ScanHistoryRepository(
    private val dao: ScanHistoryDao,
    private val imageRepository: ImageRepository,
    storageRoot: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private val historyDir = File(storageRoot, DIRECTORY)

    fun observeScans(query: String): Flow<List<ScanHistoryItem>> {
        val trimmed = query.trim()
        val source = if (trimmed.isEmpty()) dao.observeAll() else dao.observeMatching("%${escapeLike(trimmed)}%")
        return source.map { rows -> rows.map { it.toItem() } }
    }

    fun observeRecent(limit: Int): Flow<List<ScanHistoryItem>> =
        dao.observeRecent(limit).map { rows -> rows.map { it.toItem() } }

    fun observeCount(): Flow<Int> = dao.observeCount()

    fun observeScan(id: Long): Flow<ScanHistoryItem?> = dao.observeById(id).map { it?.toItem() }

    /**
     * Saves a completed scan. Does nothing and returns `null` if this source file was already
     * saved, so repeated calls for the same scan never create duplicates.
     *
     * @param objects detected objects; must not be empty.
     * @return the new scan id, or `null` if it was already saved.
     */
    suspend fun saveScan(sourceFile: File, objects: List<ScannedObject>, source: ImageSource): Long? {
        require(objects.isNotEmpty()) { "A saved scan needs at least one detected object" }
        val sourcePath = sourceFile.absolutePath
        if (dao.existsForSource(sourcePath)) return null

        val sorted = objects.sortedByDescending { it.confidence }
        val name = UUID.randomUUID().toString()
        val imageFile = File(historyDir, "$name.jpg")
        val thumbnailFile = File(historyDir, "${name}_thumb.jpg")

        try {
            withContext(Dispatchers.IO) {
                historyDir.mkdirs()
                // Decoded upright (EXIF applied) and downscaled by the existing image pipeline.
                val image = imageRepository.loadPreviewBitmap(sourceFile, IMAGE_MAX_DIMENSION)
                try {
                    imageFile.outputStream().use { image.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
                    val scale = THUMBNAIL_MAX_DIMENSION.toFloat() / max(image.width, image.height)
                    val thumbnail = if (scale < 1f) {
                        Bitmap.createScaledBitmap(
                            image,
                            (image.width * scale).roundToInt().coerceAtLeast(1),
                            (image.height * scale).roundToInt().coerceAtLeast(1),
                            true,
                        )
                    } else {
                        image
                    }
                    thumbnailFile.outputStream().use { thumbnail.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
                    if (thumbnail !== image) thumbnail.recycle()
                } finally {
                    image.recycle()
                }
            }

            val id = dao.insert(
                ScanHistoryEntity(
                    imagePath = imageFile.absolutePath,
                    thumbnailPath = thumbnailFile.absolutePath,
                    primaryLabel = sorted.first().label,
                    primaryConfidence = sorted.first().confidence,
                    detectedObjects = sorted,
                    labelsText = sorted.joinToString("\n") { it.label },
                    objectCount = sorted.size,
                    source = source.name,
                    sourcePath = sourcePath,
                    createdAtMillis = clock(),
                ),
            )
            if (id == -1L) {
                // Saved concurrently by another call: keep only the first copy.
                deleteFiles(imageFile.path, thumbnailFile.path)
                return null
            }
            return id
        } catch (e: Exception) {
            deleteFiles(imageFile.path, thumbnailFile.path)
            throw e
        }
    }

    /** Deletes one scan and its image files. */
    suspend fun deleteScan(id: Long) {
        val scan = dao.getById(id) ?: return
        dao.deleteById(id)
        deleteFiles(scan.imagePath, scan.thumbnailPath)
    }

    /** Deletes all scans and their image files. */
    suspend fun clearAll() {
        val all = dao.getAll()
        dao.deleteAll()
        withContext(Dispatchers.IO) {
            all.forEach { File(it.imagePath).delete(); File(it.thumbnailPath).delete() }
            // Remove any orphaned files too.
            historyDir.listFiles()?.forEach { it.delete() }
        }
    }

    private suspend fun deleteFiles(vararg paths: String) = withContext(Dispatchers.IO) {
        paths.forEach { path ->
            if (!File(path).delete() && File(path).exists()) Log.w(TAG, "Could not delete ${File(path).name}")
        }
    }

    private fun ScanHistoryEntity.toItem() = ScanHistoryItem(
        id = id,
        imagePath = imagePath,
        thumbnailPath = thumbnailPath,
        objects = detectedObjects.ifEmpty { listOf(ScannedObject(primaryLabel, primaryConfidence)) },
        createdAtMillis = createdAtMillis,
        source = ImageSource.entries.firstOrNull { it.name == source } ?: ImageSource.CAMERA,
    )

    companion object {
        private const val TAG = "ScanHistoryRepository"
        const val DIRECTORY = "scan_history"
        private const val IMAGE_MAX_DIMENSION = 1600
        private const val THUMBNAIL_MAX_DIMENSION = 256
        private const val JPEG_QUALITY = 90

        /** Escapes `\`, `%` and `_` so user search text is matched literally. */
        fun escapeLike(text: String): String =
            text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

        fun create(context: Context): ScanHistoryRepository {
            val app = context.applicationContext
            return ScanHistoryRepository(
                dao = ScanHistoryDatabase.getInstance(app).scanHistoryDao(),
                imageRepository = ImageRepository(app),
                storageRoot = app.filesDir,
            )
        }
    }
}
