package pk.fasaldoctor.app.data.remote.firestore

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pk.fasaldoctor.app.data.local.db.ScanEntity
import pk.fasaldoctor.app.data.local.db.SyncState
import pk.fasaldoctor.app.domain.model.Prediction

class ScanDocumentTest {

    private val local = ScanEntity(
        id = "scan-1",
        ownerUid = "uid-a",
        crop = "wheat",
        labelKey = "wheat_brown_rust",
        confidence = 0.82f,
        generalRust = true,
        top3Json = """[{"label":"wheat_brown_rust","p":0.82},{"label":"wheat_yellow_rust","p":0.15}]""",
        imagePath = "/data/files/scans/scan-1.jpg",
        districtCode = null,
        inferenceMillis = 41,
        modelVersion = "v2",
        createdAt = 1_000,
        updatedAt = 2_000,
        syncState = SyncState.SYNCED.name,
        isDeleted = false,
    )

    private fun remote(updatedAt: Long = 2_000, isDeleted: Boolean = false) =
        remoteScanOf(local.id, local.copy(updatedAt = updatedAt, isDeleted = isDeleted).toDocumentFields())!!

    @Test
    fun documentHasNoPhotoAndRoundTrips() {
        val fields = local.toDocumentFields()
        assertFalse(fields.keys.any { it.contains("image", ignoreCase = true) })
        assertFalse(ScanFields.DISTRICT_CODE in fields) // optional, absent when unknown

        val back = remoteScanOf(local.id, fields)!!
        assertEquals("wheat_brown_rust", back.labelKey)
        assertEquals(0.82f, back.confidence, 1e-6f)
        assertTrue(back.generalRust)
        assertEquals(listOf("wheat_brown_rust", "wheat_yellow_rust"), back.topPredictions.map(Prediction::labelKey))
        assertEquals(1_000L, back.createdAt)
        assertEquals(41L, back.inferenceMillis)
    }

    @Test
    fun parsesFirestoreNumberTypes() {
        // Firestore returns whole numbers as Long and decimals as Double.
        val data = mapOf<String, Any?>(
            "crop" to "cotton", "labelKey" to "cotton_healthy", "confidence" to 1L,
            "top3" to listOf(mapOf("label" to "cotton_healthy", "p" to 1.0)),
            "createdAt" to 5L, "updatedAt" to 6L,
        )
        val scan = remoteScanOf("x", data)!!
        assertEquals(1f, scan.confidence)
        assertFalse(scan.isDeleted)
        assertEquals("", scan.modelVersion)
    }

    @Test
    fun documentMissingRequiredFieldIsSkipped() {
        assertNull(remoteScanOf("x", mapOf("crop" to "wheat")))
    }

    @Test
    fun newScanFromCloudIsInsertedWithoutPhoto() {
        val row = mergeRemote(local = null, remote = remote(), ownerUid = "uid-a")!!
        assertNull(row.imagePath)
        assertEquals("uid-a", row.ownerUid)
        assertEquals(SyncState.SYNCED.name, row.syncState)
    }

    @Test
    fun deleteOfUnknownScanIsIgnored() {
        assertNull(mergeRemote(local = null, remote = remote(isDeleted = true), ownerUid = "uid-a"))
    }

    @Test
    fun newerCloudChangeWinsAndKeepsLocalPhoto() {
        val row = mergeRemote(local, remote(updatedAt = 3_000, isDeleted = true), "uid-a")!!
        assertTrue(row.isDeleted)
        assertEquals(3_000L, row.updatedAt)
        assertEquals(local.imagePath, row.imagePath)
    }

    @Test
    fun newerLocalChangeIsKeptForUpload() {
        val pending = local.copy(updatedAt = 5_000, syncState = SyncState.PENDING.name)
        assertNull(mergeRemote(pending, remote(updatedAt = 3_000), "uid-a"))
    }

    @Test
    fun sameVersionMarksInterruptedUploadAsSynced() {
        val pending = local.copy(syncState = SyncState.PENDING.name)
        assertEquals(SyncState.SYNCED.name, mergeRemote(pending, remote(), "uid-a")!!.syncState)
        assertNull(mergeRemote(local, remote(), "uid-a")) // already synced: no write
    }
}
