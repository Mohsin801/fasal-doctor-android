package pk.fasaldoctor.app.data.ml

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pk.fasaldoctor.app.domain.model.Crop
import java.io.File

/** Checks the real files shipped in the APK (unit tests run with the app module as working dir). */
class ModelMetadataParserTest {

    private val meta = File("src/main/assets/model_meta.json").readText()
    private val labels = File("src/main/assets/labels.txt").readText()

    @Test
    fun bundledMetadata_parses_withAppThresholds() {
        val config = ModelMetadataParser.parse(meta, labels)

        assertEquals(7, config.labels.size)
        assertEquals("unknown", config.unknownLabel)
        assertEquals(224, config.inputSize)
        // Thresholds come from the shipped file (v2: τ 0.60, δ 0.15) and must be sensible.
        val thresholds = JSONObject(meta).getJSONObject("thresholds")
        assertEquals(thresholds.getDouble("min_confidence").toFloat(), config.minConfidence, 1e-6f)
        assertEquals(thresholds.getDouble("min_margin").toFloat(), config.minMargin, 1e-6f)
        assertTrue(config.minConfidence in 0.5f..0.99f)
        assertTrue(config.minMargin in 0.05f..0.5f)
        assertEquals(
            listOf("wheat_healthy", "wheat_brown_rust", "wheat_yellow_rust"),
            config.cropLabels[Crop.WHEAT],
        )
        assertEquals(
            listOf("cotton_healthy", "cotton_leaf_curl", "cotton_bacterial_blight"),
            config.cropLabels[Crop.COTTON],
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun labelsTxtInDifferentOrder_fails() {
        val shuffled = labels.lines().filter { it.isNotBlank() }.reversed().joinToString("\n")
        ModelMetadataParser.parse(meta, shuffled)
    }
}
