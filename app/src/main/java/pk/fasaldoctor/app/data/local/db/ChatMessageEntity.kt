package pk.fasaldoctor.app.data.local.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import pk.fasaldoctor.app.domain.model.ChatMessage
import pk.fasaldoctor.app.domain.model.ChatRole

/** One assistant chat message (Phase 8). Local only: chats are never synced to Firestore. */
@Entity(
    tableName = "chat_messages",
    indices = [Index(value = ["ownerUid", "createdAt"])],
)
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ownerUid: String,
    /** [ChatRole] name. */
    val role: String,
    val text: String,
    /** Scan result the question was asked about, sent to the model with it. */
    val scanContext: String?,
    val createdAt: Long,
)

fun ChatMessageEntity.toDomain(): ChatMessage = ChatMessage(
    id = id,
    role = if (role == ChatRole.USER.name) ChatRole.USER else ChatRole.ASSISTANT,
    text = text,
    createdAt = createdAt,
    scanContext = scanContext,
)
