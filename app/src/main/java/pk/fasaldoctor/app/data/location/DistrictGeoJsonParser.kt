package pk.fasaldoctor.app.data.location

import org.json.JSONArray
import org.json.JSONObject
import pk.fasaldoctor.app.domain.model.District
import pk.fasaldoctor.app.domain.model.DistrictShape
import pk.fasaldoctor.app.domain.model.GeoPolygon
import pk.fasaldoctor.app.domain.model.Province
import pk.fasaldoctor.app.domain.model.Ring

/**
 * Reads `assets/pk_districts.geojson` (made by `tools/geo/prepare_districts.py`): one feature per
 * district with properties `code`, `name`, `name_ur`, `province` and a Polygon or MultiPolygon
 * in [longitude, latitude] order. Features with bad properties or geometry are skipped.
 */
object DistrictGeoJsonParser {

    fun parse(json: String): List<DistrictShape> {
        val features = JSONObject(json).getJSONArray("features")
        return (0 until features.length()).mapNotNull { i -> feature(features.getJSONObject(i)) }
    }

    private fun feature(feature: JSONObject): DistrictShape? {
        val props = feature.optJSONObject("properties") ?: return null
        val code = props.optString("code").takeIf { District.CODE_PATTERN.matches(it) } ?: return null
        val name = props.optString("name").takeIf { it.isNotBlank() } ?: return null
        val province = Province.fromKey(props.optString("province")) ?: return null
        val district = District(code, name, props.optString("name_ur").ifBlank { name }, province)

        val geometry = feature.optJSONObject("geometry") ?: return null
        val coordinates = geometry.optJSONArray("coordinates") ?: return null
        val polygons = when (geometry.optString("type")) {
            "Polygon" -> listOfNotNull(polygon(coordinates))
            "MultiPolygon" -> (0 until coordinates.length()).mapNotNull { polygon(coordinates.getJSONArray(it)) }
            else -> emptyList()
        }
        return if (polygons.isEmpty()) null else DistrictShape(district, polygons)
    }

    private fun polygon(rings: JSONArray): GeoPolygon? {
        val parsed = (0 until rings.length()).mapNotNull { ring(rings.getJSONArray(it)) }
        if (parsed.isEmpty()) return null
        return GeoPolygon(parsed.first(), parsed.drop(1))
    }

    private fun ring(points: JSONArray): Ring? {
        if (points.length() < 4) return null
        val lats = DoubleArray(points.length())
        val lons = DoubleArray(points.length())
        for (i in 0 until points.length()) {
            val p = points.getJSONArray(i)
            lons[i] = p.getDouble(0)
            lats[i] = p.getDouble(1)
        }
        return Ring(lats, lons)
    }
}
