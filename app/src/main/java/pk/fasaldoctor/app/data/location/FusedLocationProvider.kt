package pk.fasaldoctor.app.data.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import pk.fasaldoctor.app.domain.model.LatLon
import pk.fasaldoctor.app.domain.repository.LocationProvider
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coarse location only (`ACCESS_COARSE_LOCATION`, Wi-Fi/cell based, about 2 km): enough to find
 * the district, never precise. The point is used once for the lookup and is not stored or sent.
 */
@Singleton
class FusedLocationProvider @Inject constructor(
    @ApplicationContext private val context: Context,
) : LocationProvider {

    private val client by lazy { LocationServices.getFusedLocationProviderClient(context) }

    override fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission") // Checked by hasPermission().
    override suspend fun currentLocation(): LatLon? {
        if (!hasPermission()) return null
        return try {
            val cancel = CancellationTokenSource()
            val fresh = withTimeoutOrNull(FIX_TIMEOUT_MS) {
                client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cancel.token).await()
            }
            if (fresh == null) cancel.cancel()
            (fresh ?: client.lastLocation.await())?.let { LatLon(it.latitude, it.longitude) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // No Google Play services, location turned off, or a security change: no fix.
            Log.w(TAG, "No location fix", e)
            null
        }
    }

    private companion object {
        const val TAG = "FasalLocation"
        const val FIX_TIMEOUT_MS = 15_000L
    }
}
