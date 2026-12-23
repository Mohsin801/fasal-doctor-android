package pk.fasaldoctor.app.core.ui

import android.content.res.ColorStateList
import com.google.android.material.chip.Chip
import com.google.android.material.color.MaterialColors
import pk.fasaldoctor.app.R
import com.google.android.material.R as MaterialR

/** Healthy (primary container, tick) or disease found (error container, warning) chip. */
fun Chip.bindHealthStatus(healthy: Boolean) {
    val background = MaterialColors.getColor(
        this,
        if (healthy) MaterialR.attr.colorPrimaryContainer else MaterialR.attr.colorErrorContainer,
    )
    val foreground = MaterialColors.getColor(
        this,
        if (healthy) MaterialR.attr.colorOnPrimaryContainer else MaterialR.attr.colorOnErrorContainer,
    )
    setText(if (healthy) R.string.result_status_healthy else R.string.result_status_disease)
    setChipIconResource(if (healthy) R.drawable.ic_check_circle else R.drawable.ic_warning)
    chipBackgroundColor = ColorStateList.valueOf(background)
    chipIconTint = ColorStateList.valueOf(foreground)
    setTextColor(foreground)
}
