package pk.fasaldoctor.app.data.local.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import pk.fasaldoctor.app.domain.repository.AuthRepository
import pk.fasaldoctor.app.domain.repository.UserDistrictRepository
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [UserDistrictRepository] in the settings DataStore, with one key per account
 * (`district_<uid>`, `district_asked_<uid>`). Nothing here leaves the phone.
 */
@Singleton
@OptIn(ExperimentalCoroutinesApi::class)
class UserDistrictDataStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val auth: AuthRepository,
) : UserDistrictRepository {

    private val prefs: Flow<Preferences> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }

    private val uid: Flow<String?> = auth.currentUser.map { it?.uid }.distinctUntilChanged()

    override val districtCode: Flow<String?> = uid.flatMapLatest { uid ->
        if (uid == null) flowOf(null) else prefs.map { it[districtKey(uid)] }
    }.distinctUntilChanged()

    override val shouldAsk: Flow<Boolean> = uid.flatMapLatest { uid ->
        if (uid == null) flowOf(false) else prefs.map { it[districtKey(uid)] == null && it[askedKey(uid)] != true }
    }.distinctUntilChanged()

    override suspend fun current(): String? = districtCode.first()

    override suspend fun set(code: String) {
        val uid = auth.currentUserNow()?.uid ?: return
        dataStore.edit {
            it[districtKey(uid)] = code
            // Phase 7 first stored one district for the whole phone; it is no longer used.
            it.remove(LEGACY_DEVICE_DISTRICT)
        }
    }

    override suspend fun markAsked() {
        val uid = auth.currentUserNow()?.uid ?: return
        dataStore.edit { it[askedKey(uid)] = true }
    }

    override suspend fun handOver(fromUid: String, toUid: String) {
        dataStore.edit { prefs ->
            val guestDistrict = prefs[districtKey(fromUid)] ?: return@edit
            if (prefs[districtKey(toUid)] == null) prefs[districtKey(toUid)] = guestDistrict
            prefs.remove(districtKey(fromUid))
        }
    }

    private companion object {
        val LEGACY_DEVICE_DISTRICT = stringPreferencesKey("district_code")
        fun districtKey(uid: String) = stringPreferencesKey("district_$uid")
        fun askedKey(uid: String) = booleanPreferencesKey("district_asked_$uid")
    }
}
