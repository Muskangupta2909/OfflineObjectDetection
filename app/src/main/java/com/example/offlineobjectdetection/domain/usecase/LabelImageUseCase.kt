package com.example.offlineobjectdetection.domain.usecase

import com.example.offlineobjectdetection.data.model.ImageLabel
import com.example.offlineobjectdetection.data.repository.ImageLabelingRepository
import com.example.offlineobjectdetection.data.repository.InvalidImageException
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.FileNotFoundException

/** The outcome of labeling an image. */
sealed interface LabelImageResult {
    /** At least one label was found. Sorted by confidence, highest first. */
    data class Success(val labels: List<ImageLabel>) : LabelImageResult

    /** The model returned no labels above its confidence threshold. */
    data object NoLabels : LabelImageResult

    /** The image file is missing or can't be decoded. */
    data object InvalidImage : LabelImageResult

    /** The model failed while running. */
    data class Failed(val cause: Throwable) : LabelImageResult
}

/**
 * Labels an image and returns its top labels by confidence.
 *
 * Labels and scores are passed through exactly as the model reports them. Nothing is added,
 * renamed or rescored here.
 */
class LabelImageUseCase(
    private val repository: ImageLabelingRepository,
    private val maxLabels: Int = DEFAULT_MAX_LABELS,
) {

    suspend operator fun invoke(file: File): LabelImageResult = try {
        val topLabels = repository.labelImage(file)
            .sortedByDescending { it.confidence }
            .take(maxLabels)
        if (topLabels.isEmpty()) LabelImageResult.NoLabels else LabelImageResult.Success(topLabels)
    } catch (e: CancellationException) {
        throw e
    } catch (e: FileNotFoundException) {
        LabelImageResult.InvalidImage
    } catch (e: InvalidImageException) {
        LabelImageResult.InvalidImage
    } catch (e: Exception) {
        LabelImageResult.Failed(e)
    }

    companion object {
        const val DEFAULT_MAX_LABELS = 3
    }
}
