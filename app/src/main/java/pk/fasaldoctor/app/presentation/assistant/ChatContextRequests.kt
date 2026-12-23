package pk.fasaldoctor.app.presentation.assistant

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * "Ask about this result": the result screen leaves the scan id here and switches to the
 * Assistant tab through the bottom bar (so every tab keeps its own back stack via setupWithNavController).
 * A nav argument would be dropped when the tab's saved back stack is restored, so the
 * id is handed over in memory instead, and [AssistantViewModel] takes it.
 */
@Singleton
class ChatContextRequests @Inject constructor() {

    private val _pendingScanId = MutableStateFlow<String?>(null)
    val pendingScanId: StateFlow<String?> = _pendingScanId.asStateFlow()

    fun request(scanId: String) {
        _pendingScanId.value = scanId
    }

    /** Returns the pending scan id (if any) and clears it. */
    fun take(): String? = _pendingScanId.getAndUpdate { null }
}
