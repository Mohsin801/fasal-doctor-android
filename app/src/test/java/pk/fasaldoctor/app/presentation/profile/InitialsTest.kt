package pk.fasaldoctor.app.presentation.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InitialsTest {

    @Test
    fun firstAndLastWord() {
        assertEquals("AK", initialsOf("ali raza khan", null))
        assertEquals("A", initialsOf("  Ali  ", null))
    }

    @Test
    fun urduName() {
        assertEquals("مح", initialsOf("محسن حسن", null))
    }

    @Test
    fun fallsBackToEmail() {
        assertEquals("F", initialsOf(null, "farmer@example.com"))
        assertEquals("F", initialsOf("  ", "farmer@example.com"))
    }

    @Test
    fun nothingUsable() {
        assertNull(initialsOf(null, null))
        assertNull(initialsOf("123", "  "))
    }
}
