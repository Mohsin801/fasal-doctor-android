package pk.fasaldoctor.app.domain.model

import kotlin.math.hypot

/**
 * Finds the district that contains a point (ray casting, with a bounding-box check first).
 * Runs on the phone, so the coordinates never leave it.
 *
 * The boundaries are simplified, so a point right on a border can fall in a small gap between
 * two districts. Then the district with the nearest boundary point within [MAX_GAP_DEGREES]
 * (about 15 km) is used. Farther away (outside Pakistan) the answer is null.
 */
class DistrictLocator(private val shapes: List<DistrictShape>) {

    fun locate(point: LatLon): District? {
        shapes.firstOrNull { shape -> shape.polygons.any { it.contains(point) } }?.let { return it.district }
        return nearest(point)
    }

    private fun nearest(point: LatLon): District? {
        var best: District? = null
        var bestDistance = MAX_GAP_DEGREES
        for (shape in shapes) {
            for (polygon in shape.polygons) {
                if (point.lat < polygon.minLat - bestDistance || point.lat > polygon.maxLat + bestDistance ||
                    point.lon < polygon.minLon - bestDistance || point.lon > polygon.maxLon + bestDistance
                ) {
                    continue
                }
                val ring = polygon.outer
                for (i in 0 until ring.size) {
                    val d = hypot(ring.lats[i] - point.lat, ring.lons[i] - point.lon)
                    if (d < bestDistance) {
                        bestDistance = d
                        best = shape.district
                    }
                }
            }
        }
        return best
    }

    private companion object {
        const val MAX_GAP_DEGREES = 0.15
    }
}

fun GeoPolygon.contains(point: LatLon): Boolean {
    if (point.lat < minLat || point.lat > maxLat || point.lon < minLon || point.lon > maxLon) return false
    return outer.contains(point) && holes.none { it.contains(point) }
}

/** Even-odd ray casting along the latitude line through [point]. */
fun Ring.contains(point: LatLon): Boolean {
    var inside = false
    var j = size - 1
    for (i in 0 until size) {
        val yi = lats[i]
        val yj = lats[j]
        if ((yi > point.lat) != (yj > point.lat)) {
            val x = (lons[j] - lons[i]) * (point.lat - yi) / (yj - yi) + lons[i]
            if (point.lon < x) inside = !inside
        }
        j = i
    }
    return inside
}
