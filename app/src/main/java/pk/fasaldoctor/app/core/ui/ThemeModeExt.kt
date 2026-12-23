package pk.fasaldoctor.app.core.ui

import androidx.appcompat.app.AppCompatDelegate
import pk.fasaldoctor.app.domain.model.ThemeMode

fun ThemeMode.toNightMode(): Int = when (this) {
    ThemeMode.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
    ThemeMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
    ThemeMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
}

/** Applies the theme app-wide; AppCompat recreates visible activities if the mode changed. */
fun ThemeMode.applyAsNightMode() {
    if (AppCompatDelegate.getDefaultNightMode() != toNightMode()) {
        AppCompatDelegate.setDefaultNightMode(toNightMode())
    }
}
