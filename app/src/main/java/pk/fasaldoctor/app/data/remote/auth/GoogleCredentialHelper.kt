package pk.fasaldoctor.app.data.remote.auth

import android.app.Activity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.domain.model.AuthError
import pk.fasaldoctor.app.domain.model.AuthException
import javax.inject.Inject

/**
 * Google sign-in through Credential Manager (the old GoogleSignInClient is deprecated).
 *
 * Shows Google's account picker and returns a Google ID token for Firebase. It needs an Activity
 * to show the picker, so the screen calls it and hands only the token to its ViewModel.
 * The server client id is the Firebase "Web client" OAuth id, which the google-services plugin
 * generates as `default_web_client_id` from app/google-services.json.
 */
class GoogleCredentialHelper @Inject constructor() {

    /** Throws [AuthException]: [AuthError.CANCELLED] when the user closes the picker. */
    suspend fun requestIdToken(activity: Activity): String {
        val option = GetSignInWithGoogleOption.Builder(activity.getString(R.string.default_web_client_id))
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(option)
            .build()

        val credential = try {
            CredentialManager.create(activity).getCredential(activity, request).credential
        } catch (e: GetCredentialCancellationException) {
            throw AuthException(AuthError.CANCELLED, e)
        } catch (e: NoCredentialException) {
            throw AuthException(AuthError.NO_GOOGLE_ACCOUNT, e)
        } catch (e: GetCredentialException) {
            throw AuthException(AuthError.UNKNOWN, e)
        }

        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            try {
                return GoogleIdTokenCredential.createFrom(credential.data).idToken
            } catch (e: GoogleIdTokenParsingException) {
                throw AuthException(AuthError.UNKNOWN, e)
            }
        }
        throw AuthException(AuthError.UNKNOWN)
    }
}
