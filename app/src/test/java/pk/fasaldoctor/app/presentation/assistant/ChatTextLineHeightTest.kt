package pk.fasaldoctor.app.presentation.assistant

import android.os.Build
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.core.ui.UrduTestActivity

/**
 * Latin chat bubbles (English and Roman Urdu, user and assistant) in the Urdu app must use the
 * Latin line height, never Nastaliq's. Real Android text layout on API 34 and 37.
 *
 * Three causes are covered:
 * - On Android 15+ a TextView can use its text locale's preferred line height as the minimum. The
 *   app's locale is Urdu, so with that on, English lines got the tall Nastaliq line (96px instead of
 *   72px here). A recycled view may arrive with it on, so [bubble] switches it on first.
 * - Urdu punctuation in Latin text ("؟" typed on an Urdu keyboard, "۔" in a Roman Urdu answer) has
 *   no Latin glyph, so it was drawn with the system Nastaliq font and fallback line spacing
 *   stretched its line (a bigger effect on a phone, whose fallback is the tall Noto Nastaliq).
 * - A new TextView in the Urdu app loads the theme's Nastaliq font, and AppCompat applies it later in
 *   a posted callback. With the Latin style set by a fontFamily name, that callback put Nastaliq
 *   back after binding (seen on the phone: 160px lines). [bubble] runs the main looper after each
 *   bind so the callback is delivered, as on a phone.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34, 37], qualifiers = "ur-w411dp-h891dp-xxhdpi", application = android.app.Application::class)
class ChatTextLineHeightTest {

    private val activity = Robolectric.buildActivity(UrduTestActivity::class.java).setup().get()

    /** Inflates a bubble and shows each of [texts] in turn on the same view (a rebind). */
    private fun bubble(layout: Int, vararg texts: String): TextView {
        val root = FrameLayout(activity).apply { layoutDirection = View.LAYOUT_DIRECTION_RTL }
        LayoutInflater.from(activity).inflate(layout, root, true)
        val message = root.findViewById<TextView>(R.id.message)
        if (Build.VERSION.SDK_INT >= 35) message.isLocalePreferredLineHeightForMinimumUsed = true
        for (text in texts) {
            message.showChatText(text, overhangPadding = layout == R.layout.item_chat_bot)
            shadowOf(Looper.getMainLooper()).idle()
            root.measure(
                View.MeasureSpec.makeMeasureSpec(1233, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            )
            root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        }
        return message
    }

    private fun bot(vararg texts: String) = bubble(R.layout.item_chat_bot, *texts)
    private fun user(vararg texts: String) = bubble(R.layout.item_chat_user, *texts)

    /** Every baseline-to-baseline step, so one stretched line anywhere is caught. */
    private fun TextView.lineSteps(): List<Int> {
        assertTrue("needs at least 2 lines, got ${layout.lineCount}", layout.lineCount >= 2)
        return (1 until layout.lineCount).map { layout.getLineBaseline(it) - layout.getLineBaseline(it - 1) }
    }

    private val latinStep get() = activity.resources.getDimensionPixelSize(R.dimen.chat_line_height_latin)

    private fun assertLatin(message: TextView) {
        assertLatinFont(message)
        message.lineSteps().forEach { assertEquals(latinStep.toFloat(), it.toFloat(), 2f) }
        assertEquals("en", message.textLocale.language)
        if (Build.VERSION.SDK_INT >= 28) assertFalse(message.isFallbackLineSpacing)
    }

    /** Latin font metrics (ascent about 1em), not Nastaliq's (2.3em), whatever the glyphs. */
    private fun assertLatinFont(message: TextView) {
        val ascent = -message.paint.fontMetricsInt.ascent
        assertTrue("ascent $ascent for text size ${message.textSize}", ascent < message.textSize * 1.3f)
    }

    @Test
    fun englishReply_usesLatinLineHeight() = assertLatin(bot(ENGLISH))

    @Test
    fun romanUrduReply_usesLatinLineHeight() = assertLatin(bot(ROMAN_URDU))

    @Test
    fun romanUrduReplyWithUrduPunctuation_usesLatinLineHeight() {
        val message = bot(ROMAN_URDU_URDU_PUNCTUATION)
        assertLatin(message)
        assertFalse(message.text.any { it == '۔' || it == '،' })
    }

    @Test
    fun userLatinBubble_usesLatinLineHeight() = assertLatin(user(ENGLISH_QUESTION_LONG))

    @Test
    fun userLatinQuestionWithUrduQuestionMark_isNotTaller() {
        val plain = user("How do i control whitefly on cotton?")
        val urduMark = user("How do i control whitefly on cotton؟")
        assertLatinFont(plain)
        assertLatinFont(urduMark)
        assertEquals(1, urduMark.layout.lineCount)
        assertEquals(plain.height, urduMark.height)
        assertEquals("How do i control whitefly on cotton?", urduMark.text.toString())
        assertEquals("en", urduMark.textLocale.language)
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp-xxhdpi")
    fun englishApp_latinBubblesUseLatinFont_urduBubblesNastaliq() {
        assertLatin(bot(ROMAN_URDU))
        assertLatin(user(URDU, ENGLISH_QUESTION_LONG))
        val urdu = bot(ENGLISH, URDU)
        assertTrue(-urdu.paint.fontMetricsInt.ascent > urdu.textSize * 2)
    }

    @Test
    fun rebind_urduThenLatin_getsLatinSettings() {
        assertLatin(bot(URDU, ROMAN_URDU))
        assertLatin(user(URDU, ENGLISH_QUESTION_LONG))
    }

    @Test
    fun urduReply_keepsNastaliqLineHeight_alsoAfterLatin() {
        val message = bot(ROMAN_URDU, URDU)
        val urduStep = activity.resources.getDimensionPixelSize(R.dimen.chat_line_height_urdu)
        message.lineSteps().forEach { assertTrue("Urdu step $it", it >= urduStep - 2) }
        assertEquals("ur", message.textLocale.language)
        assertEquals(URDU, message.text.toString())
    }

    private companion object {
        const val ENGLISH = "Cotton leaf curl virus is spread by whitefly. Remove badly affected plants, " +
            "keep the field free of weeds and ask your local agriculture officer which spray to use. " +
            "Always follow the product label and wear gloves and a mask."
        const val ROMAN_URDU = "Cotton leaf curl virus safed makhi se phailta hai. Bohat zyada mutasir " +
            "paude nikal dein, khet ko jhaarion se saaf rakhein aur apne zarai afsar se poochein ke konsi " +
            "dawai lagani chahiye. Hamesha label parhein aur dastane pehnein."
        const val ROMAN_URDU_URDU_PUNCTUATION = "Cotton leaf curl virus safed makhi se phailta hai۔ Bohat " +
            "zyada mutasir paude nikal dein، khet ko saaf rakhein aur apne zarai afsar se poochein۔ " +
            "Hamesha label parhein aur dastane pehnein۔"
        const val ENGLISH_QUESTION_LONG = "How do i control whitefly on cotton؟ The leaves are curling and " +
            "turning yellow، and there are many small white insects under them."
        const val URDU = "کپاس کے پتے مروڑ وائرس سفید مکھی سے پھیلتا ہے۔ بہت زیادہ متاثر پودے نکال دیں، " +
            "کھیت کو جڑی بوٹیوں سے صاف رکھیں اور اپنے زرعی افسر سے پوچھیں کہ کون سی دوا لگانی چاہیے۔"
    }
}
