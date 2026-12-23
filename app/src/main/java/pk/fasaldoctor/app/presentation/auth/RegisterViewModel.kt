package pk.fasaldoctor.app.presentation.auth

import dagger.hilt.android.lifecycle.HiltViewModel
import pk.fasaldoctor.app.domain.repository.AuthRepository
import pk.fasaldoctor.app.domain.usecase.SignInUseCase
import javax.inject.Inject

@HiltViewModel
class RegisterViewModel @Inject constructor(
    private val signIn: SignInUseCase,
    auth: AuthRepository,
) : AuthFormViewModel() {

    /** A guest is saving their account: the new email account is linked to the same uid. */
    val isUpgrade: Boolean = auth.currentUserNow()?.isGuest == true

    fun register(name: String, email: String, password: String) =
        submit({ signIn.register(name, email, password) }) { AuthEvent.SignedIn(it) }
}
