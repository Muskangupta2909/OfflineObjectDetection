package com.example.offlineobjectdetection.data.model

/**
 * One label returned by the on-device image labeling model.
 *
 * @param text the English label name, exactly as reported by the model.
 * @param confidence the model's confidence, from 0.0 to 1.0, exactly as reported by the model.
 * @param index the label's index in the model's label list.
 */
data class ImageLabel(
    val text: String,
    val confidence: Float,
    val index: Int,
)
