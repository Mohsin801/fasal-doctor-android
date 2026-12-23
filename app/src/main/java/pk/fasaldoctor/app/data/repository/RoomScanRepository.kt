package pk.fasaldoctor.app.data.repository

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import pk.fasaldoctor.app.data.local.db.ScanDao
import pk.fasaldoctor.app.data.local.db.toDomain
import pk.fasaldoctor.app.data.local.db.toEntity
import pk.fasaldoctor.app.data.sync.SyncScheduler
import pk.fasaldoctor.app.domain.model.Crop
import pk.fasaldoctor.app.domain.model.Scan
import pk.fasaldoctor.app.domain.repository.AuthRepository
import pk.fasaldoctor.app.domain.repository.ScanImageStore
import pk.fasaldoctor.app.domain.repository.ScanRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Scan history in Room: survives restarts and process death, works fully offline.
 * Each scan belongs to the account that made it, and lists show only the signed-in user's scans.
 * Every change marks the row PENDING and asks [SyncScheduler] for a (debounced, online-only) sync.
 */
@Singleton
@OptIn(ExperimentalCoroutinesApi::class)
class RoomScanRepository @Inject constructor(
    private val dao: ScanDao,
    private val imageStore: ScanImageStore,
    private val auth: AuthRepository,
    private val syncScheduler: SyncScheduler,
) : ScanRepository {

    private val clock: () -> Long = System::currentTimeMillis

    override suspend fun save(scan: Scan) {
        dao.upsert(scan.toEntity(now = clock(), ownerUid = auth.currentUserNow()?.uid))
        syncScheduler.requestSync()
    }

    override suspend fun get(id: String): Scan? = dao.get(id)?.toDomain()

    override fun observe(crop: Crop?, limit: Int?): Flow<List<Scan>> =
        auth.currentUser.map { it?.uid }.distinctUntilChanged().flatMapLatest { uid ->
            if (uid == null) {
                flowOf(emptyList())
            } else {
                dao.observe(uid, crop?.key, limit ?: -1).map { rows -> rows.mapNotNull { it.toDomain() } }
            }
        }

    override suspend fun delete(id: String) {
        dao.setDeleted(id, deleted = true, now = clock())
        syncScheduler.requestSync()
    }

    override suspend fun setDistrictIfMissing(id: String, districtCode: String): Boolean {
        val changed = dao.setDistrictIfMissing(id, districtCode, now = clock()) > 0
        if (changed) syncScheduler.requestSync()
        return changed
    }

    override suspend fun restore(id: String) {
        dao.setDeleted(id, deleted = false, now = clock())
        syncScheduler.requestSync()
    }

    override suspend fun purgeDeletedPhotos() = withContext(NonCancellable) {
        for (id in dao.deletedWithPhoto()) {
            imageStore.delete(id)
            dao.clearImagePath(id)
        }
    }

    override suspend fun adoptScans(fromUid: String?, toUid: String) {
        if (dao.adopt(fromUid, toUid, now = clock()) > 0) syncScheduler.requestSync()
    }
}
