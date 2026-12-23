package pk.fasaldoctor.app.data.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import pk.fasaldoctor.app.data.local.db.ChatDao
import pk.fasaldoctor.app.data.local.db.ChatMessageEntity
import pk.fasaldoctor.app.data.local.db.toDomain
import pk.fasaldoctor.app.domain.model.ChatMessage
import pk.fasaldoctor.app.domain.model.ChatRole
import pk.fasaldoctor.app.domain.repository.ChatRepository
import javax.inject.Inject
import javax.inject.Singleton

/** [ChatRepository] in Room. Keeps the newest [MAX_MESSAGES] messages per account. */
@Singleton
class RoomChatRepository @Inject constructor(
    private val dao: ChatDao,
) : ChatRepository {

    override fun observe(ownerUid: String): Flow<List<ChatMessage>> =
        dao.observe(ownerUid).map { rows -> rows.map { it.toDomain() } }

    override suspend fun recent(ownerUid: String, limit: Int): List<ChatMessage> =
        dao.latest(ownerUid, limit).asReversed().map { it.toDomain() }

    override suspend fun add(ownerUid: String, role: ChatRole, text: String, scanContext: String?): ChatMessage {
        val entity = ChatMessageEntity(
            ownerUid = ownerUid,
            role = role.name,
            text = text,
            scanContext = scanContext,
            createdAt = System.currentTimeMillis(),
        )
        val id = dao.insertAndTrim(entity, MAX_MESSAGES)
        return entity.copy(id = id).toDomain()
    }

    override suspend fun clear(ownerUid: String) = dao.clear(ownerUid)

    private companion object {
        const val MAX_MESSAGES = 200
    }
}
