package pk.fasaldoctor.app.core.ui

/**
 * Time of day the way Urdu speakers say it: "صبح 9:42", "شام 6:15", not the locale's "AM 9:42".
 *
 * Android's Urdu AM/PM markers are the Latin "AM"/"PM", so the 12-hour time gets an Urdu day-part
 * word in front instead. On a phone set to 24-hour time, the plain "21:42" is shown (no word).
 * Digits stay Latin, like the rest of the app.
 */
object UrduClock {

    const val MORNING = "صبح" // 04:00–11:59
    const val NOON = "دوپہر" // 12:00–15:59
    const val EVENING = "شام" // 16:00–19:59
    const val NIGHT = "رات" // 20:00–03:59

    fun dayPart(hour: Int): String = when (hour) {
        in 4..11 -> MORNING
        in 12..15 -> NOON
        in 16..19 -> EVENING
        else -> NIGHT
    }

    /** [hour] is 0–23. */
    fun format(hour: Int, minute: Int, is24Hour: Boolean): String {
        val mm = minute.toString().padStart(2, '0')
        if (is24Hour) return "${hour.toString().padStart(2, '0')}:$mm"
        val h12 = if (hour % 12 == 0) 12 else hour % 12
        return "${dayPart(hour)} $h12:$mm"
    }
}
