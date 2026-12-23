package pk.fasaldoctor.app.data.remote.auth

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import pk.fasaldoctor.app.domain.model.AuthError
import pk.fasaldoctor.app.domain.model.AuthException

/**
 * Maps Firebase exceptions to [AuthError]. Firebase's email enumeration protection (on by default)
 * reports both "wrong password" and "no such user" as invalid credentials, so the UI never reveals
 * which emails have accounts.
 */
internal fun Throwable.toAuthException(): AuthException = when (this) {
    is AuthException -> this
    is FirebaseNetworkException -> AuthException(AuthError.NETWORK, this)
    is FirebaseTooManyRequestsException -> AuthException(AuthError.TOO_MANY_REQUESTS, this)
    // Subclass of the invalid-credentials exception, so it is checked first.
    is FirebaseAuthWeakPasswordException -> AuthException(AuthError.WEAK_PASSWORD, this)
    is FirebaseAuthUserCollisionException -> AuthException(AuthError.EMAIL_IN_USE, this)
    is FirebaseAuthInvalidUserException ->
        if (errorCode == "ERROR_USER_DISABLED") AuthException(AuthError.USER_DISABLED, this)
        else AuthException(AuthError.INVALID_CREDENTIALS, this)
    is FirebaseAuthInvalidCredentialsException ->
        if (errorCode == "ERROR_INVALID_EMAIL") AuthException(AuthError.INVALID_EMAIL, this)
        else AuthException(AuthError.INVALID_CREDENTIALS, this)
    else -> AuthException(AuthError.UNKNOWN, this)
}
