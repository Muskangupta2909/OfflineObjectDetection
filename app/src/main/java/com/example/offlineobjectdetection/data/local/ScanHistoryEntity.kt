package com.example.offlineobjectdetection.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import com.example.offlineobjectdetection.data.model.ScannedObject
import org.json.JSONArray
import org.json.JSONObject

/**
 * A saved scan row. Image data is NOT stored here, only paths to files in internal storage.
 *
 * `source_path` is the cache file the scan was made from. It is unique, so the same completed
 * scan can never be saved twice (for example after rotation or process restore).
 */
@Entity(
    tableName = "scan_history",
    indices = [
        Index(value = ["source_path"], unique = true),
        Index(value = ["created_at"]),
    ],
)
data class ScanHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "image_path") val imagePath: String,
    @ColumnInfo(name = "thumbnail_path") val thumbnailPath: String,
    @ColumnInfo(name = "primary_label") val primaryLabel: String,
    @ColumnInfo(name = "primary_confidence") val primaryConfidence: Float,
    /** All detected objects as JSON, highest confidence first. */
    @ColumnInfo(name = "detected_objects") val detectedObjects: List<ScannedObject>,
    /** All labels joined by new lines, used for search. */
    @ColumnInfo(name = "labels_text") val labelsText: String,
    @ColumnInfo(name = "object_count") val objectCount: Int,
    /** [com.example.offlineobjectdetection.data.model.ImageSource] name. */
    @ColumnInfo(name = "source") val source: String,
    @ColumnInfo(name = "source_path") val sourcePath: String,
    @ColumnInfo(name = "created_at") val createdAtMillis: Long,
)

/** Stores the detected-object list as a small JSON array. */
class ScanHistoryConverters {

    @TypeConverter
    fun fromObjects(objects: List<ScannedObject>): String = JSONArray().apply {
        objects.forEach { put(JSONObject().put("label", it.label).put("confidence", it.confidence.toDouble())) }
    }.toString()

    @TypeConverter
    fun toObjects(json: String): List<ScannedObject> {
        val array = JSONArray(json)
        return (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            ScannedObject(item.getString("label"), item.getDouble("confidence").toFloat())
        }
    }
}
