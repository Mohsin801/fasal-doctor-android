package pk.fasaldoctor.app.presentation.auth

import dagger.hilt.android.lifecycle.HiltViewModel
import pk.fasaldoctor.app.domain.model.AuthError
import pk.fasaldoctor.app.domain.repository.AuthRepository
import pk.fasaldoctor.app.domain.usecase.SignInUseCase
import javax.inject.Inject

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val signIn: SignInUseCase,
    auth: AuthRepository,
) : AuthFormViewModel() {

    /** A guest opened this screen from Profile to save their account (link instead of a new user). */
    val isUpgrade: Boolean = auth.currentUserNow()?.isGuest == true

    fun signInWithEmail(email: String, password: String) =
        submit({ signIn.withEmail(email, password) }) { AuthEvent.SignedIn(it) }

    fun signInWithGoogle(idToken: String) =
        submit({ signIn.withGoogle(idToken) }) { AuthEvent.SignedIn(it) }

    fun continueAsGuest() = submit({ signIn.asGuest() }) { AuthEvent.SignedIn(it) }

    /** The Google account picker failed before Firebase was reached. */
    fun googlePickerFailed(error: AuthError) {
        if (error != AuthError.CANCELLED) fail(error)
    }
}
