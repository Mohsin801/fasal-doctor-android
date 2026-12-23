package pk.fasaldoctor.app.presentation.district

import android.content.Context
import androidx.annotation.StringRes
import androidx.core.os.ConfigurationCompat
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.domain.model.AppLanguage
import pk.fasaldoctor.app.domain.model.District
import pk.fasaldoctor.app.domain.model.Province

@get:StringRes
val Province.labelRes: Int
    get() = when (this) {
        Province.PUNJAB -> R.string.province_punjab
        Province.SINDH -> R.string.province_sindh
        Province.KP -> R.string.province_kp
        Province.BALOCHISTAN -> R.string.province_balochistan
        Province.GB -> R.string.province_gb
        Province.AJK -> R.string.province_ajk
        Province.ICT -> R.string.province_ict
    }

/** The app language this context's configuration resolved to. */
val Context.appLanguage: AppLanguage
    get() = AppLanguage.fromTag(ConfigurationCompat.getLocales(resources.configuration)[0]?.language)

/** District name in the app language (Urdu or English). */
fun Context.districtName(district: District): String = district.displayName(appLanguage)

@get:StringRes
val String.diseaseShortNameRes: Int?
    get() = when (this) {
        "wheat_brown_rust" -> R.string.disease_short_brown_rust
        "wheat_yellow_rust" -> R.string.disease_short_yellow_rust
        "cotton_leaf_curl" -> R.string.disease_short_leaf_curl
        "cotton_bacterial_blight" -> R.string.disease_short_bacterial_blight
        else -> null
    }
