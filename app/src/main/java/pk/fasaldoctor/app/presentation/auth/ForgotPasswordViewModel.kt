package pk.fasaldoctor.app.presentation.auth

import androidx.lifecycle.SavedStateHandle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import pk.fasaldoctor.app.domain.repository.AuthRepository
import javax.inject.Inject

@HiltViewModel
class ForgotPasswordViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val savedState: SavedStateHandle,
) : AuthFormViewModel() {

    /** The address the link was sent to; null while the form is showing. Survives process death. */
    val sentTo: StateFlow<String?> = savedState.getStateFlow(KEY_SENT_TO, null)

    fun sendResetLink(email: String) {
        val address = email.trim()
        submit({ auth.sendPasswordReset(address) }) {
            savedState[KEY_SENT_TO] = address
            AuthEvent.ResetLinkSent(address)
        }
    }

    private companion object {
        const val KEY_SENT_TO = "sent_to"
    }
}
