package pk.fasaldoctor.app.presentation.map

import android.content.Context
import org.osmdroid.config.Configuration
import pk.fasaldoctor.app.BuildConfig
import java.io.File

/**
 * osmdroid set-up, done once before the first MapView. Follows the OpenStreetMap tile usage
 * policy: an app-specific user agent, a tile cache (so tiles are not downloaded again), and the
 * attribution shown on the map. The cache is app-internal, so no storage permission is needed.
 */
object OsmConfig {

    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        val app = context.applicationContext
        Configuration.getInstance().apply {
            load(app, app.getSharedPreferences(PREFS, Context.MODE_PRIVATE))
            userAgentValue = "${BuildConfig.APPLICATION_ID}/${BuildConfig.VERSION_NAME}"
            val base = File(app.cacheDir, "osmdroid")
            osmdroidBasePath = base
            osmdroidTileCache = File(base, "tiles")
            tileFileSystemCacheMaxBytes = CACHE_MAX_BYTES
            tileFileSystemCacheTrimBytes = CACHE_TRIM_BYTES
        }
        initialized = true
    }

    private const val PREFS = "osmdroid"
    private const val CACHE_MAX_BYTES = 60L * 1024 * 1024
    private const val CACHE_TRIM_BYTES = 45L * 1024 * 1024
}
