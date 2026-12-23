package pk.fasaldoctor.app.data.location

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import pk.fasaldoctor.app.core.common.IoDispatcher
import pk.fasaldoctor.app.domain.model.District
import pk.fasaldoctor.app.domain.model.DistrictLocator
import pk.fasaldoctor.app.domain.model.DistrictShape
import pk.fasaldoctor.app.domain.model.LatLon
import pk.fasaldoctor.app.domain.repository.DistrictRepository
import javax.inject.Inject
import javax.inject.Singleton

/** Districts from `assets/pk_districts.geojson` (about 370 KB), parsed once and kept in memory. */
@Singleton
class AssetDistrictRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) : DistrictRepository {

    private class Loaded(val shapes: List<DistrictShape>) {
        val districts = shapes.map { it.district }
        val byCode = districts.associateBy { it.code }
        val locator = DistrictLocator(shapes)
    }

    private val mutex = Mutex()
    private var loaded: Loaded? = null

    private suspend fun load(): Loaded = mutex.withLock {
        loaded ?: withContext(io) {
            val json = context.assets.open(ASSET).bufferedReader().use { it.readText() }
            Loaded(DistrictGeoJsonParser.parse(json))
        }.also { loaded = it }
    }

    override suspend fun districts(): List<District> = load().districts

    override suspend fun shapes(): List<DistrictShape> = load().shapes

    override suspend fun find(code: String?): District? = code?.let { load().byCode[it] }

    override suspend fun locate(point: LatLon): District? {
        val locator = load().locator
        return withContext(io) { locator.locate(point) }
    }

    companion object {
        const val ASSET = "pk_districts.geojson"
    }
}
