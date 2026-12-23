package pk.fasaldoctor.app.data.sync

import android.content.Context
import androidx.core.content.edit
import com.google.firebase.Timestamp
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Per account: the server time of the newest scan document already downloaded. None on a fresh
 * install, so the first sync downloads the whole history once; later syncs read only new changes.
 *
 * The file is left out of backups (backup_rules / data_extraction_rules): if Room were restored
 * without it, the worst case is one full download, never a missed scan.
 */
@Singleton
class SyncCursorStore @Inject constructor(@ApplicationContext context: Context) {

    private val prefs = context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    fun get(uid: String): Timestamp? {
        val seconds = prefs.getLong(secondsKey(uid), -1L)
        if (seconds < 0) return null
        return Timestamp(seconds, prefs.getInt(nanosKey(uid), 0))
    }

    fun set(uid: String, value: Timestamp) = prefs.edit {
        putLong(secondsKey(uid), value.seconds)
        putInt(nanosKey(uid), value.nanoseconds)
    }

    private fun secondsKey(uid: String) = "pulled_s_$uid"
    private fun nanosKey(uid: String) = "pulled_ns_$uid"

    companion object {
        /** Must match the exclude entries in res/xml/backup_rules.xml and data_extraction_rules.xml. */
        const val FILE_NAME = "sync_cursor"
    }
}
