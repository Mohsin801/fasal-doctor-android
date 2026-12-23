package pk.fasaldoctor.app.data.sync

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException

/** Runs [ScanSyncer] when the phone is online (scheduled by [SyncScheduler]). */
@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val syncer: ScanSyncer,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = try {
        syncer.sync()
        Result.success()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Flaky network, a timeout or (before the rules are published) "permission denied".
        // Retry with backoff a few times; the next app start or scan schedules a new sync anyway.
        Log.w(TAG, "Sync failed (attempt ${runAttemptCount + 1})", e)
        if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
    }

    private companion object {
        const val TAG = "FasalSync"
        const val MAX_RETRIES = 4
    }
}
