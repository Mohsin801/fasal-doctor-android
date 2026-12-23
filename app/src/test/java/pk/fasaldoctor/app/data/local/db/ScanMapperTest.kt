package pk.fasaldoctor.app.data.local.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pk.fasaldoctor.app.domain.model.Crop
import pk.fasaldoctor.app.domain.model.Prediction
import pk.fasaldoctor.app.domain.model.Scan

class ScanMapperTest {

    private val scan = Scan(
        id = "scan-1",
        crop = Crop.WHEAT,
        labelKey = "wheat_brown_rust",
        confidence = 0.7f,
        generalRust = true,
        topPredictions = listOf(
            Prediction("wheat_brown_rust", 0.7f),
            Prediction("wheat_yellow_rust", 0.2f),
            Prediction("wheat_healthy", 0.1f),
        ),
        imagePath = "/data/files/scans/scan-1.jpg",
        createdAt = 1_000L,
        inferenceMillis = 42L,
        modelVersion = "v2",
    )

    @Test
    fun roundTripKeepsEveryField() {
        val entity = scan.toEntity(now = 2_000L)
        assertEquals(SyncState.PENDING.name, entity.syncState)
        assertFalse(entity.isDeleted)
        assertEquals(2_000L, entity.updatedAt)
        assertEquals(scan, entity.toDomain())
    }

    @Test
    fun unknownCropIsSkipped() {
        assertNull(scan.toEntity(now = 0L).copy(crop = "rice").toDomain())
    }

    @Test
    fun brokenPredictionJsonGivesEmptyList() {
        assertTrue(parsePredictions("not json").isEmpty())
    }
}
