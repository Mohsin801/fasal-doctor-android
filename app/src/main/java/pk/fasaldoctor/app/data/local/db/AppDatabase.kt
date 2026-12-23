package pk.fasaldoctor.app.data.local.db

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * Schemas are exported to app/schemas (committed) so later versions can add tested migrations.
 * v2 (Phase 8): adds the `chat_messages` table (a new table only, so Room migrates it automatically).
 */
@Database(
    entities = [ScanEntity::class, ChatMessageEntity::class],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun scanDao(): ScanDao

    abstract fun chatDao(): ChatDao

    companion object {
        const val NAME = "fasal_doctor.db"
    }
}
