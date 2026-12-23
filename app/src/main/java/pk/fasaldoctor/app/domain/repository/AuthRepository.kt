package pk.fasaldoctor.app.domain.repository

import kotlinx.coroutines.flow.Flow
import pk.fasaldoctor.app.domain.model.SignInResult
import pk.fasaldoctor.app.domain.model.UserProfile

/**
 * Firebase Authentication (Spark plan): Google, email/password and anonymous guest.
 *
 * When a guest signs in with Google or registers with email, the guest account is *linked*: the
 * uid stays the same, so their history stays theirs. Failures are [pk.fasaldoctor.app.domain.model.AuthException].
 */
interface AuthRepository {

    /** The signed-in user (null when signed out). Emits again after every sign-in, link or sign-out. */
    val currentUser: Flow<UserProfile?>

    /** The signed-in user right now, read from Firebase's on-device cache. */
    fun currentUserNow(): UserProfile?

    suspend fun continueAsGuest(): Result<SignInResult>

    /** [idToken] comes from Credential Manager's Google ID token credential. */
    suspend fun signInWithGoogle(idToken: String): Result<SignInResult>

    suspend fun signInWithEmail(email: String, password: String): Result<SignInResult>

    /** Creates an email account (or links the guest to it) and sends a verification email. */
    suspend fun register(name: String, email: String, password: String): Result<SignInResult>

    suspend fun sendPasswordReset(email: String): Result<Unit>

    suspend fun sendEmailVerification(): Result<Unit>

    /** Refreshes the user from the server, e.g. after they tapped the verification link. */
    suspend fun reloadUser(): Result<UserProfile?>

    suspend fun signOut()
}
