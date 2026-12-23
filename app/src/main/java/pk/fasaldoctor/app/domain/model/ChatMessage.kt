package pk.fasaldoctor.app.domain.model

enum class ChatRole { USER, ASSISTANT }

/**
 * One message of the assistant chat, stored on the phone only (Room, never Firestore).
 * [scanContext] is the scan result a question was asked about ("Ask about this result"); it is sent
 * to the model with the question but not shown in the bubble.
 */
data class ChatMessage(
    val id: Long,
    val role: ChatRole,
    val text: String,
    val createdAt: Long,
    val scanContext: String? = null,
)

/** Why the assistant could not answer. Each one has its own friendly message. */
enum class AssistantError {
    /** No internet connection on the phone. */
    OFFLINE,

    /** The request failed on the way (timeout, connection dropped). */
    NETWORK,

    /** The free Gemini quota is used up for now (HTTP 429). */
    QUOTA,

    /** The model is overloaded (HTTP 503). */
    BUSY,

    /** The app's own daily cap ([DailyChatLimit]) is reached. */
    DAILY_LIMIT,

    /** Safety filters blocked the question or the answer. */
    BLOCKED,

    /** AI Logic is not set up or not allowed (API, App Check, region). */
    UNAVAILABLE,
    UNKNOWN,
}

class AssistantException(val error: AssistantError, cause: Throwable? = null) :
    Exception("Assistant error: $error", cause)
