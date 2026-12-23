package pk.fasaldoctor.app.domain.usecase

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import pk.fasaldoctor.app.domain.model.AppLanguage
import pk.fasaldoctor.app.domain.model.AssistantError
import pk.fasaldoctor.app.domain.model.AssistantException
import pk.fasaldoctor.app.domain.model.AssistantPrompt
import pk.fasaldoctor.app.domain.model.ChatRole
import pk.fasaldoctor.app.domain.model.ReplyText
import pk.fasaldoctor.app.domain.repository.AssistantService
import pk.fasaldoctor.app.domain.repository.ChatQuotaRepository
import pk.fasaldoctor.app.domain.repository.ChatRepository
import javax.inject.Inject

/**
 * Asks the assistant one question and saves both sides of the exchange:
 * 1. counts it against the daily cap (fails with [AssistantError.DAILY_LIMIT] when used up);
 * 2. saves the question (unless it is a retry of the last unanswered one);
 *    the answer must be in the script of that question ([ReplyText.replyLanguage]; [language],
 *    the app language, only when the question has no letters);
 * 3. streams the answer (each emission is the answer so far, cleaned for display);
 * 4. saves the final answer.
 *
 * A question whose request never reached the model (network error) is not counted.
 */
class SendChatMessageUseCase @Inject constructor(
    private val chats: ChatRepository,
    private val assistant: AssistantService,
    private val quota: ChatQuotaRepository,
) {

    fun send(ownerUid: String, question: String, scanContext: String?, language: AppLanguage): Flow<String> = flow {
        if (!quota.tryConsume(ownerUid)) throw AssistantException(AssistantError.DAILY_LIMIT)
        chats.add(ownerUid, ChatRole.USER, question, scanContext)
        streamAnswer(ownerUid, language) { emit(it) }
    }

    /** Asks the last question again when it never got an answer. Does nothing otherwise. */
    fun retry(ownerUid: String, language: AppLanguage): Flow<String> = flow {
        val last = chats.recent(ownerUid, 1).lastOrNull()
        if (last?.role != ChatRole.USER) return@flow
        if (!quota.tryConsume(ownerUid)) throw AssistantException(AssistantError.DAILY_LIMIT)
        streamAnswer(ownerUid, language) { emit(it) }
    }

    /** Answers the last saved message, which is the farmer's question. */
    private suspend fun streamAnswer(ownerUid: String, language: AppLanguage, emit: suspend (String) -> Unit) {
        val messages = chats.recent(ownerUid, AssistantPrompt.HISTORY_MESSAGES + 1)
        val question = messages.last()
        val history = AssistantPrompt.historyTurns(messages.dropLast(1))
        // The reply language follows only this question's script, never the earlier chat.
        val replyLanguage = ReplyText.replyLanguage(question.text, language)
        val prompt = AssistantPrompt.userTurn(question.text, question.scanContext, replyLanguage)

        var answer = ""
        try {
            assistant.reply(history, prompt).collect { soFar ->
                answer = ReplyText.clean(soFar)
                if (answer.isNotEmpty()) emit(answer)
            }
        } catch (e: AssistantException) {
            if (e.error == AssistantError.NETWORK || e.error == AssistantError.OFFLINE) quota.refund(ownerUid)
            throw e
        }
        if (answer.isBlank()) throw AssistantException(AssistantError.BLOCKED)
        chats.add(ownerUid, ChatRole.ASSISTANT, answer)
    }
}
