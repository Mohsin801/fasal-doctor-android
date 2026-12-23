package pk.fasaldoctor.app.data.remote.auth

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pk.fasaldoctor.app.domain.model.AuthError

/** Robolectric: Firebase's exception constructors call android.text.TextUtils. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class AuthErrorMapperTest {

    private fun map(e: Throwable) = e.toAuthException().error

    @Test
    fun mapsFirebaseExceptions() {
        assertEquals(AuthError.NETWORK, map(FirebaseNetworkException("offline")))
        assertEquals(AuthError.TOO_MANY_REQUESTS, map(FirebaseTooManyRequestsException("slow down")))
        assertEquals(
            AuthError.WEAK_PASSWORD,
            map(FirebaseAuthWeakPasswordException("ERROR_WEAK_PASSWORD", "weak", "too short")),
        )
        assertEquals(
            AuthError.EMAIL_IN_USE,
            map(FirebaseAuthUserCollisionException("ERROR_EMAIL_ALREADY_IN_USE", "in use")),
        )
        assertEquals(
            AuthError.INVALID_EMAIL,
            map(FirebaseAuthInvalidCredentialsException("ERROR_INVALID_EMAIL", "bad email")),
        )
        assertEquals(
            AuthError.INVALID_CREDENTIALS,
            map(FirebaseAuthInvalidCredentialsException("ERROR_INVALID_CREDENTIAL", "wrong")),
        )
        assertEquals(
            AuthError.USER_DISABLED,
            map(FirebaseAuthInvalidUserException("ERROR_USER_DISABLED", "disabled")),
        )
        assertEquals(
            AuthError.INVALID_CREDENTIALS,
            map(FirebaseAuthInvalidUserException("ERROR_USER_NOT_FOUND", "no user")),
        )
        assertEquals(AuthError.UNKNOWN, map(IllegalStateException("?")))
    }
}
