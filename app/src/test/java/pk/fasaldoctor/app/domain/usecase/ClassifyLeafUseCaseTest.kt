package pk.fasaldoctor.app.domain.usecase

import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pk.fasaldoctor.app.domain.model.Crop
import pk.fasaldoctor.app.domain.model.ModelConfig
import pk.fasaldoctor.app.domain.model.RejectReason
import pk.fasaldoctor.app.domain.model.Scan
import pk.fasaldoctor.app.domain.repository.ClassifierOutput
import pk.fasaldoctor.app.domain.repository.DiseaseClassifier
import pk.fasaldoctor.app.domain.repository.ScanImageStore
import pk.fasaldoctor.app.domain.repository.ScanRepository
import java.io.IOException

class ClassifyLeafUseCaseTest {

    private val config = ModelConfig(
        version = "run_test",
        labels = listOf("wheat_healthy", "wheat_brown_rust", "cotton_healthy", "unknown"),
        unknownLabel = "unknown",
        cropLabels = mapOf(
            Crop.WHEAT to listOf("wheat_healthy", "wheat_brown_rust"),
            Crop.COTTON to listOf("cotton_healthy"),
        ),
        minConfidence = 0.85f,
        minMargin = 0.15f,
        inputSize = 224,
    )

    private class FakeImageStore : ScanImageStore {
        val saved = mutableSetOf<String>()
        override suspend fun import(sourceUri: String, scanId: String): String {
            saved += scanId
            return "/scans/$scanId.jpg"
        }
        override suspend fun delete(scanId: String) {
            saved -= scanId
        }
    }

    private inner class FakeClassifier(private val output: FloatArray?) : DiseaseClassifier {
        override suspend fun config() = config
        override suspend fun classify(imagePath: String): ClassifierOutput =
            ClassifierOutput(output ?: throw IOException("broken image"), inferenceMillis = 42)
    }

    private class FakeScanRepository : ScanRepository {
        val scans = mutableMapOf<String, Scan>()
        override suspend fun save(scan: Scan) {
            scans[scan.id] = scan
        }
        override suspend fun get(id: String) = scans[id]
        override fun observe(crop: Crop?, limit: Int?) = flowOf(scans.values.toList())
        override suspend fun delete(id: String) = Unit
        override suspend fun setDistrictIfMissing(id: String, districtCode: String) = false
        override suspend fun restore(id: String) = Unit
        override suspend fun purgeDeletedPhotos() = Unit
        override suspend fun adoptScans(fromUid: String?, toUid: String) = Unit
    }

    private val images = FakeImageStore()
    private val repository = FakeScanRepository()
    private val reported = mutableListOf<Scan>()

    private fun useCase(output: FloatArray?, district: String? = null) = ClassifyLeafUseCase(
        imageStore = images,
        classifier = FakeClassifier(output),
        scanRepository = repository,
        currentDistrict = { district },
        reportOutbreak = { reported += it },
        newId = { "scan-1" },
        clock = { 1_000L },
    )

    @Test
    fun acceptedPrediction_savesScanAndKeepsPhoto() = runTest {
        val result = useCase(floatArrayOf(0.02f, 0.95f, 0f, 0.03f))("content://photo", Crop.WHEAT)

        assertEquals(ClassifyLeafUseCase.Result.Success("scan-1"), result)
        val scan = repository.scans.getValue("scan-1")
        assertEquals("wheat_brown_rust", scan.labelKey)
        assertFalse(scan.generalRust)
        assertEquals(Crop.WHEAT, scan.crop)
        assertEquals("/scans/scan-1.jpg", scan.imagePath)
        assertEquals(1_000L, scan.createdAt)
        assertEquals(42L, scan.inferenceMillis)
        assertEquals("run_test", scan.modelVersion)
        assertEquals(3, scan.topPredictions.size)
        assertTrue("scan-1" in images.saved)
        assertNull(scan.districtCode)
    }

    @Test
    fun acceptedScan_getsChosenDistrict_andIsHandedToTheOutbreakReport() = runTest {
        useCase(floatArrayOf(0.02f, 0.95f, 0f, 0.03f), district = "PK016")("content://photo", Crop.WHEAT)

        val scan = repository.scans.getValue("scan-1")
        assertEquals("PK016", scan.districtCode)
        assertEquals(listOf(scan), reported)
    }

    @Test
    fun unsureRust_isSavedAsGeneralRust() = runTest {
        // Accepted with lenient τ, but below 0.85: the result screen shows "Wheat rust (likely ...)".
        val useCase = ClassifyLeafUseCase(
            imageStore = images,
            classifier = object : DiseaseClassifier {
                override suspend fun config() = config.copy(minConfidence = 0.6f)
                override suspend fun classify(imagePath: String) =
                    ClassifierOutput(floatArrayOf(0.25f, 0.72f, 0f, 0.03f), inferenceMillis = 42)
            },
            scanRepository = repository,
            currentDistrict = { null },
            reportOutbreak = { reported += it },
            newId = { "scan-1" },
            clock = { 1_000L },
        )
        useCase("content://photo", Crop.WHEAT)

        val scan = repository.scans.getValue("scan-1")
        assertEquals("wheat_brown_rust", scan.labelKey)
        assertTrue(scan.generalRust)
    }

    @Test
    fun rejectedPrediction_asksRetake_andDeletesPhoto() = runTest {
        val result = useCase(floatArrayOf(0.05f, 0.05f, 0f, 0.90f))("content://photo", Crop.WHEAT)

        assertEquals(ClassifyLeafUseCase.Result.Retake(RejectReason.NOT_RECOGNISED), result)
        assertNull(repository.scans["scan-1"])
        assertTrue(images.saved.isEmpty())
        assertTrue(reported.isEmpty())
    }

    @Test
    fun classifierError_deletesPhoto_andRethrows() = runTest {
        val error = runCatching { useCase(null)("content://photo", Crop.WHEAT) }.exceptionOrNull()

        assertTrue(error is IOException)
        assertTrue(images.saved.isEmpty())
        assertTrue(repository.scans.isEmpty())
    }
}
