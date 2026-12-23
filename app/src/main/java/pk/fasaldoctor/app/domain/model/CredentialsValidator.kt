package pk.fasaldoctor.app.domain.model

/** Checks sign-in form input on the phone before anything is sent to Firebase. */
object CredentialsValidator {

    /** Firebase's own minimum password length. */
    const val MIN_PASSWORD_LENGTH = 6

    // Deliberately simple: Firebase does the real check. Pure Kotlin, so no android.util.Patterns.
    private val EMAIL = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$")

    enum class Problem { EMPTY, INVALID_EMAIL, PASSWORD_TOO_SHORT }

    fun checkEmail(email: String): Problem? = when {
        email.isBlank() -> Problem.EMPTY
        !EMAIL.matches(email.trim()) -> Problem.INVALID_EMAIL
        else -> null
    }

    /** At sign-in only emptiness is checked; older passwords may follow other rules. */
    fun checkPasswordForSignIn(password: String): Problem? =
        if (password.isEmpty()) Problem.EMPTY else null

    fun checkNewPassword(password: String): Problem? = when {
        password.isEmpty() -> Problem.EMPTY
        password.length < MIN_PASSWORD_LENGTH -> Problem.PASSWORD_TOO_SHORT
        else -> null
    }

    fun checkName(name: String): Problem? = if (name.isBlank()) Problem.EMPTY else null
}
