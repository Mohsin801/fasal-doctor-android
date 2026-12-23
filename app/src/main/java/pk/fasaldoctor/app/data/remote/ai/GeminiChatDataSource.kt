package pk.fasaldoctor.app.data.remote.ai

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerateContentResponse
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.ResponseStoppedException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import pk.fasaldoctor.app.domain.model.AssistantException
import pk.fasaldoctor.app.domain.model.AssistantPrompt
import pk.fasaldoctor.app.domain.model.ChatMessage
import pk.fasaldoctor.app.domain.model.ChatRole
import pk.fasaldoctor.app.domain.model.ReplyText
import pk.fasaldoctor.app.domain.repository.AssistantService
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [AssistantService] through Firebase AI Logic with the **Gemini Developer API** backend
 * (`GenerativeBackend.googleAI()`: free tier, works on the Spark plan). Never Vertex AI / Agent
 * Platform, which needs Blaze. Requests carry an App Check token (enforced for AI Logic).
 *
 * Each question starts a fresh chat from the history saved in Room, so nothing is kept in memory
 * between questions and the app never depends on the SDK's own chat state.
 */
@Singleton
class GeminiChatDataSource @Inject constructor() : AssistantService {

    /** Created on first use (Firebase must be initialised first). */
    private val model: GenerativeModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = AssistantModelConfig.MODEL_NAME,
            generationConfig = generationConfig {
                maxOutputTokens = AssistantModelConfig.MAX_OUTPUT_TOKENS
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            },
            systemInstruction = content { text(AssistantPrompt.systemInstruction()) },
        )
    }

    override fun reply(history: List<ChatMessage>, message: String): Flow<String> = flow {
        val chat = model.startChat(
            history = history.map { turn ->
                if (turn.role == ChatRole.USER) {
                    content(role = "user") { text(AssistantPrompt.userTurn(turn.text, turn.scanContext)) }
                } else {
                    content(role = "model") { text(turn.text) }
                }
            },
        )
        val answer = StringBuilder()
        var last: GenerateContentResponse? = null
        try {
            chat.sendMessageStream(message).collect { chunk ->
                last = chunk
                val text = chunk.text
                if (!text.isNullOrEmpty()) {
                    answer.append(text)
                    emit(answer.toString())
                }
            }
            logUsage("STOP", last)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ResponseStoppedException) {
            // The SDK throws for every finish reason except STOP, e.g. MAX_TOKENS (output limit).
            val reason = e.response.candidates.firstOrNull()?.finishReason
            logUsage(reason.toString(), e.response)
            if (answer.isEmpty()) throw AssistantException(AssistantErrorMapper.map(e), e)
            // Keep what arrived, but end it at a whole sentence or word, never mid-word.
            emit(ReplyText.endCleanly(answer.toString()))
        } catch (e: AssistantException) {
            throw e
        } catch (e: Exception) {
            val error = AssistantErrorMapper.map(e)
            Log.w(TAG, "Assistant request failed ($error)", e)
            throw AssistantException(error, e)
        }
    }

    private fun logUsage(finish: String, response: GenerateContentResponse?) {
        val usage = response?.usageMetadata
        Log.i(TAG, "finish=$finish thoughtsTokens=${usage?.thoughtsTokenCount} answerTokens=${usage?.candidatesTokenCount}")
    }

    private companion object {
        const val TAG = "FasalAssistant"
    }
}

/** The Gemini model behind the assistant. Change it here only. */
object AssistantModelConfig {

    /**
     * Stable Flash-Lite model with a free tier on the Gemini Developer API (checked 2026-11-29 on
     * firebase.google.com/docs/ai-logic/models). Flash-Lite is the fastest and cheapest Flash model,
     * which suits short farming answers and keeps more of the free daily quota.
     */
    const val MODEL_NAME = "gemini-3.5-flash-lite"

    /**
     * Upper limit only (tokens are counted as used, not reserved). It includes the model's (low)
     * thinking, and Urdu script takes several tokens per word, so 1024 cut answers off mid-sentence.
     * Answer length is kept short by the system instruction (~100 words), not by this limit.
     */
    const val MAX_OUTPUT_TOKENS = 4096
}
