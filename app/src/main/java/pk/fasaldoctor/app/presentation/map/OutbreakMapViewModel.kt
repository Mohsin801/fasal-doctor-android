package pk.fasaldoctor.app.presentation.map

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pk.fasaldoctor.app.domain.model.District
import pk.fasaldoctor.app.domain.model.DistrictShape
import pk.fasaldoctor.app.domain.model.IsoWeek
import pk.fasaldoctor.app.domain.model.OutbreakCounts
import pk.fasaldoctor.app.domain.model.OutbreakPeriod
import pk.fasaldoctor.app.domain.repository.DistrictRepository
import pk.fasaldoctor.app.domain.repository.OutbreakRepository
import pk.fasaldoctor.app.domain.repository.UserDistrictRepository
import javax.inject.Inject

/** Which reports the map colours by. */
enum class MapFilter(val labels: Set<String>) {
    ALL(setOf("wheat_brown_rust", "wheat_yellow_rust", "cotton_leaf_curl", "cotton_bacterial_blight")),
    WHEAT(setOf("wheat_brown_rust", "wheat_yellow_rust")),
    COTTON(setOf("cotton_leaf_curl", "cotton_bacterial_blight")),
    BROWN_RUST(setOf("wheat_brown_rust")),
    YELLOW_RUST(setOf("wheat_yellow_rust")),
    LEAF_CURL(setOf("cotton_leaf_curl")),
    BACTERIAL_BLIGHT(setOf("cotton_bacterial_blight")),
}

sealed interface CountsState {
    data object Loading : CountsState
    data class Loaded(val counts: OutbreakCounts) : CountsState
    /** Offline, or the counters could not be read. */
    data object Failed : CountsState
}

@HiltViewModel
class OutbreakMapViewModel @Inject constructor(
    private val districtRepository: DistrictRepository,
    private val outbreakRepository: OutbreakRepository,
    private val userDistricts: UserDistrictRepository,
) : ViewModel() {

    private val _shapes = MutableStateFlow<List<DistrictShape>?>(null)
    val shapes: StateFlow<List<DistrictShape>?> = _shapes.asStateFlow()

    private val _filter = MutableStateFlow(MapFilter.ALL)
    val filter: StateFlow<MapFilter> = _filter.asStateFlow()

    private val _period = MutableStateFlow(OutbreakPeriod.LAST_30_DAYS)
    val period: StateFlow<OutbreakPeriod> = _period.asStateFlow()

    private val _counts = MutableStateFlow<CountsState>(CountsState.Loading)
    val counts: StateFlow<CountsState> = _counts.asStateFlow()

    val myDistrict: StateFlow<District?> = userDistricts.districtCode
        .map { districtRepository.find(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private var loadJob: Job? = null

    init {
        viewModelScope.launch { _shapes.value = districtRepository.shapes() }
        load()
    }

    fun setFilter(filter: MapFilter) {
        _filter.value = filter
    }

    fun setPeriod(period: OutbreakPeriod) {
        if (_period.value == period) return
        _period.value = period
        load()
    }

    fun refresh() = load()

    fun setMyDistrict(district: District) {
        viewModelScope.launch { userDistricts.set(district.code) }
    }

    suspend fun district(code: String): District? = districtRepository.find(code)

    private fun load() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _counts.value = CountsState.Loading
            _counts.value = try {
                val weeks = IsoWeek.lastDays(_period.value.days, System.currentTimeMillis())
                CountsState.Loaded(outbreakRepository.counts(weeks))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not load outbreak counts", e)
                CountsState.Failed
            }
        }
    }

    private companion object {
        const val TAG = "FasalOutbreak"
    }
}
