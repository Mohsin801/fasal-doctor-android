package pk.fasaldoctor.app.data.local.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import pk.fasaldoctor.app.domain.model.AppSettings
import pk.fasaldoctor.app.domain.model.SpeechRate
import pk.fasaldoctor.app.domain.model.ThemeMode
import pk.fasaldoctor.app.domain.repository.SettingsRepository
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** [SettingsRepository] backed by Preferences DataStore (`files/datastore/settings.preferences_pb`). */
@Singleton
class SettingsDataStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : SettingsRepository {

    override val settings: Flow<AppSettings> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs ->
            AppSettings(
                themeMode = ThemeMode.fromKey(prefs[Keys.THEME_MODE]),
                onboardingDone = prefs[Keys.ONBOARDING_DONE] ?: false,
                languageInitialized = prefs[Keys.LANGUAGE_INITIALIZED] ?: false,
                speechRate = SpeechRate.fromKey(prefs[Keys.SPEECH_RATE]),
            )
        }
        .distinctUntilChanged()

    override suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[Keys.THEME_MODE] = mode.key }
    }

    override suspend fun setOnboardingDone(done: Boolean) {
        dataStore.edit { it[Keys.ONBOARDING_DONE] = done }
    }

    override suspend fun setLanguageInitialized() {
        dataStore.edit { it[Keys.LANGUAGE_INITIALIZED] = true }
    }

    override suspend fun setSpeechRate(rate: SpeechRate) {
        dataStore.edit { it[Keys.SPEECH_RATE] = rate.key }
    }

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val LANGUAGE_INITIALIZED = booleanPreferencesKey("language_initialized")
        val SPEECH_RATE = stringPreferencesKey("speech_rate")
    }

    companion object {
        const val FILE_NAME = "settings"
    }
}
