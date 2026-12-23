package pk.fasaldoctor.app.core.ui

import androidx.annotation.StringRes
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.domain.model.Crop

@get:StringRes
val Crop.labelRes: Int
    get() = when (this) {
        Crop.WHEAT -> R.string.crop_wheat
        Crop.COTTON -> R.string.crop_cotton
    }
