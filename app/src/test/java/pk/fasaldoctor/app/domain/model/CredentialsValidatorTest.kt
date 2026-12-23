package pk.fasaldoctor.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pk.fasaldoctor.app.domain.model.CredentialsValidator.Problem

class CredentialsValidatorTest {

    @Test
    fun email() {
        assertNull(CredentialsValidator.checkEmail("farmer@example.com"))
        assertNull(CredentialsValidator.checkEmail("  ali.khan+test@example.com "))
        assertEquals(Problem.EMPTY, CredentialsValidator.checkEmail("   "))
        assertEquals(Problem.INVALID_EMAIL, CredentialsValidator.checkEmail("farmer"))
        assertEquals(Problem.INVALID_EMAIL, CredentialsValidator.checkEmail("farmer@example"))
        assertEquals(Problem.INVALID_EMAIL, CredentialsValidator.checkEmail("far mer@example.com"))
    }

    @Test
    fun signInPasswordOnlyNeedsSomething() {
        assertNull(CredentialsValidator.checkPasswordForSignIn("abc"))
        assertEquals(Problem.EMPTY, CredentialsValidator.checkPasswordForSignIn(""))
    }

    @Test
    fun newPasswordNeedsFirebaseMinimum() {
        assertNull(CredentialsValidator.checkNewPassword("123456"))
        assertEquals(Problem.PASSWORD_TOO_SHORT, CredentialsValidator.checkNewPassword("12345"))
        assertEquals(Problem.EMPTY, CredentialsValidator.checkNewPassword(""))
    }

    @Test
    fun name() {
        assertNull(CredentialsValidator.checkName("محسن"))
        assertEquals(Problem.EMPTY, CredentialsValidator.checkName("  "))
    }
}
