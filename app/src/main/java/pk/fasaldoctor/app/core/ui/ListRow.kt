package pk.fasaldoctor.app.core.ui

import androidx.core.view.isVisible
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.databinding.ItemSettingRowBinding

/**
 * A row with no value line: hides it and uses the Material 3 one-line height (56dp) instead of
 * the two-line height (72dp) the row layout starts with.
 */
fun ItemSettingRowBinding.showAsOneLine() {
    summary.isVisible = false
    row.minimumHeight = row.resources.getDimensionPixelSize(R.dimen.list_item_one_line)
}

/** A row that only shows information (e.g. the app version): no ripple, not focusable as a button. */
fun ItemSettingRowBinding.showAsInfo() {
    row.background = null
    row.isClickable = false
    row.isFocusable = false
}
