package pk.fasaldoctor.app.data.remote.firestore

import pk.fasaldoctor.app.data.local.db.ScanEntity
import pk.fasaldoctor.app.data.local.db.SyncState
import pk.fasaldoctor.app.data.local.db.parsePredictions
import pk.fasaldoctor.app.data.local.db.toJson
import pk.fasaldoctor.app.domain.model.Prediction

/**
 * Field names of `users/{uid}/scans/{scanId}`. `firebase/firestore.rules` checks exactly these
 * fields, so a change here needs a change there. There is no photo field: photos never leave the phone.
 */
internal object ScanFields {
    const val ID = "id"
    const val CROP = "crop"
    const val LABEL_KEY = "labelKey"
    const val CONFIDENCE = "confidence"
    const val GENERAL_RUST = "generalRust"
    const val TOP3 = "top3"
    const val TOP3_LABEL = "label"
    const val TOP3_P = "p"
    const val DISTRICT_CODE = "districtCode"
    const val INFERENCE_MILLIS = "inferenceMillis"
    const val MODEL_VERSION = "modelVersion"
    const val CREATED_AT = "createdAt"
    const val UPDATED_AT = "updatedAt"
    const val IS_DELETED = "isDeleted"

    /** Server time of the last write; the pull cursor (phone clocks can be wrong). */
    const val SYNCED_AT = "syncedAt"
}

/** A scan document as read from Firestore (without its server timestamp). */
data class RemoteScan(
    val id: String,
    val crop: String,
    val labelKey: String,
    val confidence: Float,
    val generalRust: Boolean,
    val topPredictions: List<Prediction>,
    val districtCode: String?,
    val inferenceMillis: Long,
    val modelVersion: String,
    val createdAt: Long,
    val updatedAt: Long,
    val isDeleted: Boolean,
)

/** Document fields for [ScanEntity], without `syncedAt` (the data source adds the server timestamp). */
internal fun ScanEntity.toDocumentFields(): Map<String, Any> = buildMap {
    put(ScanFields.ID, id)
    put(ScanFields.CROP, crop)
    put(ScanFields.LABEL_KEY, labelKey)
    // Renormalised float probabilities can end a hair above 1; the rules accept 0..1 only.
    put(ScanFields.CONFIDENCE, confidence.coerceIn(0f, 1f).toDouble())
    put(ScanFields.GENERAL_RUST, generalRust)
    put(
        ScanFields.TOP3,
        parsePredictions(top3Json).take(3).map {
            mapOf(ScanFields.TOP3_LABEL to it.labelKey, ScanFields.TOP3_P to it.probability.toDouble())
        },
    )
    districtCode?.let { put(ScanFields.DISTRICT_CODE, it) }
    put(ScanFields.INFERENCE_MILLIS, inferenceMillis)
    put(ScanFields.MODEL_VERSION, modelVersion)
    put(ScanFields.CREATED_AT, createdAt)
    put(ScanFields.UPDATED_AT, updatedAt)
    put(ScanFields.IS_DELETED, isDeleted)
}

/** Null when a required field is missing or has the wrong type (the document is then skipped). */
internal fun remoteScanOf(docId: String, data: Map<String, Any?>): RemoteScan? {
    fun string(key: String) = data[key] as? String
    fun number(key: String) = data[key] as? Number
    fun bool(key: String) = data[key] as? Boolean

    val top3 = (data[ScanFields.TOP3] as? List<*>).orEmpty().mapNotNull { item ->
        val map = item as? Map<*, *> ?: return@mapNotNull null
        val label = map[ScanFields.TOP3_LABEL] as? String ?: return@mapNotNull null
        val p = map[ScanFields.TOP3_P] as? Number ?: return@mapNotNull null
        Prediction(label, p.toFloat())
    }
    return RemoteScan(
        id = docId,
        crop = string(ScanFields.CROP) ?: return null,
        labelKey = string(ScanFields.LABEL_KEY) ?: return null,
        confidence = number(ScanFields.CONFIDENCE)?.toFloat() ?: return null,
        generalRust = bool(ScanFields.GENERAL_RUST) ?: false,
        topPredictions = top3,
        districtCode = string(ScanFields.DISTRICT_CODE),
        inferenceMillis = number(ScanFields.INFERENCE_MILLIS)?.toLong() ?: 0L,
        modelVersion = string(ScanFields.MODEL_VERSION).orEmpty(),
        createdAt = number(ScanFields.CREATED_AT)?.toLong() ?: return null,
        updatedAt = number(ScanFields.UPDATED_AT)?.toLong() ?: return null,
        isDeleted = bool(ScanFields.IS_DELETED) ?: false,
    )
}

/**
 * What a downloaded [remote] scan does to the [local] row with the same id (null = no row).
 * Returns the row to write, or null to leave Room unchanged.
 *
 * Last writer wins on [ScanEntity.updatedAt]. A newer local change stays PENDING and is uploaded
 * next. The photo path is always kept from the local row: the cloud never has a photo, so a scan
 * restored on a new phone has none.
 */
internal fun mergeRemote(local: ScanEntity?, remote: RemoteScan, ownerUid: String): ScanEntity? = when {
    // A delete of a scan this phone never had: nothing to do (saves a pointless row).
    local == null && remote.isDeleted -> null
    local == null -> remote.toEntity(ownerUid, imagePath = null)
    remote.updatedAt > local.updatedAt -> remote.toEntity(ownerUid, imagePath = local.imagePath)
    // Same version as ours (e.g. our own upload whose "synced" mark was interrupted).
    remote.updatedAt == local.updatedAt && local.syncState != SyncState.SYNCED.name ->
        local.copy(syncState = SyncState.SYNCED.name)
    else -> null
}

private fun RemoteScan.toEntity(ownerUid: String, imagePath: String?) = ScanEntity(
    id = id,
    ownerUid = ownerUid,
    crop = crop,
    labelKey = labelKey,
    confidence = confidence,
    generalRust = generalRust,
    top3Json = topPredictions.toJson(),
    imagePath = imagePath,
    districtCode = districtCode,
    inferenceMillis = inferenceMillis,
    modelVersion = modelVersion,
    createdAt = createdAt,
    updatedAt = updatedAt,
    syncState = SyncState.SYNCED.name,
    isDeleted = isDeleted,
)
