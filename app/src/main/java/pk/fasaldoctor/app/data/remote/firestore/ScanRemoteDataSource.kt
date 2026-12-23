package pk.fasaldoctor.app.data.remote.firestore

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await
import pk.fasaldoctor.app.data.local.db.ScanEntity
import javax.inject.Inject
import javax.inject.Singleton

/**
 * `users/{uid}/scans/{scanId}` in Firestore: scan metadata only, never photos (no Cloud Storage).
 *
 * Built to stay far inside the Spark quota (50K reads / 20K writes a day): an upload is one
 * batched commit (one write per changed scan), and a download reads only the documents written
 * after the last download. A sync with nothing new costs one read.
 */
@Singleton
class ScanRemoteDataSource @Inject constructor(
    private val firestore: FirebaseFirestore,
) {

    /** Writes [scans] in batches of [BATCH_SIZE] (Firestore's limit is 500 per batch). */
    suspend fun upload(uid: String, scans: List<ScanEntity>, onBatchDone: suspend (List<ScanEntity>) -> Unit) {
        val collection = scans(uid)
        for (chunk in scans.chunked(BATCH_SIZE)) {
            val batch = firestore.batch()
            for (scan in chunk) {
                val fields = scan.toDocumentFields() + (ScanFields.SYNCED_AT to FieldValue.serverTimestamp())
                batch.set(collection.document(scan.id), fields)
            }
            batch.commit().await()
            onBatchDone(chunk)
        }
    }

    /**
     * Documents written after [since] (null = all of them, e.g. on a fresh install), oldest first,
     * one page of [PAGE_SIZE] at a time; [onPage] gets each page.
     *
     * Returns the server time of the newest document read (the next [since]), or null if none.
     * Save it only after this returns: every scan of one batched upload has the same server time,
     * so a cursor saved halfway could skip the rest of that group.
     */
    suspend fun downloadChangedSince(
        uid: String,
        since: Timestamp?,
        onPage: suspend (List<RemoteScan>) -> Unit,
    ): Timestamp? {
        var base = scans(uid).orderBy(ScanFields.SYNCED_AT, Query.Direction.ASCENDING)
        if (since != null) base = base.whereGreaterThan(ScanFields.SYNCED_AT, since)
        var lastDoc: DocumentSnapshot? = null
        while (true) {
            // Pages continue after the last *document*, not its time (see above).
            val query = lastDoc?.let { base.startAfter(it) } ?: base
            // From the server only: the local Firestore cache is not a source of truth here (Room is).
            val docs = query.limit(PAGE_SIZE.toLong()).get(Source.SERVER).await().documents
            if (docs.isNotEmpty()) {
                onPage(docs.mapNotNull { doc -> doc.data?.let { remoteScanOf(doc.id, it) } })
                lastDoc = docs.last()
            }
            if (docs.size < PAGE_SIZE) return lastDoc?.getTimestamp(ScanFields.SYNCED_AT)
        }
    }

    private fun scans(uid: String) = firestore.collection(USERS).document(uid).collection(SCANS)

    private companion object {
        const val USERS = "users"
        const val SCANS = "scans"
        const val BATCH_SIZE = 400
        const val PAGE_SIZE = 300
    }
}
