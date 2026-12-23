package pk.fasaldoctor.app.data.local.db

import org.json.JSONArray
import org.json.JSONObject
import pk.fasaldoctor.app.domain.model.Crop
import pk.fasaldoctor.app.domain.model.Prediction
import pk.fasaldoctor.app.domain.model.Scan

fun Scan.toEntity(now: Long, ownerUid: String? = null): ScanEntity = ScanEntity(
    id = id,
    ownerUid = ownerUid,
    crop = crop.key,
    labelKey = labelKey,
    confidence = confidence,
    generalRust = generalRust,
    top3Json = topPredictions.toJson(),
    imagePath = imagePath,
    districtCode = districtCode,
    inferenceMillis = inferenceMillis,
    modelVersion = modelVersion,
    createdAt = createdAt,
    updatedAt = now,
    syncState = SyncState.PENDING.name,
    isDeleted = false,
)

/** Null for a row whose crop this app version does not know. */
fun ScanEntity.toDomain(): Scan? {
    val crop = Crop.fromKey(crop) ?: return null
    return Scan(
        id = id,
        crop = crop,
        labelKey = labelKey,
        confidence = confidence,
        generalRust = generalRust,
        topPredictions = parsePredictions(top3Json),
        imagePath = imagePath.orEmpty(),
        createdAt = createdAt,
        inferenceMillis = inferenceMillis,
        modelVersion = modelVersion,
        districtCode = districtCode,
    )
}

internal fun List<Prediction>.toJson(): String =
    JSONArray(map { JSONObject().put("label", it.labelKey).put("p", it.probability.toDouble()) }).toString()

internal fun parsePredictions(json: String): List<Prediction> = runCatching {
    val array = JSONArray(json)
    List(array.length()) { i ->
        val o = array.getJSONObject(i)
        Prediction(o.getString("label"), o.getDouble("p").toFloat())
    }
}.getOrDefault(emptyList())
