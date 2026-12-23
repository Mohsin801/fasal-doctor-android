package pk.fasaldoctor.app.data.content

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pk.fasaldoctor.app.domain.model.AppLanguage
import pk.fasaldoctor.app.domain.model.WheatRustRule
import java.io.File

/** Every model label (except unknown) and the general "Wheat rust" entry need complete text in both languages. */
class DiseaseContentParserTest {

    private val labels = File("src/main/assets/labels.txt").readLines()
        .map { it.trim() }
        .filter { it.isNotEmpty() && it != "unknown" } + WheatRustRule.GENERAL_RUST

    private fun load(language: AppLanguage) = DiseaseContentParser.parse(
        File("src/main/assets/" + AssetDiseaseContentSource.fileName(language)).readText(),
    )

    @Test
    fun bothLanguages_coverEveryLabel() {
        AppLanguage.entries.forEach { language ->
            assertEquals("$language labels", labels.toSet(), load(language).keys)
        }
    }

    @Test
    fun everyEntry_isComplete() {
        AppLanguage.entries.forEach { language ->
            load(language).values.forEach { info ->
                val where = "$language/${info.labelKey}"
                assertTrue("$where name", info.name.isNotBlank())
                assertTrue("$where summary", info.summary.isNotBlank())
                assertTrue("$where symptoms", info.symptoms.isNotEmpty())
                assertTrue("$where prevention", info.prevention.isNotEmpty())
                assertTrue("$where short name", info.shortName.isNotBlank())
                assertEquals("$where healthy flag", info.labelKey.endsWith("_healthy"), info.isHealthy)
                if (!info.isHealthy) assertTrue("$where treatment", info.treatment.isNotEmpty())
                assertFalse("$where blank item", (info.symptoms + info.treatment + info.prevention).any { it.isBlank() })
            }
        }
    }

    @Test
    fun rusts_haveShortNames_forTheGeneralRustTitle() {
        AppLanguage.entries.forEach { language ->
            val content = load(language)
            val brown = content.getValue(WheatRustRule.BROWN_RUST)
            val yellow = content.getValue(WheatRustRule.YELLOW_RUST)
            assertTrue("$language brown short name", brown.shortName != brown.name)
            assertTrue("$language yellow short name", yellow.shortName != yellow.name)
            assertTrue("$language distinct", brown.shortName != yellow.shortName)
        }
    }

    @Test
    fun urduAndEnglish_haveTheSameNumberOfItems() {
        val urdu = load(AppLanguage.URDU)
        val english = load(AppLanguage.ENGLISH)
        labels.forEach { label ->
            val ur = urdu.getValue(label)
            val en = english.getValue(label)
            assertEquals("$label symptoms", en.symptoms.size, ur.symptoms.size)
            assertEquals("$label treatment", en.treatment.size, ur.treatment.size)
            assertEquals("$label prevention", en.prevention.size, ur.prevention.size)
        }
    }
}
