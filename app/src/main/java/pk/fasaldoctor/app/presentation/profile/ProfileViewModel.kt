package pk.fasaldoctor.app.presentation.profile

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.domain.model.AuthException
import pk.fasaldoctor.app.domain.model.UserProfile
import pk.fasaldoctor.app.domain.repository.AuthRepository
import pk.fasaldoctor.app.presentation.auth.messageRes
import javax.inject.Inject

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val auth: AuthRepository,
) : ViewModel() {

    sealed interface Event {
        data class Message(@StringRes val text: Int) : Event
        data object SignedOut : Event
    }

    val user: StateFlow<UserProfile?> = auth.currentUser
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), auth.currentUserNow())

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _events = Channel<Event>(Channel.BUFFERED)
    val events: Flow<Event> = _events.receiveAsFlow()

    /** Quietly picks up a verification done in the email app (only for unverified email accounts). */
    fun refreshIfUnverified() {
        if (auth.currentUserNow()?.needsEmailVerification != true) return
        viewModelScope.launch { auth.reloadUser() }
    }

    fun resendVerification() = request {
        auth.sendEmailVerification().fold(
            onSuccess = { R.string.profile_verify_sent },
            onFailure = { it.messageRes() },
        )
    }

    fun checkVerified() = request {
        auth.reloadUser().fold(
            onSuccess = { if (it?.emailVerified == true) R.string.profile_verified else R.string.profile_verify_pending },
            onFailure = { it.messageRes() },
        )
    }

    fun signOut() {
        viewModelScope.launch {
            auth.signOut()
            _events.send(Event.SignedOut)
        }
    }

    private fun request(call: suspend () -> Int) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val message = call()
            _busy.value = false
            _events.send(Event.Message(message))
        }
    }

    private fun Throwable.messageRes(): Int =
        (this as? AuthException)?.error?.messageRes ?: R.string.auth_error_unknown
}
