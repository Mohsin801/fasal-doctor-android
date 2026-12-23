package pk.fasaldoctor.app.data.remote.firestore

import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await
import pk.fasaldoctor.app.domain.model.OutbreakLabels
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Field names of `outbreak_weeks/{week}`; `firebase/firestore.rules` checks exactly these.
 *
 * One public document per ISO week holds every counter of that week, e.g.
 * `{ week: "2026-W48", lastKey: "PK016_wheat_brown_rust", PK016_wheat_brown_rust: 3, ... }`.
 * There are no user ids, names or coordinates. `lastKey` names the counter of the latest +1, so
 * the rules can check that a write adds exactly 1 to exactly one valid counter.
 */
internal object OutbreakFields {
    const val COLLECTION = "outbreak_weeks"
    const val WEEK = "week"
    const val LAST_KEY = "lastKey"
}

/**
 * The shared outbreak counters in Firestore (no Cloud Functions: each phone adds its own +1).
 *
 * Reads stay low: the map reads one document per week it shows (about 5 for 30 days, 14 for
 * 90 days), however many scans there are. A report is one write.
 */
@Singleton
class OutbreakRemoteDataSource @Inject constructor(
    private val firestore: FirebaseFirestore,
) {

    /** +1 for [labelKey] in [districtCode] during [week]; creates the week document if needed. */
    suspend fun increment(week: String, districtCode: String, labelKey: String) {
        val key = OutbreakLabels.counterKey(districtCode, labelKey)
        val fields = mapOf(
            OutbreakFields.WEEK to week,
            OutbreakFields.LAST_KEY to key,
            key to FieldValue.increment(1),
        )
        firestore.collection(OutbreakFields.COLLECTION).document(week).set(fields, SetOptions.merge()).await()
    }

    /**
     * Counters of each week in [weeks] (at most 30 ids per call) that has any report:
     * week -> (counter name -> count). Read from the server, so offline throws instead of
     * showing an empty map from the (memory-only) cache.
     */
    suspend fun fetch(weeks: List<String>): Map<String, Map<String, Long>> {
        if (weeks.isEmpty()) return emptyMap()
        require(weeks.size <= MAX_IN) { "At most $MAX_IN weeks per query" }
        val docs = firestore.collection(OutbreakFields.COLLECTION)
            .whereIn(FieldPath.documentId(), weeks)
            .get(Source.SERVER)
            .await()
            .documents
        return docs.associate { doc ->
            doc.id to doc.data.orEmpty().mapNotNull { (key, value) ->
                (value as? Number)?.toLong()?.let { key to it }
            }.toMap()
        }
    }

    private companion object {
        /** Firestore's limit for an `in` filter. */
        const val MAX_IN = 30
    }
}
