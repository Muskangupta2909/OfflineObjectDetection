package com.example.offlineobjectdetection.data.model

import java.io.File

/** Where an image came from. */
enum class ImageSource {
    CAMERA,
    GALLERY,
}

/**
 * An image chosen by the user, stored as a local file in the app's private cache.
 *
 * Gallery images are copied into the cache too, so later steps can always read a plain local
 * file, no matter where the image came from.
 */
data class SelectedImage(
    val file: File,
    val source: ImageSource,
)
