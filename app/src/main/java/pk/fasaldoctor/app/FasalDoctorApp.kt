package pk.fasaldoctor.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import pk.fasaldoctor.app.core.appcheck.AppCheckSetup
import pk.fasaldoctor.app.core.locale.LocaleManager
import pk.fasaldoctor.app.core.ui.applyAsNightMode
import pk.fasaldoctor.app.data.sync.SyncScheduler
import pk.fasaldoctor.app.domain.repository.SettingsRepository
import javax.inject.Inject

@HiltAndroidApp
class FasalDoctorApp : Application(), Configuration.Provider {

    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var localeManager: LocaleManager
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var syncScheduler: SyncScheduler

    /** Lives as long as the process; used for app-wide observers such as the sync trigger. */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** WorkManager starts on demand with Hilt's factory (its default initializer is removed in the manifest). */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        // Before any Firebase AI Logic call: App Check is enforced for it.
        AppCheckSetup.install()
        applySavedPreferences()
        syncScheduler.start(appScope)
    }

    /**
     * Theme and language must be set before the first activity is created, or it would be
     * recreated right after launch. Reading the tiny settings file takes a few milliseconds.
     */
    private fun applySavedPreferences() {
        val settings = runBlocking { settingsRepository.settings.first() }
        settings.themeMode.applyAsNightMode()

        if (!settings.languageInitialized) {
            localeManager.applyDefaultLanguage()
            runBlocking { settingsRepository.setLanguageInitialized() }
        }
    }
}
