package pk.fasaldoctor.app.presentation.assistant

import android.graphics.Typeface
import android.os.Build
import android.view.View
import android.widget.TextView
import androidx.core.widget.TextViewCompat
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.core.ui.bulletText
import pk.fasaldoctor.app.domain.model.ReplyText
import java.util.Locale

/**
 * Shows chat [text] with the style of its own script, whatever the app language:
 * - Urdu script: Nastaliq, Urdu line spacing, right-to-left;
 * - English and Roman Urdu: the normal Latin font and line spacing, left-to-right.
 *
 * The text locale follows the script too. In the Urdu app every TextView's locale is Urdu, and
 * Android 15+ can use the locale's preferred line height (the system Nastaliq font's very tall line)
 * as the minimum line height, which gave English and Roman Urdu answers huge gaps between lines
 * even in the Latin font. Latin bubbles therefore get an English locale, and that minimum is off.
 *
 * Latin bubbles get the sans-serif typeface in code, after the style: a new TextView in the Urdu
 * app receives the theme's Nastaliq font again in a late AppCompat callback, and only a style
 * without a fontFamily name makes AppCompat ignore it (see the Chat.Latin style).
 *
 * Latin bubbles (English and Roman Urdu, in user and assistant bubbles alike) also show Urdu
 * punctuation and digits the Latin way and turn off fallback line spacing. A "؟" or "۔" has no
 * glyph in the Latin font, so Android drew it with the system Nastaliq font and, with fallback line
 * spacing on, stretched that line to Nastaliq's height. Everything is set on every bind, so a
 * recycled view or a new app language never keeps the other script's settings.
 *
 * With [overhangPadding], Urdu text also gets side padding so Nastaliq strokes that overhang the
 * line are not cut off by the parent (for TextViews whose bubble is the parent, not themselves).
 */
fun TextView.showChatText(text: String, overhangPadding: Boolean) {
    val urdu = ReplyText.script(text) == ReplyText.Script.URDU
    TextViewCompat.setTextAppearance(
        this,
        if (urdu) R.style.TextAppearance_FasalDoctor_Chat_Urdu else R.style.TextAppearance_FasalDoctor_Chat_Latin,
    )
    // Latin: the style has no fontFamily (see TextAppearance.FasalDoctor.Chat.Latin), so the
    // typeface is set here, after AppCompat has dropped any pending Nastaliq font callback.
    if (!urdu) typeface = Typeface.SANS_SERIF
    textLocale = if (urdu) URDU else Locale.ENGLISH
    // API 28+ (the default there is on, which Urdu bubbles keep).
    if (Build.VERSION.SDK_INT >= 28) isFallbackLineSpacing = urdu
    if (Build.VERSION.SDK_INT >= 35) {
        isLocalePreferredLineHeightForMinimumUsed = false
        minimumFontMetrics = null
    }
    // Urdu: the bundled font's patched ascent/descent cover the ink (as in values-ur/themes.xml).
    includeFontPadding = !urdu
    TextViewCompat.setLineHeight(
        this,
        resources.getDimensionPixelSize(if (urdu) R.dimen.chat_line_height_urdu else R.dimen.chat_line_height_latin),
    )
    textDirection = if (urdu) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
    if (overhangPadding) {
        setPaddingRelative(
            if (urdu) resources.getDimensionPixelSize(R.dimen.chat_urdu_overhang_start) else 0,
            paddingTop,
            if (urdu) resources.getDimensionPixelSize(R.dimen.chat_urdu_overhang_end) else 0,
            paddingBottom,
        )
    }
    this.text = bulletText(if (urdu) text else ReplyText.latinPunctuation(text))
}

private val URDU = Locale("ur")
