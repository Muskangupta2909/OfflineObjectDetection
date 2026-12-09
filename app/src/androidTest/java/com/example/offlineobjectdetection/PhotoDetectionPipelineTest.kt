package com.example.offlineobjectdetection

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.offlineobjectdetection.ai.MlKitImageLabeler
import com.example.offlineobjectdetection.data.repository.ImageLabelingRepository
import com.example.offlineobjectdetection.data.repository.ImageRepository
import com.example.offlineobjectdetection.domain.usecase.LabelImageResult
import com.example.offlineobjectdetection.domain.usecase.LabelImageUseCase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Photo Detection pipeline as it is today (ML Kit Image Labeling, bundled model):
 * file -> upright bitmap -> labels -> top N, with errors mapped to results.
 */
@RunWith(AndroidJUnit4::class)
class PhotoDetectionPipelineTest {

    private val dir = TestSupport.tempDir("photo")
    private val labeler = MlKitImageLabeler()
    private val repository = ImageLabelingRepository(ImageRepository(TestSupport.appContext, "photo_test_cache"), labeler)

    @After
    fun tearDown() {
        labeler.close()
        dir.deleteRecursively()
    }

    private fun photo(name: String) = TestSupport.qaJpeg(name, File(dir, "$name.jpg"))

    @Test
    fun labels_haveModelConfidence_between50And100Percent() = runBlocking {
        for (name in listOf("chair", "laptop", "phone", "bottle")) {
            val labels = repository.labelImage(photo(name))
            labels.forEach { assertTrue("$name: ${it.text} ${it.confidence}", it.confidence in 0.5f..1f && it.text.isNotBlank()) }
        }
    }

    @Test
    fun useCase_returnsTopThree_sortedByConfidence() = runBlocking {
        val result = LabelImageUseCase(repository)(photo("chair"))
        assertTrue("got $result", result is LabelImageResult.Success)
        val labels = (result as LabelImageResult.Success).labels
        assertTrue(labels.size in 1..LabelImageUseCase.DEFAULT_MAX_LABELS)
        assertEquals(labels.sortedByDescending { it.confidence }, labels)
    }

    @Test
    fun useCase_respectsMaxLabels() = runBlocking {
        val result = LabelImageUseCase(repository, maxLabels = 1)(photo("laptop"))
        assertEquals(1, (result as LabelImageResult.Success).labels.size)
    }

    @Test
    fun regression_supportedObjectsAreNamed() = runBlocking {
        // Chair and Mobile phone exist in ML Kit's label list and were recognised in QA runs.
        val chair = (LabelImageUseCase(repository)(photo("chair")) as LabelImageResult.Success).labels.map { it.text }
        assertTrue("chair: $chair", "Chair" in chair)
        val phone = (LabelImageUseCase(repository)(photo("phone")) as LabelImageResult.Success).labels.map { it.text }
        assertTrue("phone: $phone", "Mobile phone" in phone)
    }

    @Test
    fun missingFile_isInvalidImage() = runBlocking {
        assertEquals(LabelImageResult.InvalidImage, LabelImageUseCase(repository)(File(dir, "does_not_exist.jpg")))
    }

    @Test
    fun nonImageFile_isInvalidImage() = runBlocking {
        val text = File(dir, "notes.jpg").apply { writeText("this is not an image") }
        assertEquals(LabelImageResult.InvalidImage, LabelImageUseCase(repository)(text))
    }

    @Test
    fun emptyFile_isInvalidImage() = runBlocking {
        val empty = File(dir, "empty.jpg").apply { writeBytes(ByteArray(0)) }
        assertEquals(LabelImageResult.InvalidImage, LabelImageUseCase(repository)(empty))
    }
}
