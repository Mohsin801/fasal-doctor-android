package pk.fasaldoctor.app.presentation.history

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pk.fasaldoctor.app.domain.model.AppLanguage
import pk.fasaldoctor.app.domain.model.Crop
import pk.fasaldoctor.app.domain.repository.ScanRepository
import pk.fasaldoctor.app.domain.usecase.GetScanAdviceUseCase
import pk.fasaldoctor.app.presentation.common.ScanListItem
import pk.fasaldoctor.app.presentation.common.toListItems
import javax.inject.Inject

sealed interface HistoryUiState {
    data object Loading : HistoryUiState
    data class Content(val items: List<ScanListItem>, val filter: Crop?) : HistoryUiState
}

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModel @Inject constructor(
    private val scanRepository: ScanRepository,
    private val getScanAdvice: GetScanAdviceUseCase,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    /** Crop filter (null = all); survives process death. */
    val filter: StateFlow<Crop?> = savedStateHandle.getStateFlow(KEY_FILTER, null)

    private val language = MutableStateFlow<AppLanguage?>(null)

    val state: StateFlow<HistoryUiState> = combine(filter, language.filterNotNull(), ::Pair)
        .flatMapLatest { (crop, lang) ->
            scanRepository.observe(crop).toListItems(getScanAdvice, lang)
                .map<List<ScanListItem>, HistoryUiState> { HistoryUiState.Content(it, crop) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUiState.Loading)

    private val _deleted = Channel<String>(Channel.BUFFERED)

    /** Ids of scans just deleted, for the Undo snackbar. */
    val deleted: Flow<String> = _deleted.receiveAsFlow()

    init {
        // Photos of scans deleted earlier whose undo window was cut short (e.g. the app closed).
        viewModelScope.launch { scanRepository.purgeDeletedPhotos() }
    }

    fun setLanguage(language: AppLanguage) {
        this.language.value = language
    }

    fun setFilter(crop: Crop?) {
        savedStateHandle[KEY_FILTER] = crop
    }

    fun delete(scanId: String) {
        viewModelScope.launch {
            scanRepository.delete(scanId)
            _deleted.send(scanId)
        }
    }

    fun undoDelete(scanId: String) {
        viewModelScope.launch { scanRepository.restore(scanId) }
    }

    /** The undo window is over: remove the photos of deleted scans for good. */
    fun commitDeletes() {
        viewModelScope.launch { scanRepository.purgeDeletedPhotos() }
    }

    private companion object {
        const val KEY_FILTER = "crop_filter"
    }
}
