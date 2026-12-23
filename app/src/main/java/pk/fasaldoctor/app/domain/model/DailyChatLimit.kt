package pk.fasaldoctor.app.domain.model

/**
 * Client-side cap that protects the free Gemini quota: each account can send [PER_DAY] questions
 * per local calendar day. The count is stored on the phone per uid and starts again each day.
 */
object DailyChatLimit {

    const val PER_DAY = 20

    /** Questions already sent today, given the stored day key and count. */
    fun usedToday(storedDay: String?, storedCount: Int?, today: String): Int =
        if (storedDay == today) (storedCount ?: 0).coerceAtLeast(0) else 0

    fun remaining(used: Int): Int = (PER_DAY - used).coerceIn(0, PER_DAY)
}
