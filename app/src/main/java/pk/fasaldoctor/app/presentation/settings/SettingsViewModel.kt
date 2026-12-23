package pk.fasaldoctor.app.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pk.fasaldoctor.app.core.locale.LocaleManager
import pk.fasaldoctor.app.core.ui.applyAsNightMode
import pk.fasaldoctor.app.domain.model.AppLanguage
import pk.fasaldoctor.app.domain.model.District
import pk.fasaldoctor.app.domain.model.SpeechRate
import pk.fasaldoctor.app.domain.model.ThemeMode
import pk.fasaldoctor.app.domain.repository.DistrictRepository
import pk.fasaldoctor.app.domain.repository.SettingsRepository
import pk.fasaldoctor.app.domain.repository.UserDistrictRepository
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val localeManager: LocaleManager,
    private val districtRepository: DistrictRepository,
    private val userDistricts: UserDistrictRepository,
) : ViewModel() {

    /** The signed-in account's district for the outbreak map; null until chosen. */
    val district: StateFlow<District?> = userDistricts.districtCode
        .map { districtRepository.find(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setDistrict(district: District) {
        viewModelScope.launch { userDistricts.set(district.code) }
    }

    val themeMode: StateFlow<ThemeMode> = settingsRepository.settings
        .map { it.themeMode }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThemeMode.SYSTEM)

    val speechRate: StateFlow<SpeechRate> = settingsRepository.settings
        .map { it.speechRate }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SpeechRate.NORMAL)

    fun setSpeechRate(rate: SpeechRate) {
        viewModelScope.launch { settingsRepository.setSpeechRate(rate) }
    }

    /** Saves first, then applies; the ViewModel survives the recreate the theme change causes. */
    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            settingsRepository.setThemeMode(mode)
            mode.applyAsNightMode()
        }
    }

    fun setLanguage(language: AppLanguage) = localeManager.setLanguage(language)
}
