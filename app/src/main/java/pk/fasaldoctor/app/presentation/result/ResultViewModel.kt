package pk.fasaldoctor.app.presentation.result

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import pk.fasaldoctor.app.data.voice.VoiceClips
import pk.fasaldoctor.app.data.voice.VoicePlayer
import pk.fasaldoctor.app.domain.model.AppLanguage
import pk.fasaldoctor.app.domain.model.District
import pk.fasaldoctor.app.domain.model.OutbreakLabels
import pk.fasaldoctor.app.domain.model.Scan
import pk.fasaldoctor.app.domain.model.ScanAdvice
import pk.fasaldoctor.app.domain.repository.ScanRepository
import pk.fasaldoctor.app.domain.repository.SettingsRepository
import pk.fasaldoctor.app.domain.repository.UserDistrictRepository
import pk.fasaldoctor.app.domain.usecase.AssignScanDistrictUseCase
import pk.fasaldoctor.app.domain.usecase.GetScanAdviceUseCase
import javax.inject.Inject

sealed interface ResultUiState {
    data object Loading : ResultUiState
    data object NotFound : ResultUiState
    data class Content(val scan: Scan, val advice: ScanAdvice) : ResultUiState
}

/** One-off voice messages for the result screen. */
sealed interface VoiceEvent {
    /** Urdu voice missing: a recorded clip is playing (or nothing could play); offer the install. */
    data class UrduVoiceMissing(val playingRecording: Boolean) : VoiceEvent
    data object Unavailable : VoiceEvent
}

@HiltViewModel
class ResultViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val scanRepository: ScanRepository,
    private val getScanAdvice: GetScanAdviceUseCase,
    private val settingsRepository: SettingsRepository,
    private val voicePlayer: VoicePlayer,
    private val assignScanDistrict: AssignScanDistrictUseCase,
    userDistricts: UserDistrictRepository,
) : ViewModel() {

    private val scanId: String = ResultFragmentArgs.fromSavedStateHandle(savedStateHandle).scanId

    private val _state = MutableStateFlow<ResultUiState>(ResultUiState.Loading)
    val state: StateFlow<ResultUiState> = _state.asStateFlow()

    val voiceState: StateFlow<VoicePlayer.State> = voicePlayer.state

    /**
     * "Add to the outbreak map" card: a disease result with no district, while the user has not
     * chosen a district yet (once chosen, new scans get it automatically).
     */
    val showMapPrompt: StateFlow<Boolean> = combine(_state, userDistricts.districtCode) { state, myDistrict ->
        state is ResultUiState.Content &&
            OutbreakLabels.isReported(state.scan.labelKey) &&
            state.scan.districtCode == null &&
            myDistrict == null
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val _voiceEvents = Channel<VoiceEvent>(Channel.BUFFERED)
    val voiceEvents: Flow<VoiceEvent> = _voiceEvents.receiveAsFlow()

    private var loadedLanguage: AppLanguage? = null

    /** Loads the scan and its text in [language]; reloads only when the language changes. */
    fun load(language: AppLanguage) {
        if (language == loadedLanguage) return
        loadedLanguage = language
        viewModelScope.launch {
            val scan = scanRepository.get(scanId)
            _state.value = if (scan == null) ResultUiState.NotFound else ResultUiState.Content(scan, getScanAdvice(scan, language))
        }
    }

    /** Saves [district] as the user's district and adds this scan to the outbreak map. */
    fun assignDistrict(district: District) {
        val content = _state.value as? ResultUiState.Content ?: return
        viewModelScope.launch {
            assignScanDistrict(content.scan.id, district.code)
            _state.value = content.copy(scan = content.scan.copy(districtCode = district.code))
        }
    }

    /** Listen / Stop. [parts] is the text to read ([SpeechScript]), in [language]. */
    fun toggleVoice(parts: List<String>, language: AppLanguage) {
        if (voicePlayer.state.value != VoicePlayer.State.Idle) {
            voicePlayer.stop()
            return
        }
        val content = _state.value as? ResultUiState.Content ?: return
        val clip = VoiceClips.urduClipFor(content.advice, content.scan.labelKey)
        viewModelScope.launch {
            val rate = settingsRepository.settings.first().speechRate.factor
            val event = when (val outcome = voicePlayer.play(parts, language, clip, rate)) {
                is VoicePlayer.Outcome.Started ->
                    if (outcome.voiceDataMissing || outcome.source == VoicePlayer.Source.CLIP) {
                        VoiceEvent.UrduVoiceMissing(playingRecording = true)
                    } else {
                        null
                    }
                is VoicePlayer.Outcome.Unavailable ->
                    if (outcome.voiceDataMissing || language == AppLanguage.URDU) {
                        VoiceEvent.UrduVoiceMissing(playingRecording = false)
                    } else {
                        VoiceEvent.Unavailable
                    }
            }
            event?.let { _voiceEvents.send(it) }
        }
    }

    fun stopVoice() = voicePlayer.stop()

    fun openVoiceInstall(): Boolean = voicePlayer.openVoiceInstall()

    override fun onCleared() {
        voicePlayer.release()
    }
}
