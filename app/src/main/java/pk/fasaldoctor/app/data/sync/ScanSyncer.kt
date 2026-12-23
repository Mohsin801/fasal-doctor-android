package pk.fasaldoctor.app.data.sync

import android.util.Log
import androidx.room.withTransaction
import kotlinx.coroutines.withTimeout
import pk.fasaldoctor.app.data.local.db.AppDatabase
import pk.fasaldoctor.app.data.local.db.ScanDao
import pk.fasaldoctor.app.data.remote.firestore.ScanRemoteDataSource
import pk.fasaldoctor.app.data.remote.firestore.mergeRemote
import pk.fasaldoctor.app.domain.repository.AuthRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One two-way sync of the signed-in account's scan metadata. Room stays the source of truth:
 *
 * 1. **Download** the documents written since the last download (all of them on a fresh install)
 *    and merge them into Room, last writer wins ([mergeRemote]).
 * 2. **Upload** the rows still PENDING (new scans, deletes, undos, adopted guest scans).
 *
 * Guests are not synced: an anonymous account cannot be signed in to again after a reinstall, so
 * a cloud copy would never be read. When a guest links Google or email (same uid), their PENDING
 * scans are uploaded on the next sync.
 */
@Singleton
class ScanSyncer @Inject constructor(
    private val db: AppDatabase,
    private val dao: ScanDao,
    private val remote: ScanRemoteDataSource,
    private val cursors: SyncCursorStore,
    private val auth: AuthRepository,
) {

    suspend fun sync() {
        val user = auth.currentUserNow()
        if (user == null || user.isGuest) return
        val uid = user.uid

        withTimeout(NETWORK_TIMEOUT_MS) { download(uid) }
        withTimeout(NETWORK_TIMEOUT_MS) { upload(uid) }
    }

    private suspend fun download(uid: String) {
        var changed = 0
        val newest = remote.downloadChangedSince(uid, cursors.get(uid)) { page ->
            db.withTransaction {
                val locals = dao.getAll(page.map { it.id }).associateBy { it.id }
                val rows = page.mapNotNull { mergeRemote(locals[it.id], it, uid) }
                dao.upsertAll(rows)
                changed += rows.size
            }
        }
        if (newest != null) cursors.set(uid, newest)
        Log.d(TAG, "Downloaded changes, $changed row(s) updated")
    }

    private suspend fun upload(uid: String) {
        val pending = dao.pending(uid)
        if (pending.isEmpty()) return
        remote.upload(uid, pending) { done ->
            db.withTransaction { done.forEach { dao.markSynced(it.id, it.updatedAt) } }
        }
        Log.d(TAG, "Uploaded ${pending.size} scan(s)")
    }

    private companion object {
        const val TAG = "FasalSync"
        const val NETWORK_TIMEOUT_MS = 60_000L
    }
}
