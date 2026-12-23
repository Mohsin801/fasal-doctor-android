package pk.fasaldoctor.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantPromptTest {

    private fun user(id: Long, text: String = "q$id") = ChatMessage(id, ChatRole.USER, text, id)
    private fun bot(id: Long, text: String = "a$id") = ChatMessage(id, ChatRole.ASSISTANT, text, id)

    @Test
    fun systemInstruction_hasSafetyLanguageAndTopicRules() {
        val text = AssistantPrompt.systemInstruction()
        assertTrue(text.contains("Never give exact doses"))
        assertTrue(text.contains("brand name"))
        assertTrue(text.contains("product label"))
        assertTrue(text.contains("local agriculture officer"))
        assertTrue(text.contains("[Reply language]"))
        assertTrue(text.contains("Never mix scripts"))
        assertTrue(text.contains("only help with farming"))
        assertTrue(text.contains("Always finish your last sentence"))
    }

    @Test
    fun userTurn_endsWithTheLanguageRule() {
        val turn = AssistantPrompt.userTurn("پانی کب لگائیں؟", "Crop: wheat", ReplyText.Script.URDU)
        assertTrue(turn.contains("Crop: wheat"))
        assertTrue(turn.endsWith(AssistantPrompt.languageRule(ReplyText.Script.URDU)))
        assertTrue(AssistantPrompt.languageRule(ReplyText.Script.URDU).contains("Urdu script only"))
        assertTrue(AssistantPrompt.languageRule(ReplyText.Script.ENGLISH).contains("English only"))
        assertTrue(AssistantPrompt.languageRule(ReplyText.Script.ROMAN_URDU).contains("Roman Urdu only"))
    }

    @Test
    fun userTurn_putsScanContextBeforeTheQuestion() {
        assertEquals("What now?", AssistantPrompt.userTurn("What now?", null))
        val withScan = AssistantPrompt.userTurn("What now?", "Crop: wheat")
        assertTrue(withScan.startsWith("[Leaf scan result"))
        assertTrue(withScan.contains("Crop: wheat"))
        assertTrue(withScan.endsWith("[Farmer's question]\nWhat now?"))
    }

    @Test
    fun scanContext_listsTheFacts() {
        val text = AssistantPrompt.scanContext(Crop.WHEAT, "Brown rust", healthy = false, confidencePercent = 87, summary = " A fungus. ")
        assertEquals("Crop: wheat\nResult: Brown rust (disease)\nModel confidence: 87%\nAbout it: A fungus.", text)
    }

    @Test
    fun historyTurns_keepsAlternatingPairs() {
        val messages = listOf(user(1), bot(2), user(3), bot(4))
        assertEquals(messages, AssistantPrompt.historyTurns(messages))
    }

    @Test
    fun historyTurns_dropsUnansweredQuestions() {
        // 3 failed (no answer), then 5 was asked and answered.
        val messages = listOf(user(1), bot(2), user(3), user(5), bot(6), user(7))
        assertEquals(listOf(user(1), bot(2), user(5), bot(6)), AssistantPrompt.historyTurns(messages))
    }

    @Test
    fun historyTurns_startsWithAUserTurn() {
        // The history window can cut a pair in half.
        val messages = listOf(bot(2), user(3), bot(4))
        assertEquals(listOf(user(3), bot(4)), AssistantPrompt.historyTurns(messages))
        assertEquals(emptyList<ChatMessage>(), AssistantPrompt.historyTurns(emptyList()))
    }
}
