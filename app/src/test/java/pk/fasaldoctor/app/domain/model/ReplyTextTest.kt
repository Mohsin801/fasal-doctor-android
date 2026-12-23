package pk.fasaldoctor.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyTextTest {

    @Test
    fun clean_removesMarkdownAndMakesBullets() {
        val raw = "## Brown rust\n**Do this:**\n* Remove weeds\n- Water in the morning\n1. Ask the officer\n\n\n\nDone"
        assertEquals(
            "Brown rust\nDo this:\n•  Remove weeds\n•  Water in the morning\n•  Ask the officer\n\nDone",
            ReplyText.clean(raw),
        )
    }

    @Test
    fun clean_keepsPlainUrdu() {
        val urdu = "کھیت کو صاف رکھیں۔\n• زرعی افسر سے مشورہ کریں۔"
        assertEquals(urdu, ReplyText.clean(urdu))
    }

    @Test
    fun script_urdu() {
        assertEquals(ReplyText.Script.URDU, ReplyText.script("گندم کی کنگی کا علاج کیا ہے؟"))
        // A few English words (e.g. "AI") inside Urdu text are still Urdu.
        assertEquals(ReplyText.Script.URDU, ReplyText.script("AI کے جواب غلط بھی ہو سکتے ہیں"))
    }

    @Test
    fun script_english() {
        assertEquals(ReplyText.Script.ENGLISH, ReplyText.script("Remove infected leaves and ask your local agriculture officer."))
    }

    @Test
    fun script_romanUrdu() {
        assertEquals(ReplyText.Script.ROMAN_URDU, ReplyText.script("Gandum ke pattay peelay ho rahe hain, kya karein?"))
        assertEquals(ReplyText.Script.ROMAN_URDU, ReplyText.script("Apne zarai afsar se mashwara karein aur label parhein."))
    }

    @Test
    fun isRomanUrdu_needsSeveralUrduWords() {
        assertFalse(ReplyText.isRomanUrdu("Spray only after reading the label."))
        assertFalse(ReplyText.isRomanUrdu(""))
        assertTrue(ReplyText.isRomanUrdu("pani kab lagana chahiye"))
    }

    @Test
    fun isRomanUrdu_shortQuestions() {
        assertTrue(ReplyText.isRomanUrdu("kya karun?"))
        assertTrue(ReplyText.isRomanUrdu("pani kab dun"))
        assertFalse(ReplyText.isRomanUrdu("hello there"))
        assertFalse(ReplyText.isRomanUrdu("thanks"))
    }

    @Test
    fun isRomanUrdu_looseSpellings() {
        assertTrue(ReplyText.isRomanUrdu("Or Crop ki curly virus kia he"))
        assertTrue(ReplyText.isRomanUrdu("mera gandum ka patta peela ho gya he"))
        assertTrue(ReplyText.isRomanUrdu("kpas me sundi he kia krun"))
        assertTrue(ReplyText.isRomanUrdu("Wheat me rust ka ilaj btao"))
        assertTrue(ReplyText.isRomanUrdu("spray kab karna chahiye"))
        assertTrue(ReplyText.isRomanUrdu("nhi pta"))
        assertEquals(ReplyText.Script.ROMAN_URDU, ReplyText.replyLanguage("Or Crop ki curly virus kia he", AppLanguage.URDU))
        assertEquals(ReplyText.Script.ROMAN_URDU, ReplyText.replyLanguage("Or Crop ki curly virus kia he", AppLanguage.ENGLISH))
    }

    @Test
    fun isRomanUrdu_englishWithUrduLookingWordsStaysEnglish() {
        assertFalse(ReplyText.isRomanUrdu("He says the crop is fine or not?"))
        assertFalse(ReplyText.isRomanUrdu("Is it too late to spray the wheat?"))
        assertFalse(ReplyText.isRomanUrdu("Main problem is the yellow leaves on my cotton."))
        assertFalse(ReplyText.isRomanUrdu("Do I need to cut the hay?"))
        assertFalse(ReplyText.isRomanUrdu("So what should I do to protect my crop from whitefly?"))
        assertEquals(
            ReplyText.Script.ENGLISH,
            ReplyText.script("Cotton leaf curl virus is spread by whitefly. Remove badly affected plants and ask your agriculture officer."),
        )
    }

    @Test
    fun latinPunctuation_writesUrduPunctuationAndDigitsTheLatinWay() {
        assertEquals("How do i control whitefly on cotton?", ReplyText.latinPunctuation("How do i control whitefly on cotton؟"))
        assertEquals("Pani do, phir dawai. 3 din; 50%", ReplyText.latinPunctuation("Pani do، phir dawai۔ ۳ din؛ ۵۰٪"))
        assertEquals("plain text, no change.", ReplyText.latinPunctuation("plain text, no change."))
    }

    @Test
    fun script_ignoresUrduPunctuationInLatinText() {
        assertEquals(ReplyText.Script.ENGLISH, ReplyText.script("Why؟"))
        assertEquals(ReplyText.Script.ROMAN_URDU, ReplyText.script("kya karun؟"))
        assertEquals(ReplyText.Script.URDU, ReplyText.script("کیا کروں؟"))
    }

    @Test
    fun replyLanguage_usesTheQuestionScriptOrTheAppLanguage() {
        assertEquals(ReplyText.Script.URDU, ReplyText.replyLanguage("گندم کو پانی کب دیں؟", AppLanguage.ENGLISH))
        assertEquals(ReplyText.Script.ENGLISH, ReplyText.replyLanguage("When to water wheat?", AppLanguage.URDU))
        assertEquals(ReplyText.Script.ROMAN_URDU, ReplyText.replyLanguage("gandum ko pani kab dein?", AppLanguage.URDU))
        assertEquals(ReplyText.Script.URDU, ReplyText.replyLanguage("👍 123", AppLanguage.URDU))
        assertEquals(ReplyText.Script.ENGLISH, ReplyText.replyLanguage("?", AppLanguage.ENGLISH))
    }

    @Test
    fun endCleanly_cutsBackToTheLastSentenceOrLine() {
        assertEquals("Keep the field clean.", ReplyText.endCleanly("Keep the field clean."))
        assertEquals(
            "Keep the field clean. Ask the officer.",
            ReplyText.endCleanly("Keep the field clean. Ask the officer. Keep the spray away from chil"),
        )
        assertEquals(
            "•  Remove weeds\n•  Water in the morning",
            ReplyText.endCleanly("•  Remove weeds\n•  Water in the morning\n•  Keep dawa ko bachon, jan"),
        )
        assertEquals("کھیت صاف رکھیں۔", ReplyText.endCleanly("کھیت صاف رکھیں۔ دوا کو بچوں سے دور"))
    }

    @Test
    fun endCleanly_endsAtAWholeWordWhenThereIsNoSentence() {
        assertEquals("aur dawa ko bachon…", ReplyText.endCleanly("aur dawa ko bachon, jan"))
    }
}
