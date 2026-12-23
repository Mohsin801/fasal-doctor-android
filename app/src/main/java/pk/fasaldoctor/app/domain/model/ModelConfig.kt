package pk.fasaldoctor.app.domain.model

/**
 * What the app needs to know about the bundled model, read from assets/model_meta.json.
 *
 * @property labels output order of the model (labels.txt order).
 * @property cropLabels the labels that belong to each crop (without [unknownLabel]).
 * @property minConfidence τ: the top class needs at least this probability (after crop masking).
 * @property minMargin δ: the top class must beat the second one by at least this much.
 */
data class ModelConfig(
    val version: String,
    val labels: List<String>,
    val unknownLabel: String,
    val cropLabels: Map<Crop, List<String>>,
    val minConfidence: Float,
    val minMargin: Float,
    val inputSize: Int,
)
