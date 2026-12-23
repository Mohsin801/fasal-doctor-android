package pk.fasaldoctor.app.domain.model

/**
 * Safety rule for the two wheat rusts (added after the v2 retrain, see docs/ml/v2/web_test_v1_vs_v2.md).
 *
 * On internet photos the model still mixes up yellow and brown rust (v2: 7 of 19 yellow rust
 * photos answered as brown rust), while it rarely mistakes a rust for a healthy leaf. Both rusts
 * get almost the same treatment, so when the model is not clearly sure WHICH rust it is, the app
 * shows "Wheat rust (likely X)" with combined rust advice instead of one confident rust name.
 *
 * Applies to an accepted answer whose top label is a rust and where either the other rust is the
 * runner-up, or the top probability is below [SURE_CONFIDENCE]. ml/scripts/compare_web_test.py
 * uses the same rule (RUST_SURE there must stay equal to [SURE_CONFIDENCE]).
 */
object WheatRustRule {

    const val BROWN_RUST = "wheat_brown_rust"
    const val YELLOW_RUST = "wheat_yellow_rust"

    /** Content key (diseases_{lang}.json) of the combined "Wheat rust" advice. */
    const val GENERAL_RUST = "wheat_rust"

    /** Below this (crop-masked) probability one rust name is not shown on its own. */
    const val SURE_CONFIDENCE = 0.85f

    val RUST_LABELS = setOf(BROWN_RUST, YELLOW_RUST)

    /** [ranked] is crop-masked, renormalised and sorted best first. */
    fun isGeneralRust(ranked: List<Prediction>): Boolean {
        val top = ranked.firstOrNull() ?: return false
        if (top.labelKey !in RUST_LABELS) return false
        val runnerUpIsRust = ranked.getOrNull(1)?.labelKey in RUST_LABELS
        return runnerUpIsRust || top.probability < SURE_CONFIDENCE
    }

    /** Probability that the leaf has either rust (shown as the confidence of "Wheat rust"). */
    fun rustProbability(predictions: List<Prediction>): Float =
        predictions.filter { it.labelKey in RUST_LABELS }.sumOf { it.probability.toDouble() }.toFloat()
}
