package pk.fasaldoctor.app.domain.repository

import kotlinx.coroutines.flow.Flow
import pk.fasaldoctor.app.domain.model.AppSettings
import pk.fasaldoctor.app.domain.model.SpeechRate
import pk.fasaldoctor.app.domain.model.ThemeMode

interface SettingsRepository {
    val settings: Flow<AppSettings>

    suspend fun setThemeMode(mode: ThemeMode)

    suspend fun setOnboardingDone(done: Boolean)

    suspend fun setLanguageInitialized()

    suspend fun setSpeechRate(rate: SpeechRate)
}
