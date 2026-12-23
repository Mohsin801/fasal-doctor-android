package pk.fasaldoctor.app.data.outbreak

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pk.fasaldoctor.app.data.remote.firestore.OutbreakRemoteDataSource
import pk.fasaldoctor.app.domain.model.OutbreakCounts
import pk.fasaldoctor.app.domain.repository.OutbreakRepository
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reports go through WorkManager ([OutbreakReportWorker]), one unique job per scan, so a scan
 * made offline is counted once the phone is back online.
 *
 * Loaded weeks are kept in memory for [CACHE_MS], so switching filters or reopening the map
 * does not read them again.
 */
@Singleton
class FirestoreOutbreakRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val remote: OutbreakRemoteDataSource,
) : OutbreakRepository {

    private class CachedWeek(val counters: Map<String, Long>, val loadedAt: Long)

    private val clock: () -> Long = System::currentTimeMillis
    private val mutex = Mutex()
    private val cache = ConcurrentHashMap<String, CachedWeek>()

    override fun report(scanId: String, districtCode: String, labelKey: String, week: String) {
        val request = OneTimeWorkRequestBuilder<OutbreakReportWorker>()
            .setInputData(OutbreakReportWorker.input(week, districtCode, labelKey))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .build()
        // KEEP: a second request for the same scan never adds a second +1.
        WorkManager.getInstance(context)
            .enqueueUniqueWork("$WORK_PREFIX$scanId", ExistingWorkPolicy.KEEP, request)
    }

    override suspend fun counts(weeks: List<String>): OutbreakCounts = mutex.withLock {
        val now = clock()
        val missing = weeks.filter { week -> cache[week]?.takeIf { now - it.loadedAt < CACHE_MS } == null }
        if (missing.isNotEmpty()) {
            val loaded = remote.fetch(missing)
            // A week with no reports has no document: cache it as empty too.
            for (week in missing) cache[week] = CachedWeek(loaded[week].orEmpty(), now)
        }
        OutbreakCounts.sum(weeks.mapNotNull { cache[it]?.counters })
    }

    /** Called once a report for [week] is sent, so the map shows it on its next load. */
    fun invalidate(week: String) {
        cache.remove(week)
    }

    private companion object {
        const val WORK_PREFIX = "outbreak_report_"
        const val BACKOFF_SECONDS = 60L
        const val CACHE_MS = 10 * 60_000L
    }
}
