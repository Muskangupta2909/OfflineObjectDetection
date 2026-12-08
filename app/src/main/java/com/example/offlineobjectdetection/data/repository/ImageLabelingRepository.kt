package com.example.offlineobjectdetection.data.repository

import com.example.offlineobjectdetection.ai.MlKitImageLabeler
import com.example.offlineobjectdetection.data.model.ImageLabel
import java.io.File

/**
 * Labels image files with the on-device model.
 *
 * The image is decoded by [ImageRepository], which scales it down and rotates it upright
 * according to its EXIF orientation, so camera photos and gallery images are labeled the
 * right way up.
 */
class ImageLabelingRepository(
    private val imageRepository: ImageRepository,
    private val labeler: MlKitImageLabeler,
) {

    /**
     * @throws java.io.FileNotFoundException if the file no longer exists.
     * @throws InvalidImageException if the file is not a readable image.
     * @throws Exception any error reported by ML Kit during inference.
     */
    suspend fun labelImage(file: File): List<ImageLabel> {
        val bitmap = imageRepository.loadPreviewBitmap(file, maxDimension = MAX_INPUT_DIMENSION)
        try {
            return labeler.label(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    private companion object {
        // The model works on small inputs, so a large decode would only waste memory.
        const val MAX_INPUT_DIMENSION = 1024
    }
}
