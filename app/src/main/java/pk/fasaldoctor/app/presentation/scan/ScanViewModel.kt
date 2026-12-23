package pk.fasaldoctor.app.presentation.scan

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import pk.fasaldoctor.app.domain.model.Crop
import pk.fasaldoctor.app.domain.model.RejectReason
import pk.fasaldoctor.app.domain.usecase.ClassifyLeafUseCase
import javax.inject.Inject

/** One-off things the scan screen must do once (navigate, show the retake sheet, show an error). */
sealed interface ScanEvent {
    data class ShowResult(val scanId: String) : ScanEvent
    data class AskRetake(val reason: RejectReason, val crop: Crop) : ScanEvent
    data object ImageError : ScanEvent
}

@HiltViewModel
class ScanViewModel @Inject constructor(
    private val classifyLeaf: ClassifyLeafUseCase,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    /** The chosen crop survives rotation, tab switches and process death. */
    val crop: StateFlow<Crop> = savedStateHandle.getStateFlow(KEY_CROP, Crop.DEFAULT)

    private val _isAnalyzing = MutableStateFlow(false)
    val isAnalyzing: StateFlow<Boolean> = _isAnalyzing.asStateFlow()

    private val _events = Channel<ScanEvent>(Channel.BUFFERED)
    val events: Flow<ScanEvent> = _events.receiveAsFlow()

    /** The camera permission is asked for automatically only once; after that, by button. */
    var permissionRequested: Boolean
        get() = savedStateHandle[KEY_PERMISSION_REQUESTED] ?: false
        set(value) {
            savedStateHandle[KEY_PERMISSION_REQUESTED] = value
        }

    fun selectCrop(crop: Crop) {
        savedStateHandle[KEY_CROP] = crop
    }

    /** [imageUri]: a camera capture (file://) or a Photo Picker result (content://). */
    fun analyze(imageUri: String) {
        if (_isAnalyzing.value) return
        _isAnalyzing.value = true
        val crop = crop.value
        viewModelScope.launch {
            val event = try {
                when (val result = classifyLeaf(imageUri, crop)) {
                    is ClassifyLeafUseCase.Result.Success -> ScanEvent.ShowResult(result.scanId)
                    is ClassifyLeafUseCase.Result.Retake -> ScanEvent.AskRetake(result.reason, crop)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not analyse $imageUri", e)
                ScanEvent.ImageError
            } finally {
                _isAnalyzing.value = false
            }
            _events.send(event)
        }
    }

    private companion object {
        const val TAG = "ScanViewModel"
        const val KEY_CROP = "crop"
        const val KEY_PERMISSION_REQUESTED = "permission_requested"
    }
}
