package pk.fasaldoctor.app.presentation.onboarding

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import pk.fasaldoctor.app.core.locale.LocaleManager
import pk.fasaldoctor.app.domain.model.AppLanguage
import pk.fasaldoctor.app.domain.repository.SettingsRepository
import javax.inject.Inject

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val localeManager: LocaleManager,
) : ViewModel() {

    /** Recreates the activity in the new language; the pager keeps its page. */
    fun selectLanguage(language: AppLanguage) = localeManager.setLanguage(language)

    /** Saves the flag before navigating, so onboarding never shows again. */
    suspend fun completeOnboarding() = settingsRepository.setOnboardingDone(true)
}
