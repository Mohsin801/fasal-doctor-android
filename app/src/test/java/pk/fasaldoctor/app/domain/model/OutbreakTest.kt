package pk.fasaldoctor.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.IsoFields
import java.util.Locale
import java.util.TimeZone

class OutbreakTest {

    private val utc = TimeZone.getTimeZone("UTC")
    private val karachi = TimeZone.getTimeZone("Asia/Karachi")

    private fun day(text: String) = LocalDate.parse(text).toEpochDay()

    @Test
    fun isoWeek_knownDates() {
        assertEquals("2026-W48", IsoWeek.ofEpochDay(day("2026-11-29"))) // Sunday
        assertEquals("2026-W49", IsoWeek.ofEpochDay(day("2026-11-30"))) // Monday
        assertEquals("2026-W01", IsoWeek.ofEpochDay(day("2026-01-01")))
        assertEquals("2020-W53", IsoWeek.ofEpochDay(day("2021-01-03")))
        assertEquals("2025-W01", IsoWeek.ofEpochDay(day("2024-12-30")))
        assertEquals("2026-W53", IsoWeek.ofEpochDay(day("2027-01-01")))
    }

    @Test
    fun isoWeek_matchesJavaTime_forEveryDayOf2020To2032() {
        var date = LocalDate.parse("2020-01-01")
        while (date.year < 2033) {
            val expected = String.format(
                Locale.ROOT,
                "%04d-W%02d",
                date.get(IsoFields.WEEK_BASED_YEAR),
                date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR),
            )
            assertEquals(date.toString(), expected, IsoWeek.ofEpochDay(date.toEpochDay()))
            assertTrue(IsoWeek.ID_PATTERN.matches(expected))
            date = date.plusDays(1)
        }
    }

    @Test
    fun isoWeek_usesThePhonesTimeZone() {
        // Sunday 20:00 UTC is already Monday 01:00 in Pakistan.
        val millis = LocalDate.parse("2026-11-29").atTime(20, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        assertEquals("2026-W48", IsoWeek.of(millis, utc))
        assertEquals("2026-W49", IsoWeek.of(millis, karachi))
    }

    @Test
    fun isoWeek_neverUsesLocaleDigits() {
        val default = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG"))
            assertEquals("2026-W48", IsoWeek.ofEpochDay(day("2026-11-29")))
        } finally {
            Locale.setDefault(default)
        }
    }

    @Test
    fun lastDays_coversWholeWeeksOverlappingTheWindow() {
        val now = LocalDate.parse("2026-11-29").atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        assertEquals(
            listOf("2026-W44", "2026-W45", "2026-W46", "2026-W47", "2026-W48"),
            IsoWeek.lastDays(30, now, utc),
        )
        // 90 days ending on a Sunday: 12 whole weeks plus 6 days of the week before.
        assertEquals(13, IsoWeek.lastDays(90, now, utc).size)
        // Ending mid-week (Wednesday), the window touches one more week: at most 14 reads.
        val wednesday = LocalDate.parse("2026-11-25").atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        assertEquals(14, IsoWeek.lastDays(90, wednesday, utc).size)
        // 30 days ending on a Monday start on a Sunday: 6 weeks, the most the map ever reads for 30 days.
        val monday = LocalDate.parse("2026-11-30").atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        assertEquals(
            listOf("2026-W44", "2026-W45", "2026-W46", "2026-W47", "2026-W48", "2026-W49"),
            IsoWeek.lastDays(30, monday, utc),
        )
    }

    @Test
    fun counterKey_roundTrips_andRejectsOtherFields() {
        val key = OutbreakLabels.counterKey("PK016", "wheat_brown_rust")
        assertEquals("PK016_wheat_brown_rust", key)
        assertEquals("PK016" to "wheat_brown_rust", OutbreakLabels.parseCounterKey(key))
        assertNull(OutbreakLabels.parseCounterKey("week"))
        assertNull(OutbreakLabels.parseCounterKey("lastKey"))
        assertNull(OutbreakLabels.parseCounterKey("PK016_wheat_healthy"))
        assertNull(OutbreakLabels.parseCounterKey("PK16_wheat_brown_rust"))
    }

    @Test
    fun onlyDiseasesAreReported() {
        assertTrue(OutbreakLabels.isReported("cotton_leaf_curl"))
        assertFalse(OutbreakLabels.isReported("wheat_healthy"))
        assertFalse(OutbreakLabels.isReported("cotton_healthy"))
        assertFalse(OutbreakLabels.isReported("unknown"))
    }

    @Test
    fun sum_addsWeeks_andFilters() {
        val counts = OutbreakCounts.sum(
            listOf(
                mapOf("PK016_wheat_brown_rust" to 2L, "PK016_wheat_yellow_rust" to 1L, "lastKey" to 9L),
                mapOf("PK016_wheat_brown_rust" to 3L, "PK021_cotton_leaf_curl" to 4L),
            )
        )
        assertEquals(mapOf("wheat_brown_rust" to 5, "wheat_yellow_rust" to 1), counts.byDistrict["PK016"])
        assertEquals(6, counts.total("PK016"))
        assertEquals(5, counts.total("PK016") { it == "wheat_brown_rust" })
        assertEquals(4, counts.total("PK021"))
        assertEquals(0, counts.total("PK001"))
    }
}
