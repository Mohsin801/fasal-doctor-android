package pk.fasaldoctor.app.domain.model

/**
 * The rule from model_meta.json, applied to one softmax output:
 * keep only the chosen crop's labels + unknown, renormalise them to sum 1, then accept the top
 * label only if it is not unknown, its probability is >= τ and it beats the second by >= δ.
 * Anything else asks the farmer to retake the photo. An accepted rust answer may still be shown as
 * the general "Wheat rust (likely X)" ([WheatRustRule]).
 */
object ClassificationPolicy {

    fun decide(probabilities: FloatArray, crop: Crop, config: ModelConfig): ClassificationDecision {
        require(probabilities.size == config.labels.size) {
            "Model returned ${probabilities.size} values for ${config.labels.size} labels"
        }
        val allowed = config.cropLabels[crop].orEmpty() + config.unknownLabel
        val masked = config.labels.mapIndexedNotNull { index, label ->
            if (label in allowed) Prediction(label, probabilities[index].coerceAtLeast(0f)) else null
        }
        val total = masked.sumOf { it.probability.toDouble() }.toFloat()
        val ranked = masked
            .map { if (total > 0f) it.copy(probability = it.probability / total) else it }
            .sortedByDescending { it.probability }

        val top = ranked.firstOrNull()
            ?: return ClassificationDecision.Rejected(RejectReason.NOT_RECOGNISED, ranked)
        val second = ranked.getOrNull(1)?.probability ?: 0f

        val reason = when {
            total <= 0f || top.labelKey == config.unknownLabel -> RejectReason.NOT_RECOGNISED
            top.probability < config.minConfidence -> RejectReason.LOW_CONFIDENCE
            top.probability - second < config.minMargin -> RejectReason.AMBIGUOUS
            else -> null
        }
        return if (reason == null) {
            ClassificationDecision.Accepted(top, ranked, generalRust = WheatRustRule.isGeneralRust(ranked))
        } else {
            ClassificationDecision.Rejected(reason, ranked)
        }
    }
}
