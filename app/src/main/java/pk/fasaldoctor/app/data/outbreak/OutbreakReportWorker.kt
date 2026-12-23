package pk.fasaldoctor.app.data.outbreak

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.google.firebase.firestore.FirebaseFirestoreException
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeout
import pk.fasaldoctor.app.data.remote.firestore.OutbreakRemoteDataSource
import pk.fasaldoctor.app.domain.model.District
import pk.fasaldoctor.app.domain.model.IsoWeek
import pk.fasaldoctor.app.domain.model.OutbreakLabels
import pk.fasaldoctor.app.domain.repository.AuthRepository

/**
 * Sends one outbreak report (+1) when the phone is online. Queued once per scan by
 * [FirestoreOutbreakRepository]; the input holds only the week, district code and disease.
 * Guests count too: any signed-in account (anonymous included) may add to the counters.
 */
@HiltWorker
class OutbreakReportWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val remote: OutbreakRemoteDataSource,
    private val repository: FirestoreOutbreakRepository,
    private val auth: AuthRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val week = inputData.getString(KEY_WEEK)
        val district = inputData.getString(KEY_DISTRICT)
        val label = inputData.getString(KEY_LABEL)
        if (week == null || !IsoWeek.ID_PATTERN.matches(week) ||
            district == null || !District.CODE_PATTERN.matches(district) ||
            label == null || !OutbreakLabels.isReported(label)
        ) {
            return Result.failure()
        }
        // Signed out before it was sent: the rules need an account, so drop it.
        if (auth.currentUserNow() == null) return Result.failure()

        return try {
            withTimeout(TIMEOUT_MS) { remote.increment(week, district, label) }
            repository.invalidate(week)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Report failed (attempt ${runAttemptCount + 1})", e)
            val denied = (e as? FirebaseFirestoreException)?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
            // "Permission denied" before the rules are published: retry a few times, then give up.
            if (runAttemptCount < (if (denied) 2 else MAX_RETRIES)) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val TAG = "FasalOutbreak"
        private const val TIMEOUT_MS = 60_000L
        private const val MAX_RETRIES = 6
        private const val KEY_WEEK = "week"
        private const val KEY_DISTRICT = "district"
        private const val KEY_LABEL = "label"

        fun input(week: String, districtCode: String, labelKey: String) =
            workDataOf(KEY_WEEK to week, KEY_DISTRICT to districtCode, KEY_LABEL to labelKey)
    }
}
