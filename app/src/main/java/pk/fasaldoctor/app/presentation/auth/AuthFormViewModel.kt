package pk.fasaldoctor.app.presentation.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import pk.fasaldoctor.app.domain.model.AuthError
import pk.fasaldoctor.app.domain.model.AuthException
import pk.fasaldoctor.app.domain.model.SignInResult

/** One-off results of a sign-in form, delivered once to the screen. */
sealed interface AuthEvent {
    data class SignedIn(val result: SignInResult) : AuthEvent
    data class ResetLinkSent(val email: String) : AuthEvent
    data class Failed(val error: AuthError) : AuthEvent
}

/** Shared by the sign-in screens: a busy flag (one request at a time) and an event stream. */
abstract class AuthFormViewModel : ViewModel() {

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _events = Channel<AuthEvent>(Channel.BUFFERED)
    val events: Flow<AuthEvent> = _events.receiveAsFlow()

    protected fun <T> submit(request: suspend () -> Result<T>, onSuccess: (T) -> AuthEvent) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val result = request()
            _busy.value = false
            _events.send(
                result.fold(
                    onSuccess = onSuccess,
                    onFailure = { AuthEvent.Failed((it as? AuthException)?.error ?: AuthError.UNKNOWN) },
                )
            )
        }
    }

    protected fun fail(error: AuthError) {
        viewModelScope.launch { _events.send(AuthEvent.Failed(error)) }
    }
}
