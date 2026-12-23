package pk.fasaldoctor.app.domain.usecase

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import pk.fasaldoctor.app.domain.model.AppLanguage
import pk.fasaldoctor.app.domain.model.AssistantError
import pk.fasaldoctor.app.domain.model.AssistantException
import pk.fasaldoctor.app.domain.model.AssistantPrompt
import pk.fasaldoctor.app.domain.model.ChatMessage
import pk.fasaldoctor.app.domain.model.ChatRole
import pk.fasaldoctor.app.domain.model.DailyChatLimit
import pk.fasaldoctor.app.domain.model.ReplyText
import pk.fasaldoctor.app.domain.repository.AssistantService
import pk.fasaldoctor.app.domain.repository.ChatQuotaRepository
import pk.fasaldoctor.app.domain.repository.ChatRepository

class SendChatMessageUseCaseTest {

    private class FakeChats : ChatRepository {
        val messages = MutableStateFlow<List<ChatMessage>>(emptyList())
        private var nextId = 1L
        override fun observe(ownerUid: String) = messages
        override suspend fun recent(ownerUid: String, limit: Int) = messages.value.takeLast(limit)
        override suspend fun add(ownerUid: String, role: ChatRole, text: String, scanContext: String?): ChatMessage {
            val message = ChatMessage(nextId++, role, text, nextId, scanContext)
            messages.value += message
            return message
        }
        override suspend fun clear(ownerUid: String) {
            messages.value = emptyList()
        }
    }

    private class FakeQuota(var used: Int = 0) : ChatQuotaRepository {
        override fun remaining(ownerUid: String): Flow<Int> = MutableStateFlow(used).map { DailyChatLimit.remaining(it) }
        override suspend fun tryConsume(ownerUid: String): Boolean {
            if (DailyChatLimit.remaining(used) == 0) return false
            used++
            return true
        }
        override suspend fun refund(ownerUid: String) {
            used--
        }
    }

    private class FakeAssistant(var chunks: List<String> = listOf("**Hello**", "**Hello** farmer"), var error: AssistantError? = null) :
        AssistantService {
        var lastHistory: List<ChatMessage> = emptyList()
        var lastMessage = ""
        override fun reply(history: List<ChatMessage>, message: String) = flow {
            lastHistory = history
            lastMessage = message
            error?.let { throw AssistantException(it) }
            chunks.forEach { emit(it) }
        }
    }

    private val chats = FakeChats()
    private val quota = FakeQuota()
    private val assistant = FakeAssistant()
    private val useCase = SendChatMessageUseCase(chats, assistant, quota)

    @Test
    fun send_streamsCleanAnswerAndSavesBothSides() = runTest {
        val emitted = useCase.send("uid", "Hi", scanContext = "Crop: wheat", language = AppLanguage.URDU).toList()

        assertEquals(listOf("Hello", "Hello farmer"), emitted)
        assertEquals(listOf(ChatRole.USER, ChatRole.ASSISTANT), chats.messages.value.map { it.role })
        assertEquals("Hello farmer", chats.messages.value.last().text)
        assertEquals("Crop: wheat", chats.messages.value.first().scanContext)
        assertTrue(assistant.lastMessage.contains("Crop: wheat") && assistant.lastMessage.contains("Hi"))
        assertEquals(1, quota.used)
    }

    @Test
    fun send_passesEarlierTurnsAsHistory() = runTest {
        useCase.send("uid", "First", null, AppLanguage.ENGLISH).toList()
        useCase.send("uid", "Second", null, AppLanguage.ENGLISH).toList()
        assertEquals(listOf("First", "Hello farmer"), assistant.lastHistory.map { it.text })
        assertTrue(assistant.lastMessage.startsWith("Second"))
    }

    @Test
    fun replyLanguage_followsOnlyTheLatestQuestion() = runTest {
        useCase.send("uid", "gandum ke pattay peelay ho rahe hain", null, AppLanguage.ENGLISH).toList()
        assertTrue(assistant.lastMessage.endsWith(AssistantPrompt.languageRule(ReplyText.Script.ROMAN_URDU)))

        // After Roman Urdu turns, an Urdu-script question still asks for Urdu script only.
        useCase.send("uid", "گندم کو پانی کب لگائیں؟", null, AppLanguage.ENGLISH).toList()
        assertTrue(assistant.lastMessage.endsWith(AssistantPrompt.languageRule(ReplyText.Script.URDU)))
        // Earlier turns carry no language rule.
        assertTrue(assistant.lastHistory.none { it.text.contains("[Reply language") })

        useCase.send("uid", "How do I water wheat?", null, AppLanguage.URDU).toList()
        assertTrue(assistant.lastMessage.endsWith(AssistantPrompt.languageRule(ReplyText.Script.ENGLISH)))

        // No letters at all: the app language decides.
        useCase.send("uid", "👍", null, AppLanguage.URDU).toList()
        assertTrue(assistant.lastMessage.endsWith(AssistantPrompt.languageRule(ReplyText.Script.URDU)))
    }

    @Test
    fun send_failsAtTheDailyLimitWithoutSaving() = runTest {
        quota.used = DailyChatLimit.PER_DAY
        try {
            useCase.send("uid", "Hi", null, AppLanguage.URDU).toList()
            fail("expected the daily limit")
        } catch (e: AssistantException) {
            assertEquals(AssistantError.DAILY_LIMIT, e.error)
        }
        assertTrue(chats.messages.value.isEmpty())
    }

    @Test
    fun networkFailure_isRefundedAndCanBeRetried() = runTest {
        assistant.error = AssistantError.NETWORK
        try {
            useCase.send("uid", "Hi", null, AppLanguage.URDU).toList()
            fail("expected a network error")
        } catch (e: AssistantException) {
            assertEquals(AssistantError.NETWORK, e.error)
        }
        assertEquals(0, quota.used)
        assertEquals(listOf(ChatRole.USER), chats.messages.value.map { it.role })

        assistant.error = null
        useCase.retry("uid", AppLanguage.URDU).toList()
        assertEquals(listOf(ChatRole.USER, ChatRole.ASSISTANT), chats.messages.value.map { it.role })
        assertTrue(assistant.lastMessage.startsWith("Hi"))
        assertEquals(1, quota.used)
    }

    @Test
    fun quotaFailure_isStillCounted() = runTest {
        assistant.error = AssistantError.QUOTA
        runCatching { useCase.send("uid", "Hi", null, AppLanguage.URDU).toList() }
        assertEquals(1, quota.used)
    }

    @Test
    fun retry_doesNothingWhenTheLastQuestionWasAnswered() = runTest {
        useCase.send("uid", "Hi", null, AppLanguage.URDU).toList()
        assertEquals(emptyList<String>(), useCase.retry("uid", AppLanguage.URDU).toList())
        assertEquals(1, quota.used)
    }

    @Test
    fun emptyAnswer_isTreatedAsBlocked() = runTest {
        assistant.chunks = listOf("   ")
        try {
            useCase.send("uid", "Hi", null, AppLanguage.URDU).toList()
            fail("expected blocked")
        } catch (e: AssistantException) {
            assertEquals(AssistantError.BLOCKED, e.error)
        }
    }
}
