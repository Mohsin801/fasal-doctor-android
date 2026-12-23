package pk.fasaldoctor.app.data.local.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One row of the `scans` table. Room is the source of truth;
 * Phase 6 pushes [SyncState.PENDING] rows (without [imagePath]) to Firestore.
 */
@Entity(
    tableName = "scans",
    indices = [Index("createdAt"), Index("syncState")],
)
data class ScanEntity(
    @PrimaryKey val id: String,
    /** Firebase uid of the account that made the scan; null for scans made before Phase 5 (adopted at sign-in). */
    val ownerUid: String?,
    val crop: String,
    val labelKey: String,
    val confidence: Float,
    val generalRust: Boolean,
    /** Best three predictions as a JSON array of {label, p}. */
    val top3Json: String,
    /** Local photo; null once the photo of a deleted scan is removed (or for a scan from another phone). */
    val imagePath: String?,
    /** District of the scan (outbreak map). Set once: a scan is counted on the map when it gets one. */
    val districtCode: String?,
    val inferenceMillis: Long,
    val modelVersion: String,
    val createdAt: Long,
    val updatedAt: Long,
    val syncState: String,
    /** Soft delete, so the delete can sync. */
    val isDeleted: Boolean,
)

enum class SyncState { PENDING, SYNCED }
