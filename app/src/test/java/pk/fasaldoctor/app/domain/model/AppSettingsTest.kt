package pk.fasaldoctor.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class AppSettingsTest {

    @Test
    fun themeMode_fromKey_roundTrips() {
        ThemeMode.entries.forEach { assertEquals(it, ThemeMode.fromKey(it.key)) }
    }

    @Test
    fun themeMode_fromKey_unknownOrMissing_fallsBackToSystem() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromKey(null))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromKey("sepia"))
    }

    @Test
    fun appLanguage_fromTag_handlesRegionsAndCase() {
        assertEquals(AppLanguage.URDU, AppLanguage.fromTag("ur"))
        assertEquals(AppLanguage.URDU, AppLanguage.fromTag("ur-PK"))
        assertEquals(AppLanguage.URDU, AppLanguage.fromTag("UR_pk"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag("en-US"))
    }

    @Test
    fun appLanguage_fromTag_otherLanguages_fallBackToEnglish() {
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag("pa"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag(null))
    }

    @Test
    fun appLanguage_defaultIsUrdu() {
        assertEquals(AppLanguage.URDU, AppLanguage.DEFAULT)
    }
}
