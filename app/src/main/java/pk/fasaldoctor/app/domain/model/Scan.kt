package pk.fasaldoctor.app.domain.model

/**
 * One accepted scan. The photo stays on the device ([imagePath] is in app-internal storage).
 * Phase 4 stores this in Room; Phase 6 syncs the metadata (never the photo) to Firestore.
 */
data class Scan(
    val id: String,
    val crop: Crop,
    /** The model's top label (kept even when [generalRust] is true, for history and statistics). */
    val labelKey: String,
    val confidence: Float,
    /** Show "Wheat rust (likely [labelKey])" with combined rust advice ([WheatRustRule]). */
    val generalRust: Boolean,
    /** Best three (crop-masked, renormalised) predictions, best first. */
    val topPredictions: List<Prediction>,
    val imagePath: String,
    val createdAt: Long,
    /** How long the model took on this phone, for the latency figure. */
    val inferenceMillis: Long,
    val modelVersion: String,
    /** District the scan was made in (the user's chosen district), for the outbreak map; null = unknown. */
    val districtCode: String? = null,
)
