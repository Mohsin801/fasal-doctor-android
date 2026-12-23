package pk.fasaldoctor.app.data.repository

import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import com.google.firebase.auth.AuthCredential
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import pk.fasaldoctor.app.data.remote.auth.toAuthException
import pk.fasaldoctor.app.domain.model.AuthException
import pk.fasaldoctor.app.domain.model.AuthProvider
import pk.fasaldoctor.app.domain.model.SignInResult
import pk.fasaldoctor.app.domain.model.UserProfile
import pk.fasaldoctor.app.domain.repository.AuthRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [AuthRepository] on Firebase Authentication. Everything used here is free on the Spark plan
 * (no phone/SMS auth). Firebase keeps the signed-in user on the device, so the app opens offline.
 */
@Singleton
class FirebaseAuthRepository @Inject constructor(
    private val auth: FirebaseAuth,
    @ApplicationContext private val context: Context,
) : AuthRepository {

    // Firebase's AuthStateListener does not fire for a link, a profile change or a reload,
    // so the repository republishes the user itself after those.
    private val state = MutableStateFlow(auth.currentUser?.toProfile())

    init {
        auth.addAuthStateListener { publish() }
    }

    override val currentUser: StateFlow<UserProfile?> = state.asStateFlow()

    override fun currentUserNow(): UserProfile? = auth.currentUser?.toProfile()

    override suspend fun continueAsGuest() = runAuth {
        auth.signInAnonymously().await()
        signedIn()
    }

    override suspend fun signInWithGoogle(idToken: String) = runAuth {
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        val guest = auth.currentUser?.takeIf { it.isAnonymous }
        if (guest == null) {
            auth.signInWithCredential(credential).await()
            return@runAuth signedIn()
        }
        try {
            // Same uid, so the guest's scans simply stay theirs.
            guest.linkWithCredential(credential).await()
            signedIn()
        } catch (e: FirebaseAuthUserCollisionException) {
            // This Google account already has a Fasal Doctor account: sign in to that one.
            // The guest's scans on this phone are moved to it (see SignInUseCase).
            val existing: AuthCredential = e.updatedCredential ?: credential
            auth.signInWithCredential(existing).await()
            signedIn(replacedGuestUid = guest.uid)
        }
    }

    override suspend fun signInWithEmail(email: String, password: String) = runAuth {
        val guestUid = auth.currentUser?.takeIf { it.isAnonymous }?.uid
        auth.signInWithEmailAndPassword(email, password).await()
        signedIn(replacedGuestUid = guestUid)
    }

    override suspend fun register(name: String, email: String, password: String) = runAuth {
        val guest = auth.currentUser?.takeIf { it.isAnonymous }
        val user = if (guest != null) {
            guest.linkWithCredential(EmailAuthProvider.getCredential(email, password)).await().user
        } else {
            auth.createUserWithEmailAndPassword(email, password).await().user
        } ?: error("Firebase returned no user")

        // The account exists at this point; a failed name or email step must not undo it.
        bestEffort("set name") {
            user.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(name).build()).await()
        }
        bestEffort("send verification") {
            auth.useAppLanguage()
            user.sendEmailVerification().await()
        }
        bestEffort("reload user") { user.reload().await() }
        signedIn()
    }

    override suspend fun sendPasswordReset(email: String): Result<Unit> = runAuth {
        auth.useAppLanguage()
        try {
            auth.sendPasswordResetEmail(email).await()
        } catch (_: FirebaseAuthInvalidUserException) {
            // Only reachable if email enumeration protection is turned off. Report success
            // anyway, so the screen never reveals which emails have accounts.
        }
        Unit
    }

    override suspend fun sendEmailVerification(): Result<Unit> = runAuth {
        val user = auth.currentUser ?: error("Not signed in")
        auth.useAppLanguage()
        user.sendEmailVerification().await()
        Unit
    }

    override suspend fun reloadUser(): Result<UserProfile?> = runAuth {
        auth.currentUser?.reload()?.await()
        publish()
        state.value
    }

    override suspend fun signOut() {
        auth.signOut()
        publish()
        // Forget the chosen Google account, so the next sign-in shows the account picker again.
        bestEffort("clear credential state") {
            CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
        }
    }

    private fun publish() {
        state.value = auth.currentUser?.toProfile()
    }

    private fun signedIn(replacedGuestUid: String? = null): SignInResult {
        publish()
        val user = state.value ?: error("Signed in but Firebase has no current user")
        return SignInResult(user, replacedGuestUid?.takeIf { it != user.uid })
    }

    private suspend fun <T> runAuth(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        val error: AuthException = e.toAuthException()
        Log.w(TAG, "Auth failed: ${error.error}", e)
        Result.failure(error)
    }

    private suspend fun bestEffort(what: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not $what", e)
        }
    }

    private companion object {
        const val TAG = "FasalAuth"
    }
}

/** Display name and email can live on the provider entries only (e.g. right after linking). */
internal fun FirebaseUser.toProfile(): UserProfile {
    val providerIds = providerData.map { it.providerId }
    val provider = when {
        isAnonymous -> AuthProvider.GUEST
        GoogleAuthProvider.PROVIDER_ID in providerIds -> AuthProvider.GOOGLE
        else -> AuthProvider.EMAIL
    }
    return UserProfile(
        uid = uid,
        displayName = displayName?.takeIf { it.isNotBlank() }
            ?: providerData.firstNotNullOfOrNull { it.displayName?.takeIf(String::isNotBlank) },
        email = email?.takeIf { it.isNotBlank() }
            ?: providerData.firstNotNullOfOrNull { it.email?.takeIf(String::isNotBlank) },
        provider = provider,
        emailVerified = isEmailVerified,
    )
}
