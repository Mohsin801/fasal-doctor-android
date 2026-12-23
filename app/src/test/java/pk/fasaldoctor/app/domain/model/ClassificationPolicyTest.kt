package pk.fasaldoctor.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClassificationPolicyTest {

    // Same labels and thresholds as assets/model_meta.json (run_20261128).
    private val config = ModelConfig(
        version = "test",
        labels = listOf(
            "wheat_healthy", "wheat_brown_rust", "wheat_yellow_rust",
            "cotton_healthy", "cotton_leaf_curl", "cotton_bacterial_blight", "unknown",
        ),
        unknownLabel = "unknown",
        cropLabels = mapOf(
            Crop.WHEAT to listOf("wheat_healthy", "wheat_brown_rust", "wheat_yellow_rust"),
            Crop.COTTON to listOf("cotton_healthy", "cotton_leaf_curl", "cotton_bacterial_blight"),
        ),
        minConfidence = 0.85f,
        minMargin = 0.15f,
        inputSize = 224,
    )

    private fun probs(vararg values: Float) = floatArrayOf(*values)

    @Test
    fun confidentWheatAnswer_isAccepted() {
        val decision = ClassificationPolicy.decide(
            probs(0.04f, 0.93f, 0.01f, 0f, 0f, 0f, 0.02f), Crop.WHEAT, config,
        )
        assertTrue(decision is ClassificationDecision.Accepted)
        decision as ClassificationDecision.Accepted
        assertEquals("wheat_brown_rust", decision.top.labelKey)
        assertEquals(0.93f, decision.top.probability, 1e-4f)
        // Sure (>= 0.85) and the runner-up (healthy 0.04) is not the other rust: one rust name.
        assertFalse(decision.generalRust)
    }

    @Test
    fun rustWithOtherRustAsRunnerUp_isGeneralRust() {
        // Confident brown rust, but yellow rust is second: show "Wheat rust (likely brown rust)".
        val decision = ClassificationPolicy.decide(
            probs(0.01f, 0.90f, 0.07f, 0f, 0f, 0f, 0.02f), Crop.WHEAT, config,
        ) as ClassificationDecision.Accepted
        assertEquals("wheat_brown_rust", decision.top.labelKey)
        assertTrue(decision.generalRust)
        assertEquals(0.97f, WheatRustRule.rustProbability(decision.ranked), 1e-4f)
    }

    @Test
    fun rustBelowSureConfidence_isGeneralRust() {
        // v2 thresholds (τ 0.60): accepted at 0.70, below 0.85, runner-up healthy.
        val v2 = config.copy(minConfidence = 0.60f)
        val decision = ClassificationPolicy.decide(
            probs(0.25f, 0.02f, 0.70f, 0f, 0f, 0f, 0.03f), Crop.WHEAT, v2,
        ) as ClassificationDecision.Accepted
        assertEquals("wheat_yellow_rust", decision.top.labelKey)
        assertTrue(decision.generalRust)
    }

    @Test
    fun healthyOrCottonAnswers_areNeverGeneralRust() {
        val v2 = config.copy(minConfidence = 0.60f)
        val healthy = ClassificationPolicy.decide(
            probs(0.70f, 0.20f, 0.08f, 0f, 0f, 0f, 0.02f), Crop.WHEAT, v2,
        ) as ClassificationDecision.Accepted
        assertFalse(healthy.generalRust)
        val cotton = ClassificationPolicy.decide(
            probs(0f, 0f, 0f, 0.05f, 0.70f, 0.20f, 0.05f), Crop.COTTON, v2,
        ) as ClassificationDecision.Accepted
        assertFalse(cotton.generalRust)
    }

    @Test
    fun otherCropLabels_areMaskedOut_andTheRestRenormalised() {
        // Cotton leaf curl has the highest raw score, but the farmer chose wheat.
        val decision = ClassificationPolicy.decide(
            probs(0.05f, 0.40f, 0.01f, 0.02f, 0.50f, 0.01f, 0.01f), Crop.WHEAT, config,
        )
        assertEquals(
            listOf("wheat_brown_rust", "wheat_healthy", "wheat_yellow_rust", "unknown"),
            decision.ranked.map { it.labelKey },
        )
        assertEquals(1f, decision.ranked.sumOf { it.probability.toDouble() }.toFloat(), 1e-4f)
        // 0.40 / 0.47 = 0.851 >= 0.85 and margin 0.851 - 0.106 >= 0.15.
        assertTrue(decision is ClassificationDecision.Accepted)
        assertEquals(0.40f / 0.47f, decision.ranked.first().probability, 1e-4f)
    }

    @Test
    fun unknownOnTop_isNotRecognised() {
        val decision = ClassificationPolicy.decide(
            probs(0.01f, 0.01f, 0.01f, 0.01f, 0.01f, 0.01f, 0.94f), Crop.COTTON, config,
        )
        assertEquals(RejectReason.NOT_RECOGNISED, (decision as ClassificationDecision.Rejected).reason)
    }

    @Test
    fun topBelowMinConfidence_isLowConfidence() {
        val decision = ClassificationPolicy.decide(
            probs(0.10f, 0.80f, 0.05f, 0f, 0f, 0f, 0.05f), Crop.WHEAT, config,
        )
        assertEquals(RejectReason.LOW_CONFIDENCE, (decision as ClassificationDecision.Rejected).reason)
    }

    @Test
    fun smallMarginToSecond_isAmbiguous() {
        // Thresholds that let a close call pass τ, to isolate the margin rule.
        val lenient = config.copy(minConfidence = 0.5f, minMargin = 0.15f)
        val decision = ClassificationPolicy.decide(
            probs(0f, 0.55f, 0.45f, 0f, 0f, 0f, 0f), Crop.WHEAT, lenient,
        )
        assertEquals(RejectReason.AMBIGUOUS, (decision as ClassificationDecision.Rejected).reason)
    }

    @Test
    fun exactlyAtThreshold_isAccepted() {
        val decision = ClassificationPolicy.decide(
            probs(0f, 0f, 0f, 0.875f, 0.125f, 0f, 0f), Crop.COTTON, config.copy(minConfidence = 0.875f),
        )
        assertTrue(decision is ClassificationDecision.Accepted)
    }

    @Test
    fun allZeroForChosenCrop_isNotRecognised() {
        val decision = ClassificationPolicy.decide(
            probs(0f, 0f, 0f, 0.5f, 0.5f, 0f, 0f), Crop.WHEAT, config,
        )
        assertEquals(RejectReason.NOT_RECOGNISED, (decision as ClassificationDecision.Rejected).reason)
    }

    @Test(expected = IllegalArgumentException::class)
    fun wrongOutputSize_fails() {
        ClassificationPolicy.decide(probs(1f, 0f), Crop.WHEAT, config)
    }
}
