package pk.fasaldoctor.app.core.ui

import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.EditText
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.core.widget.NestedScrollView
import com.google.android.material.textfield.TextInputLayout
import pk.fasaldoctor.app.R

/**
 * Pads this view for the system bars on the given edges, on top of its XML padding.
 * Use on screens shown without the bottom navigation bar (each screen's AppBarLayout handles the status bar, the bottom bar handles the navigation bar).
 * With [ime], the bottom padding also grows to clear the keyboard (forms): edge-to-edge windows
 * are not resized for the keyboard on API 30+, so a scrolling form must make room itself.
 */
fun View.applySystemBarsPadding(top: Boolean = false, bottom: Boolean = true, ime: Boolean = false) {
    val initialTop = paddingTop
    val initialBottom = paddingBottom
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        val bars = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
        )
        val bottomInset = if (ime) maxOf(bars.bottom, insets.getInsets(WindowInsetsCompat.Type.ime()).bottom) else bars.bottom
        view.updatePadding(
            top = if (top) initialTop + bars.top else initialTop,
            bottom = if (bottom) initialBottom + bottomInset else initialBottom,
        )
        insets
    }
}

/**
 * Keeps the focused text field of a scrolling form above the keyboard.
 *
 * [applySystemBarsPadding] with `ime = true` makes room by growing this view's bottom padding, but
 * NestedScrollView only scrolls a focused child into view against its full height (it ignores the
 * padding), and the keyboard inset usually arrives after the field took focus. So the whole field
 * (its [TextInputLayout], with the error or helper text) is scrolled into the padded area when a
 * field gains focus and again whenever the bottom padding changes (keyboard shown or resized).
 */
fun NestedScrollView.keepFocusedFieldVisible() {
    val reveal = Runnable { scrollFocusedFieldIntoView() }
    // The tree observer is the window's, so the listener is added and removed with this view.
    val focusListener = ViewTreeObserver.OnGlobalFocusChangeListener { _, newFocus ->
        if (newFocus is EditText && isAncestorOf(newFocus)) post(reveal)
    }
    addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) = viewTreeObserver.addOnGlobalFocusChangeListener(focusListener)
        override fun onViewDetachedFromWindow(v: View) {
            viewTreeObserver.removeOnGlobalFocusChangeListener(focusListener)
            removeCallbacks(reveal)
        }
    })
    if (isAttachedToWindow) viewTreeObserver.addOnGlobalFocusChangeListener(focusListener)
    var lastPaddingBottom = paddingBottom
    addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
        if (paddingBottom != lastPaddingBottom) {
            lastPaddingBottom = paddingBottom
            post(reveal)
        }
    }
}

private fun NestedScrollView.scrollFocusedFieldIntoView() {
    val focused = findFocus() as? EditText ?: return
    val target = focused.enclosingTextInputLayout() ?: focused
    if (!isAncestorOf(target)) return
    val rect = Rect(0, 0, target.width, target.height)
    offsetDescendantRectToMyCoords(target, rect)
    val margin = resources.getDimensionPixelSize(R.dimen.space_md)
    val visibleTop = scrollY + paddingTop
    val visibleBottom = scrollY + height - paddingBottom
    val dy = when {
        rect.height() + 2 * margin > visibleBottom - visibleTop -> rect.top - margin - visibleTop
        rect.bottom + margin > visibleBottom -> rect.bottom + margin - visibleBottom
        rect.top - margin < visibleTop -> rect.top - margin - visibleTop
        else -> 0
    }
    if (dy != 0) smoothScrollBy(0, dy)
}

private fun View.enclosingTextInputLayout(): TextInputLayout? {
    var parent = parent
    while (parent is View) {
        if (parent is TextInputLayout) return parent
        parent = parent.parent
    }
    return null
}

private fun ViewGroup.isAncestorOf(view: View): Boolean {
    var parent = view.parent
    while (parent != null) {
        if (parent === this) return true
        parent = parent.parent
    }
    return false
}
