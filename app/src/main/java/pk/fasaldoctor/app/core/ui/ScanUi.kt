package pk.fasaldoctor.app.core.ui

import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.core.os.ConfigurationCompat
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.domain.model.Scan
import pk.fasaldoctor.app.domain.model.ScanAdvice
import pk.fasaldoctor.app.domain.model.WheatRustRule
import java.text.NumberFormat
import java.util.Calendar
import java.util.Locale

/** Title shown for a scan: the disease name, or "Wheat rust (likely X)" under the rust rule. */
fun Context.scanTitle(scan: Scan, advice: ScanAdvice): String {
    val info = advice.info ?: return scan.labelKey
    return advice.likelyRust?.let { getString(R.string.result_rust_likely, info.name, it) } ?: info.name
}

/** "Wheat rust" is shown with the chance of either rust, not of the single top label. */
val Scan.displayConfidence: Float
    get() = if (generalRust) WheatRustRule.rustProbability(topPredictions) else confidence

fun Context.formatPercent(value: Float): String {
    val locale = ConfigurationCompat.getLocales(resources.configuration)[0] ?: Locale.getDefault()
    return NumberFormat.getPercentInstance(locale).apply { maximumFractionDigits = 0 }.format(value)
}

/**
 * Date and time in the app language: "29 Nov, 3:40 pm" in English, "29 نومبر، دوپہر 3:40" in
 * Urdu, with an Urdu day-part word instead of "AM"/"PM" (see [UrduClock]).
 */
fun Context.formatScanTime(millis: Long): String {
    val locale = ConfigurationCompat.getLocales(resources.configuration)[0] ?: Locale.getDefault()
    if (locale.language != "ur") {
        return DateUtils.formatDateTime(
            this,
            millis,
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_SHOW_TIME,
        )
    }
    val date = DateUtils.formatDateTime(this, millis, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)
    val calendar = Calendar.getInstance().apply { timeInMillis = millis }
    val time = UrduClock.format(
        hour = calendar.get(Calendar.HOUR_OF_DAY),
        minute = calendar.get(Calendar.MINUTE),
        is24Hour = DateFormat.is24HourFormat(this),
    )
    return "$date، $time"
}
