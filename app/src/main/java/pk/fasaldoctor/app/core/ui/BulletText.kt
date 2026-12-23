package pk.fasaldoctor.app.core.ui

import android.text.SpannableString
import android.text.Spanned
import android.text.style.LeadingMarginSpan
import android.widget.TextView

/**
 * [text] with a hanging indent for every line that starts with a "•" bullet: wrapped lines line up
 * with the text after the bullet instead of running back under it. The indent is measured with
 * this TextView's paint (its font and size are set first), and LeadingMarginSpan follows each
 * paragraph's direction, so it works in English and Urdu.
 */
fun TextView.bulletText(text: CharSequence): CharSequence {
    if (text.none { it == '•' }) return text
    val spannable = SpannableString(text)
    var start = 0
    while (start <= text.length) {
        val end = text.indexOf('\n', start).let { if (it < 0) text.length else it }
        val line = text.subSequence(start, end)
        val lead = line.indexOfFirst { !it.isWhitespace() }
        if (lead >= 0 && line[lead] == '•') {
            val prefixEnd = (lead + 1 until line.length).firstOrNull { !line[it].isWhitespace() } ?: line.length
            val indent = paint.measureText(line, 0, prefixEnd).toInt()
            spannable.setSpan(LeadingMarginSpan.Standard(0, indent), start, end, Spanned.SPAN_INCLUSIVE_EXCLUSIVE)
        }
        start = end + 1
    }
    return spannable
}
