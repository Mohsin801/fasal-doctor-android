package pk.fasaldoctor.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import pk.fasaldoctor.app.domain.repository.AuthRepository
import pk.fasaldoctor.app.domain.repository.SettingsRepository
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    settingsRepository: SettingsRepository,
    authRepository: AuthRepository,
) : ViewModel() {

    /**
     * Start destination of the nav graph, or null while settings are loading (the splash screen
     * stays up until then): onboarding on first launch, then sign-in until there is a user
     * (guest included), then Home. Firebase keeps the user on the device, so this works offline.
     * It follows the current state, so an activity recreated later starts in the right place.
     */
    val startDestination: StateFlow<Int?> =
        combine(settingsRepository.settings, authRepository.currentUser) { settings, user ->
            when {
                !settings.onboardingDone -> R.id.onboarding_graph
                user == null -> R.id.auth_graph
                else -> R.id.homeFragment
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
}
