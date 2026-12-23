package pk.fasaldoctor.app.domain.model

/** A point in WGS84 degrees. Stays on the phone: only the district it falls in is ever shared. */
data class LatLon(val lat: Double, val lon: Double)

/** Province (or territory) of a district. [key] is the value in `assets/pk_districts.geojson`. */
enum class Province(val key: String) {
    PUNJAB("punjab"),
    SINDH("sindh"),
    KP("kp"),
    BALOCHISTAN("balochistan"),
    GB("gb"),
    AJK("ajk"),
    ICT("ict");

    companion object {
        fun fromKey(key: String?): Province? = entries.firstOrNull { it.key == key }
    }
}

/**
 * One of Pakistan's districts (geoBoundaries ADM2). [code] (e.g. `PK016`) is stored in Firestore
 * counters and scans, so it never changes once released.
 */
data class District(
    val code: String,
    val name: String,
    val nameUr: String,
    val province: Province,
) {
    fun displayName(language: AppLanguage): String = if (language == AppLanguage.URDU) nameUr else name

    companion object {
        /** `PK` + three digits; also checked by the Firestore rules. */
        val CODE_PATTERN = Regex("PK[0-9]{3}")
    }
}

/** A closed ring of a polygon, as parallel coordinate arrays (first point repeated at the end). */
class Ring(val lats: DoubleArray, val lons: DoubleArray) {
    val size: Int get() = lats.size
}

/** One polygon: an outer ring and optional holes, with its bounding box for quick rejection. */
class GeoPolygon(val outer: Ring, val holes: List<Ring>) {
    val minLat = outer.lats.min()
    val maxLat = outer.lats.max()
    val minLon = outer.lons.min()
    val maxLon = outer.lons.max()
}

/** A district with its (simplified) boundary, for the district lookup and the outbreak map. */
class DistrictShape(val district: District, val polygons: List<GeoPolygon>)
