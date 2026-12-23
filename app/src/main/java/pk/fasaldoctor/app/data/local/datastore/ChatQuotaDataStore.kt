package pk.fasaldoctor.app.data.local.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import pk.fasaldoctor.app.domain.model.DailyChatLimit
import pk.fasaldoctor.app.domain.repository.ChatQuotaRepository
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [ChatQuotaRepository] in the settings DataStore, one pair of keys per account
 * (`chat_day_<uid>`, `chat_count_<uid>`). The day is the phone's local calendar day.
 */
@Singleton
class ChatQuotaDataStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : ChatQuotaRepository {

    private val prefs: Flow<Preferences> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }

    override fun remaining(ownerUid: String): Flow<Int> = prefs
        .map { DailyChatLimit.remaining(it.usedToday(ownerUid, today())) }
        .distinctUntilChanged()

    override suspend fun tryConsume(ownerUid: String): Boolean {
        var allowed = false
        dataStore.edit { prefs ->
            val today = today()
            val used = prefs.usedToday(ownerUid, today)
            allowed = DailyChatLimit.remaining(used) > 0
            if (allowed) {
                prefs[dayKey(ownerUid)] = today
                prefs[countKey(ownerUid)] = used + 1
            }
        }
        return allowed
    }

    override suspend fun refund(ownerUid: String) {
        dataStore.edit { prefs ->
            val used = prefs.usedToday(ownerUid, today())
            if (used > 0) prefs[countKey(ownerUid)] = used - 1
        }
    }

    private fun Preferences.usedToday(uid: String, today: String): Int =
        DailyChatLimit.usedToday(this[dayKey(uid)], this[countKey(uid)], today)

    private fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private companion object {
        fun dayKey(uid: String) = stringPreferencesKey("chat_day_$uid")
        fun countKey(uid: String) = intPreferencesKey("chat_count_$uid")
    }
}
