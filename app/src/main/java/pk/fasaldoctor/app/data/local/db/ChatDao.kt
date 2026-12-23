package pk.fasaldoctor.app.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatDao {

    @Query("SELECT * FROM chat_messages WHERE ownerUid = :ownerUid ORDER BY createdAt, id")
    fun observe(ownerUid: String): Flow<List<ChatMessageEntity>>

    /** Newest first. */
    @Query("SELECT * FROM chat_messages WHERE ownerUid = :ownerUid ORDER BY createdAt DESC, id DESC LIMIT :limit")
    suspend fun latest(ownerUid: String, limit: Int): List<ChatMessageEntity>

    @Insert
    suspend fun insert(message: ChatMessageEntity): Long

    /** Keeps only the newest [keep] messages of [ownerUid]. */
    @Query(
        "DELETE FROM chat_messages WHERE ownerUid = :ownerUid AND id NOT IN " +
            "(SELECT id FROM chat_messages WHERE ownerUid = :ownerUid ORDER BY createdAt DESC, id DESC LIMIT :keep)"
    )
    suspend fun trim(ownerUid: String, keep: Int)

    @Transaction
    suspend fun insertAndTrim(message: ChatMessageEntity, keep: Int): Long {
        val id = insert(message)
        trim(message.ownerUid, keep)
        return id
    }

    @Query("DELETE FROM chat_messages WHERE ownerUid = :ownerUid")
    suspend fun clear(ownerUid: String)
}
