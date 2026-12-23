package pk.fasaldoctor.app.core.locale

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.ConfigurationCompat
import androidx.core.os.LocaleListCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import pk.fasaldoctor.app.domain.model.AppLanguage
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Per-app language through AppCompat (`autoStoreLocales` keeps the choice on API < 33; the
 * system stores it on API 33+ and it shows up in Settings > Apps > Language).
 */
@Singleton
class LocaleManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    /**
     * Applies the default language (Urdu) on first launch. Called from Application.onCreate,
     * before any activity exists. AppCompat's setter needs a live activity on API 33+, so the
     * framework LocaleManager is used there instead.
     */
    fun applyDefaultLanguage() {
        val tags = AppLanguage.DEFAULT.tag
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val systemLocaleManager = context.getSystemService(android.app.LocaleManager::class.java)
            if (systemLocaleManager.applicationLocales.isEmpty) {
                systemLocaleManager.applicationLocales = LocaleList.forLanguageTags(tags)
            }
        } else {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tags))
        }
    }

    /** Switches the app language; AppCompat recreates the visible activities. */
    fun setLanguage(language: AppLanguage) {
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(language.tag))
    }

    /** The language the given (activity or fragment) configuration actually resolved to. */
    fun currentLanguage(configuration: Configuration): AppLanguage =
        AppLanguage.fromTag(ConfigurationCompat.getLocales(configuration)[0]?.language)
}
