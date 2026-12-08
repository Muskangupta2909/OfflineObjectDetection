package com.example.offlineobjectdetection.data.model

/**
 * One object found by the live detector.
 *
 * The box is normalised to 0..1 relative to the upright camera frame
 * (0,0 = top-left, 1,1 = bottom-right).
 *
 * @param label the class name from the model's own label map.
 * @param confidence the model's score, from 0.0 to 1.0, exactly as reported.
 */
data class DetectedObject(
    val label: String,
    val confidence: Float,
    val classIndex: Int,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)
