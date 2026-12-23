package pk.fasaldoctor.app.presentation.assistant

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pk.fasaldoctor.app.core.network.ConnectivityObserver
import pk.fasaldoctor.app.data.voice.VoicePlayer
import pk.fasaldoctor.app.domain.model.AppLanguage
import pk.fasaldoctor.app.domain.model.AssistantError
import pk.fasaldoctor.app.domain.model.AssistantException
import pk.fasaldoctor.app.domain.model.AssistantPrompt
import pk.fasaldoctor.app.domain.model.ChatMessage
import pk.fasaldoctor.app.domain.model.ChatRole
import pk.fasaldoctor.app.domain.model.DailyChatLimit
import pk.fasaldoctor.app.domain.model.ReplyText
import pk.fasaldoctor.app.domain.model.Scan
import pk.fasaldoctor.app.domain.model.ScanAdvice
import pk.fasaldoctor.app.domain.model.WheatRustRule
import pk.fasaldoctor.app.domain.repository.AuthRepository
import pk.fasaldoctor.app.domain.repository.ChatQuotaRepository
import pk.fasaldoctor.app.domain.repository.ChatRepository
import pk.fasaldoctor.app.domain.repository.ScanRepository
import pk.fasaldoctor.app.domain.repository.SettingsRepository
import pk.fasaldoctor.app.domain.usecase.GetScanAdviceUseCase
import pk.fasaldoctor.app.domain.usecase.SendChatMessageUseCase
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt

/** One row of the chat list. */
sealed interface ChatItem {
    val key: String

    data class User(val id: Long, val text: String, val aboutScan: Boolean) : ChatItem {
        override val key get() = "u$id"
    }

    /** [streaming]: the answer is still arriving (it has no id yet). */
    data class Bot(
        val id: Long,
        val text: String,
        val streaming: Boolean,
        val canSpeak: Boolean,
        val speaking: Boolean,
    ) : ChatItem {
        override val key get() = if (streaming) STREAM_KEY else "b$id"
    }

    data object Typing : ChatItem {
        override val key get() = "typing"
    }

    data class Notice(val error: AssistantError, val canRetry: Boolean) : ChatItem {
        override val key get() = "notice"
    }

    companion object {
        const val STREAM_KEY = "stream"
    }
}

/** The scan a question will be asked about ("Ask about this result"). */
data class ScanContextUi(val scan: Scan, val advice: ScanAdvice)

data class AssistantUiState(
    val items: List<ChatItem> = emptyList(),
    val hasMessages: Boolean = false,
    val online: Boolean = true,
    /** A question is being answered. */
    val busy: Boolean = false,
    val remaining: Int = DailyChatLimit.PER_DAY,
    val scanContext: ScanContextUi? = null,
)

/** One-off messages (snackbars). */
sealed interface AssistantEvent {
    data class UrduVoiceMissing(val playingRecording: Boolean) : AssistantEvent
    data object VoiceUnavailable : AssistantEvent
}

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class AssistantViewModel @Inject constructor(
    auth: AuthRepository,
    connectivity: ConnectivityObserver,
    private val chats: ChatRepository,
    private val quota: ChatQuotaRepository,
    private val sendChatMessage: SendChatMessageUseCase,
    private val contextRequests: ChatContextRequests,
    private val scanRepository: ScanRepository,
    private val getScanAdvice: GetScanAdviceUseCase,
    private val settingsRepository: SettingsRepository,
    private val voicePlayer: VoicePlayer,
) : ViewModel() {

    /** State of the answer being asked for right now. */
    private sealed interface Reply {
        data object Idle : Reply
        data object Waiting : Reply

        /** [done]: fully received and being saved; shown until the saved copy appears. */
        data class Streaming(val text: String, val done: Boolean) : Reply
        data class Failed(val error: AssistantError, val canRetry: Boolean) : Reply
    }

    private val uid: StateFlow<String?> = auth.currentUser.map { it?.uid }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, auth.currentUserNow()?.uid)

    private val messages: Flow<List<ChatMessage>> =
        uid.flatMapLatest { uid -> if (uid == null) flowOf(emptyList()) else chats.observe(uid) }

    private val remaining: Flow<Int> =
        uid.flatMapLatest { uid -> if (uid == null) flowOf(0) else quota.remaining(uid) }

    private val online: StateFlow<Boolean> = connectivity.isOnline
        .stateIn(viewModelScope, SharingStarted.Eagerly, connectivity.isOnlineNow())

    private val reply = MutableStateFlow<Reply>(Reply.Idle)
    private val scanContext = MutableStateFlow<ScanContextUi?>(null)
    private val speakingId = MutableStateFlow<Long?>(null)

    private val items: Flow<List<ChatItem>> =
        combine(messages, reply, speakingId, voicePlayer.state) { messages, reply, speakingId, voice ->
            buildItems(messages, reply, speakingId.takeIf { voice != VoicePlayer.State.Idle })
        }

    val state: StateFlow<AssistantUiState> =
        combine(items, messages.map { it.isNotEmpty() }, online, remaining, scanContext) { items, hasMessages, online, remaining, context ->
            AssistantUiState(
                items = items,
                hasMessages = hasMessages,
                online = online,
                busy = reply.value.let { it == Reply.Waiting || it is Reply.Streaming && !it.done },
                remaining = remaining,
                scanContext = context,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AssistantUiState())

    private val _events = Channel<AssistantEvent>(Channel.BUFFERED)
    val events: Flow<AssistantEvent> = _events.receiveAsFlow()

    private var language: AppLanguage = AppLanguage.DEFAULT
    private var sendJob: Job? = null
    private var started = false

    /** Called by the screen with its language; picks up "Ask about this result" requests. */
    fun start(language: AppLanguage) {
        this.language = language
        if (started) return
        started = true
        viewModelScope.launch {
            contextRequests.pendingScanId.collect { id ->
                if (id != null) contextRequests.take()?.let { loadScanContext(it) }
            }
        }
    }

    private suspend fun loadScanContext(scanId: String) {
        val scan = scanRepository.get(scanId) ?: return
        scanContext.value = ScanContextUi(scan, getScanAdvice(scan, language))
        // A fresh question about a scan: the last error no longer applies.
        if (reply.value is Reply.Failed) reply.value = Reply.Idle
    }

    fun removeScanContext() {
        scanContext.value = null
    }

    /** Sends [text]; returns false when it cannot be sent now (empty, busy, offline or no account). */
    fun send(text: String): Boolean {
        val question = text.trim()
        val owner = uid.value
        if (question.isEmpty() || owner == null || state.value.busy) return false
        if (!online.value) {
            reply.value = Reply.Failed(AssistantError.OFFLINE, canRetry = false)
            return false
        }
        val context = scanContext.value?.let(::contextText)
        scanContext.value = null
        run(sendChatMessage.send(owner, question, context, language))
        return true
    }

    /** Asks the last unanswered question again. */
    fun retry() {
        val owner = uid.value ?: return
        if (state.value.busy) return
        if (!online.value) {
            reply.value = Reply.Failed(AssistantError.OFFLINE, canRetry = true)
            return
        }
        run(sendChatMessage.retry(owner, language))
    }

    private fun run(answer: Flow<String>) {
        sendJob?.cancel()
        sendJob = viewModelScope.launch {
            var last = ""
            try {
                answer
                    .onStart { reply.value = Reply.Waiting }
                    .collect { soFar ->
                        last = soFar
                        reply.value = Reply.Streaming(soFar, done = false)
                    }
                reply.value = if (last.isEmpty()) Reply.Idle else Reply.Streaming(last, done = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: AssistantException) {
                reply.value = Reply.Failed(e.error, canRetry = e.error.isRetryable())
            } catch (e: Exception) {
                reply.value = Reply.Failed(AssistantError.UNKNOWN, canRetry = true)
            }
        }
    }

    fun clearChat() {
        val owner = uid.value ?: return
        sendJob?.cancel()
        stopVoice()
        reply.value = Reply.Idle
        viewModelScope.launch { chats.clear(owner) }
    }

    fun dismissNotice() {
        if (reply.value is Reply.Failed) reply.value = Reply.Idle
    }

    // region Voice

    /** 🔊 on an answer: reads it aloud (Urdu or English voice by its script), or stops. */
    fun toggleSpeak(item: ChatItem.Bot) {
        if (speakingId.value == item.id && voicePlayer.state.value != VoicePlayer.State.Idle) {
            stopVoice()
            return
        }
        val voiceLanguage = when (ReplyText.script(item.text)) {
            ReplyText.Script.URDU -> AppLanguage.URDU
            ReplyText.Script.ENGLISH -> AppLanguage.ENGLISH
            ReplyText.Script.ROMAN_URDU -> return
        }
        val parts = item.text.lines().map { it.removePrefix("•").trim() }.filter { it.isNotEmpty() }
        viewModelScope.launch {
            speakingId.value = item.id
            val rate = settingsRepository.settings.first().speechRate.factor
            val event = when (val outcome = voicePlayer.play(parts, voiceLanguage, clip = null, rate = rate)) {
                is VoicePlayer.Outcome.Started -> null
                is VoicePlayer.Outcome.Unavailable ->
                    if (outcome.voiceDataMissing || voiceLanguage == AppLanguage.URDU) {
                        AssistantEvent.UrduVoiceMissing(playingRecording = false)
                    } else {
                        AssistantEvent.VoiceUnavailable
                    }
            }
            event?.let { _events.send(it) }
        }
    }

    fun stopVoice() {
        voicePlayer.stop()
        speakingId.value = null
    }

    fun openVoiceInstall(): Boolean = voicePlayer.openVoiceInstall()

    // endregion

    private fun buildItems(messages: List<ChatMessage>, reply: Reply, speakingId: Long?): List<ChatItem> = buildList {
        messages.mapTo(this) { message ->
            when (message.role) {
                ChatRole.USER -> ChatItem.User(message.id, message.text, aboutScan = message.scanContext != null)
                ChatRole.ASSISTANT -> ChatItem.Bot(
                    id = message.id,
                    text = message.text,
                    streaming = false,
                    canSpeak = ReplyText.script(message.text) != ReplyText.Script.ROMAN_URDU,
                    speaking = message.id == speakingId,
                )
            }
        }
        when (reply) {
            Reply.Idle -> Unit
            Reply.Waiting -> add(ChatItem.Typing)
            is Reply.Streaming ->
                // Once the saved answer is in the list, the streamed copy is no longer needed.
                if (!reply.done || messages.lastOrNull()?.role != ChatRole.ASSISTANT) {
                    add(ChatItem.Bot(-1, reply.text, streaming = true, canSpeak = false, speaking = false))
                }
            is Reply.Failed -> add(ChatItem.Notice(reply.error, reply.canRetry))
        }
    }

    private fun contextText(context: ScanContextUi): String {
        val info = context.advice.info
        val name = info?.name ?: context.scan.labelKey
        val title = context.advice.likelyRust?.let { "$name (likely $it)" } ?: name
        val confidence = if (context.scan.generalRust) {
            WheatRustRule.rustProbability(context.scan.topPredictions)
        } else {
            context.scan.confidence
        }
        return AssistantPrompt.scanContext(
            crop = context.scan.crop,
            diseaseName = title,
            healthy = context.advice.isHealthy,
            confidencePercent = (confidence * 100).roundToInt(),
            summary = info?.summary,
        )
    }

    private fun AssistantError.isRetryable(): Boolean = this != AssistantError.DAILY_LIMIT && this != AssistantError.BLOCKED

    override fun onCleared() {
        voicePlayer.release()
    }
}
