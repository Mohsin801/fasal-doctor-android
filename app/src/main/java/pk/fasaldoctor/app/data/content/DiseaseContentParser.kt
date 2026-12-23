package pk.fasaldoctor.app.data.content

import org.json.JSONArray
import org.json.JSONObject
import pk.fasaldoctor.app.domain.model.DiseaseInfo

/** Parses assets/diseases_{lang}.json: `{ "diseases": { "<labelKey>": { ... } } }`. */
object DiseaseContentParser {

    fun parse(json: String): Map<String, DiseaseInfo> {
        val diseases = JSONObject(json).getJSONObject("diseases")
        return diseases.keys().asSequence().associateWith { key ->
            val item = diseases.getJSONObject(key)
            val name = item.getString("name")
            DiseaseInfo(
                labelKey = key,
                name = name,
                shortName = item.optString("short_name").ifBlank { name },
                otherName = item.optString("other_name"),
                isHealthy = item.optBoolean("healthy", false),
                summary = item.getString("summary"),
                symptoms = item.optJSONArray("symptoms").toStringList(),
                treatment = item.optJSONArray("treatment").toStringList(),
                prevention = item.optJSONArray("prevention").toStringList(),
            )
        }
    }

    private fun JSONArray?.toStringList(): List<String> =
        if (this == null) emptyList() else List(length()) { getString(it) }
}
