package pk.fasaldoctor.app.domain.model

/** Outcome of applying the crop mask and confidence rules to the model output. */
sealed interface ClassificationDecision {
    /** Crop labels + unknown, renormalised and sorted best first. */
    val ranked: List<Prediction>

    /**
     * [generalRust]: [top] is a wheat rust but the model is not clearly sure which one, so the
     * app shows "Wheat rust (likely X)" with combined advice ([WheatRustRule]).
     */
    data class Accepted(
        val top: Prediction,
        override val ranked: List<Prediction>,
        val generalRust: Boolean = false,
    ) : ClassificationDecision

    data class Rejected(val reason: RejectReason, override val ranked: List<Prediction>) : ClassificationDecision
}

enum class RejectReason {
    /** The best match is the "unknown" class: not a leaf of the chosen crop. */
    NOT_RECOGNISED,

    /** The best class is below τ (min_confidence). */
    LOW_CONFIDENCE,

    /** The best class is too close to the second one (margin below δ). */
    AMBIGUOUS,
}
