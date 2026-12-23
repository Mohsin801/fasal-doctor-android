package pk.fasaldoctor.app.data.local.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ScanDao {

    @Upsert
    suspend fun upsert(scan: ScanEntity)

    @Query("SELECT * FROM scans WHERE id = :id AND isDeleted = 0")
    suspend fun get(id: String): ScanEntity?

    /** Scans of [ownerUid]. [crop] null = all crops; [limit] -1 = no limit (SQLite). */
    @Query(
        "SELECT * FROM scans WHERE ownerUid = :ownerUid AND isDeleted = 0 " +
            "AND (:crop IS NULL OR crop = :crop) ORDER BY createdAt DESC LIMIT :limit"
    )
    fun observe(ownerUid: String, crop: String?, limit: Int): Flow<List<ScanEntity>>

    /** Gives [toUid] the scans with no owner yet and those of [fromUid]; marks them for sync. */
    @Query(
        "UPDATE scans SET ownerUid = :toUid, syncState = 'PENDING', updatedAt = :now " +
            "WHERE ownerUid IS NULL OR ownerUid = :fromUid"
    )
    suspend fun adopt(fromUid: String?, toUid: String, now: Long): Int

    @Query("UPDATE scans SET isDeleted = :deleted, syncState = 'PENDING', updatedAt = :now WHERE id = :id")
    suspend fun setDeleted(id: String, deleted: Boolean, now: Long)

    /** Sets the district of a scan that has none yet; returns 0 if it already had one (or is gone). */
    @Query(
        "UPDATE scans SET districtCode = :districtCode, syncState = 'PENDING', updatedAt = :now " +
            "WHERE id = :id AND districtCode IS NULL AND isDeleted = 0"
    )
    suspend fun setDistrictIfMissing(id: String, districtCode: String, now: Long): Int

    @Query("SELECT id FROM scans WHERE isDeleted = 1 AND imagePath IS NOT NULL")
    suspend fun deletedWithPhoto(): List<String>

    @Query("UPDATE scans SET imagePath = NULL WHERE id = :id")
    suspend fun clearImagePath(id: String)

    // --- Firestore sync (Phase 6) ---

    @Upsert
    suspend fun upsertAll(scans: List<ScanEntity>)

    /** Any row with this id, deleted or not (sync needs to see tombstones too). */
    @Query("SELECT * FROM scans WHERE id IN (:ids)")
    suspend fun getAll(ids: List<String>): List<ScanEntity>

    /** Rows of [ownerUid] that changed on this phone since the last upload (deletes included). */
    @Query("SELECT * FROM scans WHERE ownerUid = :ownerUid AND syncState = 'PENDING' ORDER BY updatedAt")
    suspend fun pending(ownerUid: String): List<ScanEntity>

    /**
     * Marks a row as uploaded, but only if it has not changed again while the upload ran
     * (a newer [ScanEntity.updatedAt] keeps it PENDING for the next sync).
     */
    @Query("UPDATE scans SET syncState = 'SYNCED' WHERE id = :id AND updatedAt = :updatedAt")
    suspend fun markSynced(id: String, updatedAt: Long)
}
