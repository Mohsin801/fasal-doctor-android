package pk.fasaldoctor.app.domain.repository

import kotlinx.coroutines.flow.Flow
import pk.fasaldoctor.app.domain.model.Crop
import pk.fasaldoctor.app.domain.model.Scan

/** Saved scans. Room is the source of truth (offline-first); Phase 6 syncs the metadata. */
interface ScanRepository {

    suspend fun save(scan: Scan)

    /** A scan that has not been deleted, or null. */
    suspend fun get(id: String): Scan?

    /** The signed-in user's scans, newest first. [crop] null means every crop; [limit] null means no limit. */
    fun observe(crop: Crop? = null, limit: Int? = null): Flow<List<Scan>>

    /** Soft delete (kept as a row so the delete can sync later); the photo stays until [purgeDeletedPhotos]. */
    suspend fun delete(id: String)

    /** Gives a scan without a district [districtCode]; false if it already had one. */
    suspend fun setDistrictIfMissing(id: String, districtCode: String): Boolean

    /** Undoes [delete] while the photo still exists. */
    suspend fun restore(id: String)

    /** Deletes the photos of deleted scans; after this they can no longer be restored. */
    suspend fun purgeDeletedPhotos()

    /**
     * Gives [toUid] the scans on this phone that have no owner (made before sign-in existed) or
     * belong to [fromUid] (a guest who signed in to an existing account).
     */
    suspend fun adoptScans(fromUid: String?, toUid: String)
}
