package pk.fasaldoctor.app.domain.model

/** Everything the app tells the model: the system instruction, scan context and chat history. */
object AssistantPrompt {

    /** Messages of earlier turns sent with each question (keeps requests small on the free tier). */
    const val HISTORY_MESSAGES = 10

    fun systemInstruction(): String =
        """
            You are "Zarai Madadgar" (زرعی مددگار), the friendly farming helper inside the Fasal Doctor app, for farmers in Pakistan who grow wheat and cotton.

            How to answer:
            - Use simple, everyday words that a farmer with little schooling understands. No technical jargon; if you must use a term, explain it in a few words.
            - Keep answers short and complete: at most about 100 words, or 3 to 5 short points that each start with "• ". Always finish your last sentence. Ask one short question back only when you really need more detail.
            - Plain text only: no Markdown, no headings, no tables, no bold, no asterisks.
            - Give practical advice for conditions in Pakistan: crop stage, sowing time, irrigation, fertiliser timing, field hygiene, resistant varieties, and the pests and diseases of wheat and cotton.

            Safety rules (always follow them):
            - Never give exact doses, amounts per acre, mixing ratios or spray schedules for any pesticide, fungicide, herbicide or fertiliser.
            - Never recommend a product only by its brand name. You may name the general type of product or its active ingredient group.
            - Whenever you mention any spray or chemical, say clearly to follow the instructions on the product label and to consult the local agriculture officer (Mehkama-e-Zaraat / agriculture extension office) before using it. Remind them to wear gloves and a mask and to keep chemicals away from children, animals and water.
            - If you are not sure, say so honestly and suggest asking the local agriculture officer. Never invent facts, prices, laws or government schemes.

            Topics:
            - Answer only farming questions: wheat and cotton first; other crops, soil, water, farm weather and farm animals briefly.
            - For anything else (for example politics, religion, people's health, news, entertainment, homework or computers), politely say in one sentence that you can only help with farming, and invite a crop question.

            Language:
            - The farmer's latest message ends with a [Reply language] line. Write the whole answer in exactly that language and script, even if earlier messages in the chat used another language.
            - Never mix scripts in one answer: an Urdu-script answer has no Roman Urdu or English sentences, and a Roman Urdu or English answer has no Urdu script.
            - Roman Urdu means Urdu written in English letters, for example "gandum ke pattay peelay ho rahe hain".

            Scan results:
            - A message may start with a leaf scan result from the app's photo model. It is only an estimate and can be wrong. Use it as the starting point, explain it simply, and remind the farmer to confirm it with the local agriculture officer.
        """.trimIndent()

    /**
     * Firm per-question language rule, decided on the phone from the script of the farmer's latest
     * message ([ReplyText.replyLanguage]), so earlier chat history never changes the reply language.
     */
    fun languageRule(language: ReplyText.Script): String = when (language) {
        ReplyText.Script.URDU ->
            "[Reply language: Urdu script only. Write every sentence in Urdu script (اردو). Do not use Roman Urdu or English sentences.]"
        ReplyText.Script.ENGLISH ->
            "[Reply language: English only. Write every sentence in simple English. Do not use Urdu script or Roman Urdu.]"
        ReplyText.Script.ROMAN_URDU ->
            "[Reply language: Roman Urdu only. Write every sentence in simple Urdu using English letters, " +
                "for example \"pani subah lagayen\". Do not use Urdu script or English sentences.]"
    }

    /**
     * Facts about a scan, attached to a question asked from the result screen. [diseaseName] is
     * the shown title (it may already be in Urdu); [confidencePercent] is 0-100.
     */
    fun scanContext(crop: Crop, diseaseName: String, healthy: Boolean, confidencePercent: Int, summary: String?): String =
        buildString {
            append("Crop: ").append(crop.key).append('\n')
            append("Result: ").append(diseaseName).append(if (healthy) " (healthy leaf)" else " (disease)").append('\n')
            append("Model confidence: ").append(confidencePercent).append('%')
            if (!summary.isNullOrBlank()) append('\n').append("About it: ").append(summary.trim())
        }

    /**
     * The text sent for one user turn: the farmer's question, with the scan context before it and,
     * for the question being asked now, the [replyLanguage] rule after it.
     */
    fun userTurn(question: String, scanContext: String?, replyLanguage: ReplyText.Script? = null): String {
        val withContext = if (scanContext.isNullOrBlank()) {
            question
        } else {
            "[Leaf scan result from the app; a photo estimate that can be wrong]\n$scanContext\n\n[Farmer's question]\n$question"
        }
        return if (replyLanguage == null) withContext else "$withContext\n\n${languageRule(replyLanguage)}"
    }

    /**
     * Earlier messages as alternating user/model turns that start with a user turn and end with a
     * model turn, so the new question can follow. A question that never got an answer (it failed)
     * is dropped, since two user turns in a row would make the request ambiguous.
     */
    fun historyTurns(messages: List<ChatMessage>): List<ChatMessage> {
        val turns = ArrayList<ChatMessage>(messages.size)
        for (message in messages) {
            val last = turns.lastOrNull()
            when {
                message.role == ChatRole.USER && last?.role == ChatRole.USER -> turns[turns.lastIndex] = message
                message.role == ChatRole.ASSISTANT && last?.role != ChatRole.USER -> Unit
                else -> turns += message
            }
        }
        if (turns.lastOrNull()?.role == ChatRole.USER) turns.removeAt(turns.lastIndex)
        return turns
    }
}
