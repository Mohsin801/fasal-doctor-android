package pk.fasaldoctor.app.presentation.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pk.fasaldoctor.app.domain.model.District
import pk.fasaldoctor.app.domain.repository.UserDistrictRepository
import pk.fasaldoctor.app.domain.model.AppLanguage
import pk.fasaldoctor.app.domain.repository.ScanRepository
import pk.fasaldoctor.app.domain.usecase.GetScanAdviceUseCase
import pk.fasaldoctor.app.presentation.common.ScanListItem
import pk.fasaldoctor.app.presentation.common.toListItems
import javax.inject.Inject

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel @Inject constructor(
    scanRepository: ScanRepository,
    getScanAdvice: GetScanAdviceUseCase,
    private val userDistricts: UserDistrictRepository,
) : ViewModel() {

    /** An account with no district is asked once (location or list) when Home opens. */
    val askForDistrict: StateFlow<Boolean> = userDistricts.shouldAsk
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun districtAsked() {
        viewModelScope.launch { userDistricts.markAsked() }
    }

    fun setDistrict(district: District) {
        viewModelScope.launch { userDistricts.set(district.code) }
    }

    private val language = MutableStateFlow<AppLanguage?>(null)

    /** The latest scans for the carousel; null until the first load. */
    val recent: StateFlow<List<ScanListItem>?> = language.filterNotNull()
        .flatMapLatest { scanRepository.observe(limit = RECENT_COUNT).toListItems(getScanAdvice, it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setLanguage(language: AppLanguage) {
        this.language.value = language
    }

    private companion object {
        const val RECENT_COUNT = 10
    }
}
