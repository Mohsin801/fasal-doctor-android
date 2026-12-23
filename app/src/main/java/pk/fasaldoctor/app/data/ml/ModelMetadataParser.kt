package pk.fasaldoctor.app.data.ml

import org.json.JSONObject
import pk.fasaldoctor.app.domain.model.Crop
import pk.fasaldoctor.app.domain.model.ModelConfig

/**
 * Reads assets/model_meta.json (written by ml/scripts/export_tflite.py) and checks it against
 * labels.txt, so a mismatched model/labels pair fails loudly instead of giving wrong names.
 */
object ModelMetadataParser {

    fun parse(metaJson: String, labelsTxt: String): ModelConfig {
        val root = JSONObject(metaJson)

        val labels = root.getJSONArray("labels").let { array -> List(array.length()) { array.getString(it) } }
        val fileLabels = labelsTxt.lines().map { it.trim() }.filter { it.isNotEmpty() }
        require(labels == fileLabels) { "labels.txt $fileLabels does not match model_meta.json $labels" }

        val unknownLabel = root.getString("unknown_label")
        require(unknownLabel in labels) { "unknown_label '$unknownLabel' is not a model label" }

        val cropsJson = root.getJSONObject("crops")
        val cropLabels = Crop.entries.associateWith { crop ->
            val array = cropsJson.getJSONArray(crop.key)
            List(array.length()) { array.getString(it) }.also { cropList ->
                require(cropList.isNotEmpty() && cropList.all { it in labels }) {
                    "Crop '${crop.key}' has labels the model does not know: $cropList"
                }
            }
        }

        val thresholds = root.getJSONObject("thresholds")
        val minConfidence = thresholds.getDouble("min_confidence").toFloat()
        val minMargin = thresholds.getDouble("min_margin").toFloat()
        require(minConfidence in 0f..1f && minMargin in 0f..1f) { "Thresholds must be between 0 and 1" }

        val shape = root.getJSONObject("input").getJSONArray("shape")
        val inputSize = shape.getInt(1)
        require(shape.length() == 4 && shape.getInt(2) == inputSize && shape.getInt(3) == 3) {
            "Expected an input shape of [1, N, N, 3], got $shape"
        }

        return ModelConfig(
            version = root.optString("version", "unknown"),
            labels = labels,
            unknownLabel = unknownLabel,
            cropLabels = cropLabels,
            minConfidence = minConfidence,
            minMargin = minMargin,
            inputSize = inputSize,
        )
    }
}
