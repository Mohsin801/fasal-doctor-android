package pk.fasaldoctor.app.core.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class UrduClockTest {

    @Test
    fun twelveHour_putsUrduDayPartBeforeTheTime() {
        assertEquals("صبح 9:42", UrduClock.format(9, 42, is24Hour = false))
        assertEquals("دوپہر 12:05", UrduClock.format(12, 5, is24Hour = false))
        assertEquals("شام 6:15", UrduClock.format(18, 15, is24Hour = false))
        assertEquals("رات 11:00", UrduClock.format(23, 0, is24Hour = false))
        assertEquals("رات 12:30", UrduClock.format(0, 30, is24Hour = false))
    }

    @Test
    fun dayPartBoundaries() {
        assertEquals(UrduClock.NIGHT, UrduClock.dayPart(3))
        assertEquals(UrduClock.MORNING, UrduClock.dayPart(4))
        assertEquals(UrduClock.MORNING, UrduClock.dayPart(11))
        assertEquals(UrduClock.NOON, UrduClock.dayPart(12))
        assertEquals(UrduClock.NOON, UrduClock.dayPart(15))
        assertEquals(UrduClock.EVENING, UrduClock.dayPart(16))
        assertEquals(UrduClock.EVENING, UrduClock.dayPart(19))
        assertEquals(UrduClock.NIGHT, UrduClock.dayPart(20))
    }

    @Test
    fun twentyFourHour_hasNoDayPartAndNoLatinMarker() {
        assertEquals("21:42", UrduClock.format(21, 42, is24Hour = true))
        assertEquals("07:05", UrduClock.format(7, 5, is24Hour = true))
    }
}
