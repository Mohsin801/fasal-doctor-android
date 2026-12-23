package pk.fasaldoctor.app.data.local.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferencesSerializer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import pk.fasaldoctor.app.domain.model.AppSettings
import pk.fasaldoctor.app.domain.model.ThemeMode

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsDataStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    /**
     * [OkioStorage], not the default java.io `FileStorage` (which `create` and, on Android builds,
     * also `createWithPath` use). `FileStorage` saves by writing a .tmp file and calling
     * `File.renameTo`, which on Windows fails when the target already exists, so every second
     * write failed with "Unable to rename ...preferences_pb.tmp" on a Windows PC. Okio moves with
     * REPLACE_EXISTING on every OS. On a phone (Linux) the rename replaces the file, so the app's
     * own DataStore is not affected; the file format (PreferencesSerializer) is the same.
     */
    private fun TestScope.newStore(fileName: String = "settings"): Pair<SettingsDataStore, DataStore<Preferences>> {
        val storage = OkioStorage(
            fileSystem = FileSystem.SYSTEM,
            serializer = PreferencesSerializer,
            producePath = { tempFolder.root.resolve("$fileName.preferences_pb").toOkioPath() },
        )
        val dataStore = PreferenceDataStoreFactory.create(storage = storage, scope = backgroundScope)
        return SettingsDataStore(dataStore) to dataStore
    }

    @Test
    fun defaults_whenNothingSaved() = runTest(UnconfinedTestDispatcher()) {
        val (store, _) = newStore()

        assertEquals(AppSettings(), store.settings.first())
        assertEquals(ThemeMode.SYSTEM, store.settings.first().themeMode)
        assertFalse(store.settings.first().onboardingDone)
        assertFalse(store.settings.first().languageInitialized)
    }

    @Test
    fun themeMode_isPersisted() = runTest(UnconfinedTestDispatcher()) {
        val (store, _) = newStore()

        store.setThemeMode(ThemeMode.DARK)
        assertEquals(ThemeMode.DARK, store.settings.first().themeMode)

        store.setThemeMode(ThemeMode.LIGHT)
        assertEquals(ThemeMode.LIGHT, store.settings.first().themeMode)
    }

    @Test
    fun onboardingAndLanguageFlags_arePersisted() = runTest(UnconfinedTestDispatcher()) {
        val (store, _) = newStore()

        store.setOnboardingDone(true)
        store.setLanguageInitialized()

        val settings = store.settings.first()
        assertTrue(settings.onboardingDone)
        assertTrue(settings.languageInitialized)
        assertEquals(ThemeMode.SYSTEM, settings.themeMode)
    }
}
