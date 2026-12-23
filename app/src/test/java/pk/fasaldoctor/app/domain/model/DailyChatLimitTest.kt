package pk.fasaldoctor.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class DailyChatLimitTest {

    @Test
    fun countsOnlyToday() {
        assertEquals(5, DailyChatLimit.usedToday("2026-11-29", 5, "2026-11-29"))
        assertEquals(0, DailyChatLimit.usedToday("2026-11-28", 20, "2026-11-29"))
        assertEquals(0, DailyChatLimit.usedToday(null, null, "2026-11-29"))
    }

    @Test
    fun remainingNeverGoesBelowZero() {
        assertEquals(20, DailyChatLimit.remaining(0))
        assertEquals(1, DailyChatLimit.remaining(19))
        assertEquals(0, DailyChatLimit.remaining(20))
        assertEquals(0, DailyChatLimit.remaining(25))
    }
}
