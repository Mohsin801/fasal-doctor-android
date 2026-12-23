package pk.fasaldoctor.app.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import pk.fasaldoctor.app.domain.repository.AuthRepository
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Schedules [SyncWorker]. There is no periodic sync, to keep Firestore use low. A sync runs:
 * - when the app starts with a signed-in account, and after each sign-in or guest upgrade;
 * - a few seconds after a scan is saved, deleted, restored or adopted.
 *
 * It waits for a network connection, so a scan made offline is uploaded once the phone is back
 * online (even if the app is closed by then). Requests within [DEBOUNCE_SECONDS] replace each
 * other, so several quick changes (e.g. a delete and its Undo) share one sync.
 */
@Singleton
class SyncScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val auth: AuthRepository,
) {

    /** Called once from the Application: syncs at start and whenever another account signs in. */
    fun start(scope: CoroutineScope) {
        scope.launch {
            auth.currentUser
                .map { user -> user?.takeUnless { it.isGuest }?.uid }
                .distinctUntilChanged()
                .filterNotNull()
                .collect { requestSync(delaySeconds = 0) }
        }
    }

    fun requestSync(delaySeconds: Long = DEBOUNCE_SECONDS) {
        val user = auth.currentUserNow()
        if (user == null || user.isGuest) return

        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    private companion object {
        const val WORK_NAME = "scan_sync"
        const val DEBOUNCE_SECONDS = 5L
        const val BACKOFF_SECONDS = 30L
    }
}
