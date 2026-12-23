package pk.fasaldoctor.app.domain.repository

import kotlinx.coroutines.flow.Flow
import pk.fasaldoctor.app.domain.model.ChatMessage
import pk.fasaldoctor.app.domain.model.ChatRole

/** The chat history of each account, on the phone only (Room; never synced, to save Firestore quota). */
interface ChatRepository {

    /** All messages of [ownerUid], oldest first. */
    fun observe(ownerUid: String): Flow<List<ChatMessage>>

    /** The latest [limit] messages of [ownerUid], oldest first. */
    suspend fun recent(ownerUid: String, limit: Int): List<ChatMessage>

    suspend fun add(ownerUid: String, role: ChatRole, text: String, scanContext: String? = null): ChatMessage

    suspend fun clear(ownerUid: String)
}

/** The AI model behind the assistant (Firebase AI Logic, Gemini Developer API). */
interface AssistantService {

    /**
     * Streams the answer to [message], given the earlier [history] (alternating turns, ending with
     * a model turn). Each emission is the whole answer so far; an answer cut off by the output limit
     * ends at a complete sentence or word. Fails with [pk.fasaldoctor.app.domain.model.AssistantException].
     */
    fun reply(history: List<ChatMessage>, message: String): Flow<String>
}

/** Per-account daily question count ([pk.fasaldoctor.app.domain.model.DailyChatLimit]). */
interface ChatQuotaRepository {

    /** Questions [ownerUid] can still send today. */
    fun remaining(ownerUid: String): Flow<Int>

    /** Counts one question; false (and nothing counted) when today's limit is already reached. */
    suspend fun tryConsume(ownerUid: String): Boolean

    /** Gives back a question that never reached the model (e.g. the connection failed). */
    suspend fun refund(ownerUid: String)
}
