package pk.fasaldoctor.app.domain.model

import java.util.Locale
import java.util.TimeZone

/**
 * Outbreak map data: anonymous counts per district, disease and ISO week. No user ids, names or
 * coordinates are part of it (see `firebase/firestore.rules`, `outbreak_weeks`).
 */
object OutbreakLabels {
    /** Only diseases are counted; healthy leaves are not reports. */
    val DISEASES: List<String> = listOf(
        "wheat_brown_rust",
        "wheat_yellow_rust",
        "cotton_leaf_curl",
        "cotton_bacterial_blight",
    )

    fun isReported(labelKey: String) = labelKey in DISEASES

    /** Counter name in a week document, e.g. `PK016_wheat_brown_rust`. */
    fun counterKey(districtCode: String, labelKey: String) = "${districtCode}_$labelKey"

    /** Splits a counter name, or null for any other field (or an unknown label). */
    fun parseCounterKey(key: String): Pair<String, String>? {
        val district = key.substringBefore('_', missingDelimiterValue = "")
        val label = key.substringAfter('_', missingDelimiterValue = "")
        return if (District.CODE_PATTERN.matches(district) && isReported(label)) district to label else null
    }
}

/** Reports per district code, then per disease label, summed over the chosen weeks. */
data class OutbreakCounts(val byDistrict: Map<String, Map<String, Int>>) {

    /** Total reports in [districtCode] for the labels [filter] accepts. */
    fun total(districtCode: String, filter: (String) -> Boolean = { true }): Int =
        byDistrict[districtCode].orEmpty().entries.sumOf { (label, n) -> if (filter(label)) n else 0 }

    companion object {
        val EMPTY = OutbreakCounts(emptyMap())

        /** Adds up week documents (counter name -> count each). */
        fun sum(weeks: Collection<Map<String, Long>>): OutbreakCounts {
            val out = mutableMapOf<String, MutableMap<String, Int>>()
            for (week in weeks) {
                for ((key, count) in week) {
                    val (district, label) = OutbreakLabels.parseCounterKey(key) ?: continue
                    val labels = out.getOrPut(district) { mutableMapOf() }
                    labels[label] = (labels[label] ?: 0) + count.toInt()
                }
            }
            return OutbreakCounts(out)
        }
    }
}

/** How far back the map looks. Counts are kept per ISO week, so the window is rounded out to whole weeks. */
enum class OutbreakPeriod(val days: Int) {
    LAST_30_DAYS(30),
    LAST_90_DAYS(90),
}

/**
 * ISO-8601 week ids like `2026-W48` (weeks start on Monday; week 1 holds the year's first
 * Thursday), computed in the phone's time zone. Pure arithmetic, because `java.time` needs API 26.
 */
object IsoWeek {

    private const val DAY_MS = 86_400_000L

    /** Also checked by the Firestore rules. */
    val ID_PATTERN = Regex("20[2-9][0-9]-W(0[1-9]|[1-4][0-9]|5[0-3])")

    fun of(epochMillis: Long, zone: TimeZone = TimeZone.getDefault()): String =
        ofEpochDay(Math.floorDiv(epochMillis + zone.getOffset(epochMillis), DAY_MS))

    fun ofEpochDay(epochDay: Long): String {
        val dayOfWeek = Math.floorMod(epochDay + 3, 7L) + 1 // 1970-01-01 was a Thursday; Monday = 1
        val thursday = epochDay - dayOfWeek + 4
        val year = yearOfEpochDay(thursday)
        val week = (thursday - epochDayOfJan1(year)) / 7 + 1
        // Locale.ROOT: an id must never get locale digits (e.g. Urdu numerals).
        return String.format(Locale.ROOT, "%04d-W%02d", year, week)
    }

    /** The distinct weeks that overlap the last [days] days up to [nowMillis], oldest first. */
    fun lastDays(days: Int, nowMillis: Long, zone: TimeZone = TimeZone.getDefault()): List<String> {
        val today = Math.floorDiv(nowMillis + zone.getOffset(nowMillis), DAY_MS)
        return ((today - days + 1)..today).map(::ofEpochDay).distinct()
    }

    private fun epochDayOfJan1(year: Int): Long {
        // Days from 1970-01-01 to January 1st of [year] (proleptic Gregorian).
        val y = year - 1L
        return 365L * (year - 1970) + (y / 4 - y / 100 + y / 400) - (1969L / 4 - 1969L / 100 + 1969L / 400)
    }

    private fun yearOfEpochDay(epochDay: Long): Int {
        var year = (1970 + Math.floorDiv(epochDay, 365L)).toInt()
        while (epochDayOfJan1(year) > epochDay) year--
        while (epochDayOfJan1(year + 1) <= epochDay) year++
        return year
    }
}
