package pk.fasaldoctor.app.domain.repository

import pk.fasaldoctor.app.domain.model.District
import pk.fasaldoctor.app.domain.model.DistrictShape
import pk.fasaldoctor.app.domain.model.LatLon

/** Pakistan's districts from the bundled boundary file (offline). */
interface DistrictRepository {

    /** All districts, by province, then name. */
    suspend fun districts(): List<District>

    suspend fun shapes(): List<DistrictShape>

    suspend fun find(code: String?): District?

    /** The district containing [point], or null (e.g. outside Pakistan). Runs on the phone. */
    suspend fun locate(point: LatLon): District?
}

/** The phone's approximate (coarse, network-based) location. */
interface LocationProvider {

    fun hasPermission(): Boolean

    /** A fresh coarse fix, or the last known one; null without permission, with location off, or with no fix. */
    suspend fun currentLocation(): LatLon?
}
