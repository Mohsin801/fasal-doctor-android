package pk.fasaldoctor.app.domain.model

/** User preferences persisted on the device. */
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val onboardingDone: Boolean = false,
    /** True once the first-launch default language (Urdu) has been applied. */
    val languageInitialized: Boolean = false,
    val speechRate: SpeechRate = SpeechRate.NORMAL,
)

/** Voice output speed, for both text-to-speech and the recorded Urdu clips. */
enum class SpeechRate(val key: String, val factor: Float) {
    SLOW("slow", 0.8f),
    NORMAL("normal", 1.0f),
    FAST("fast", 1.25f);

    companion object {
        fun fromKey(key: String?): SpeechRate = entries.firstOrNull { it.key == key } ?: NORMAL
    }
}

enum class ThemeMode(val key: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromKey(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

/** App languages. Urdu is the default on first launch. */
enum class AppLanguage(val tag: String) {
    URDU("ur"),
    ENGLISH("en");

    companion object {
        val DEFAULT = URDU

        /** Maps a BCP-47 tag or bare language code ("ur", "ur-PK", "en-US") to an app language. */
        fun fromTag(tag: String?): AppLanguage {
            val language = tag?.substringBefore('-')?.substringBefore('_')?.lowercase()
            return entries.firstOrNull { it.tag == language } ?: ENGLISH
        }
    }
}
