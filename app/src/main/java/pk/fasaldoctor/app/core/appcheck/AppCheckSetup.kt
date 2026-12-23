package pk.fasaldoctor.app.core.appcheck

import android.content.Context
import com.google.firebase.Firebase
import com.google.firebase.app
import com.google.firebase.appcheck.appCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Firebase App Check with the **debug provider**, in debug *and* release builds (Phase 9 decision).
 *
 * App Check is enforced for Firebase AI Logic. The APK is sideloaded (no Play Store), so Play
 * Integrity cannot vouch for it, and the other providers need billing or a Play Console account.
 * The debug provider is free: on first launch it creates a random secret on this phone, and the
 * assistant works once that secret is added under App Check > Apps > Manage debug tokens.
 * Settings shows the secret after 7 taps on "App version" ([readToken]), so no laptop is needed.
 *
 * Trade-off (see README, Limitations): Firebase advises against debug tokens in production.
 * Only registered phones can use the assistant; a leaked token is deleted in the console. On the
 * Spark plan a misused token can only use up the free Gemini quota, never cost money.
 */
object AppCheckSetup {

    fun install() {
        Firebase.appCheck.installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
    }

    /**
     * This phone's debug secret, or null if it could not be read.
     *
     * The provider keeps the secret in SharedPreferences (`firebase-appcheck-debug` 20.1.0,
     * internal `StorageHelper`): file `com.google.firebase.appcheck.debug.store.<persistenceKey>`,
     * key `com.google.firebase.appcheck.debug.DEBUG_SECRET`. The provider writes it in the background
     * at app start; if it is not there yet, asking for a token makes the provider create it first.
     */
    suspend fun readToken(context: Context): String? = withContext(Dispatchers.IO) {
        storedSecret(context) ?: run {
            // An unregistered secret makes this call fail, but the secret is saved before the exchange.
            runCatching { Firebase.appCheck.getAppCheckToken(false).await() }
            storedSecret(context)
        }
    }

    private fun storedSecret(context: Context): String? =
        context.getSharedPreferences(PREFS_PREFIX + Firebase.app.persistenceKey, Context.MODE_PRIVATE)
            .getString(SECRET_KEY, null)
            ?.takeIf { it.isNotBlank() }

    private const val PREFS_PREFIX = "com.google.firebase.appcheck.debug.store."
    private const val SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
}
