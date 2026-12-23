package pk.fasaldoctor.app.domain.model

/** Helpers for chat text: cleanup for display, script detection and the reply language. */
object ReplyText {

    enum class Script {
        /** Urdu (Arabic) script: read with the Urdu voice. */
        URDU,

        /** English: read with the English voice. */
        ENGLISH,

        /** Urdu written in English letters: no voice reads it well, so it is not read aloud. */
        ROMAN_URDU,
    }

    /**
     * The model is told to write plain text, but it sometimes still uses Markdown. This removes
     * bold/italic markers and headings, and turns list markers into "•" bullets.
     */
    fun clean(text: String): String = text
        .replace("\r\n", "\n")
        .lines()
        .joinToString("\n") { line ->
            line.trimEnd()
                .replace(HEADING, "")
                .replace(BULLET, "$1•  ")
                .replace("**", "")
                .replace("__", "")
        }
        .replace(BLANK_LINES, "\n\n")
        .trim()

    /**
     * Ends an answer that stopped early (the output limit) at its last complete sentence or line,
     * or at the last whole word with "…", so it never ends mid-word.
     */
    fun endCleanly(text: String): String {
        val trimmed = text.trimEnd()
        if (trimmed.isEmpty() || trimmed.last() in SENTENCE_END) return trimmed
        val lastBreak = trimmed.indexOfLast { it in SENTENCE_END || it == '\n' }
        if (lastBreak >= trimmed.length / 3) return trimmed.substring(0, lastBreak + 1).trimEnd()
        val lastSpace = trimmed.lastIndexOf(' ')
        val words = if (lastSpace > 0) trimmed.substring(0, lastSpace) else trimmed
        return words.trimEnd(' ', ',', '،', ':', ';', '-', '(') + "…"
    }

    /** The script of [text], decided by its letters (digits and punctuation do not count). */
    fun script(text: String): Script {
        val (arabic, latin) = letterCounts(text)
        if (arabic >= latin && arabic > 0) return Script.URDU
        return if (isRomanUrdu(text)) Script.ROMAN_URDU else Script.ENGLISH
    }

    /**
     * The language the answer to [question] must be written in: the script of the farmer's latest
     * message. Text with no letters (a number, an emoji) gets the app's language.
     */
    fun replyLanguage(question: String, appLanguage: AppLanguage): Script {
        val (arabic, latin) = letterCounts(question)
        if (arabic == 0 && latin == 0) {
            return if (appLanguage == AppLanguage.URDU) Script.URDU else Script.ENGLISH
        }
        return script(question)
    }

    /**
     * True when enough of the words are Roman Urdu. Farmers spell it loosely ("kia he", "nhi",
     * "btao"), so the word list holds the common spellings.
     *
     * Some Roman Urdu words are also English words ("or", "he", "me", "main", "to"). They count
     * only next to at least one word that is Roman Urdu alone, so plain English never matches:
     * "Or Crop ki curly virus kia he" is Roman Urdu, "He says the crop is fine or not" is English.
     */
    fun isRomanUrdu(text: String): Boolean {
        val words = WORD.findAll(text.lowercase()).map { it.value }.toList()
        if (words.isEmpty()) return false
        val strong = words.count { it in ROMAN_URDU_WORDS }
        if (strong == 0) return false
        val hits = strong + words.count { it in ROMAN_URDU_ALSO_ENGLISH }
        // Short questions ("kya karun?") have few words, so one clear Roman Urdu word is enough.
        return if (words.size <= 4) hits * 2 >= words.size else strong >= 2 && hits * 100 / words.size >= 15
    }

    /**
     * Latin-script text with its Urdu punctuation and digits written the Latin way: "؟" → "?",
     * "۔" → ".", "،" → ",", "؛" → ";", "۳" → "3". A farmer typing English on an Urdu keyboard, or a
     * Roman Urdu answer, can contain them. The Latin font has no such glyphs, so Android drew them
     * with the system Nastaliq font and stretched that line to Nastaliq's very tall line height.
     */
    fun latinPunctuation(text: String): String {
        if (text.none { it in URDU_TO_LATIN || it in '٠'..'٩' || it in '۰'..'۹' }) return text
        return buildString(text.length) {
            for (c in text) {
                append(
                    when (c) {
                        in '٠'..'٩' -> '0' + (c - '٠')
                        in '۰'..'۹' -> '0' + (c - '۰')
                        else -> URDU_TO_LATIN[c] ?: c
                    }
                )
            }
        }
    }

    private val URDU_TO_LATIN = mapOf('؟' to '?', '۔' to '.', '،' to ',', '؛' to ';', '٪' to '%')

    /** Counts letters only: Urdu punctuation and digits (؟ ۔ ، ۳) are not Urdu words. */
    private fun letterCounts(text: String): Pair<Int, Int> {
        var arabic = 0
        var latin = 0
        for (c in text) {
            when {
                (c in '؀'..'ۿ' || c in 'ݐ'..'ݿ' || c in 'ﭐ'..'﷿' || c in 'ﹰ'..'ﻼ') && c.isLetter() -> arabic++
                c in 'a'..'z' || c in 'A'..'Z' -> latin++
            }
        }
        return arabic to latin
    }

    private val HEADING = Regex("^#{1,6}\\s+")
    private val BULLET = Regex("^(\\s*)(?:[*\\-+]|\\d+[.)])\\s+")
    private val BLANK_LINES = Regex("\n{3,}")
    private val WORD = Regex("[a-z]+")
    private val SENTENCE_END = setOf('.', '!', '?', '۔', '؟', '…')

    /** Words that are Roman Urdu only (not English words), with common loose spellings. */
    private val ROMAN_URDU_WORDS = setOf(
        // hai / hain / tha, mein, ka-ki-ke-ko-se, aur, nahi
        "hai", "hain", "hy", "ha", "hn", "h", "tha", "thi", "thay", "mein", "mai", "mn", "ka", "ki", "ke",
        "ko", "se", "pe", "aur", "nahi", "nahin", "nhi", "nai", "ni",
        // questions
        "kya", "kia", "kiya", "kaise", "kaisay", "kese", "kesay", "kaisi", "kesi", "kyun", "kyon", "kyu", "kiun",
        "kab", "kahan", "kidhar", "kitna", "kitni", "kitne", "kaun", "kon", "konsa", "konsi", "kaunsa", "kaunsi",
        "kis", "kisi",
        // people and pointers
        "aap", "ap", "apni", "apne", "apna", "mera", "meri", "mujhe", "muje", "mujhay", "mjhe", "tum", "yeh",
        "ye", "woh", "wo", "yahan", "wahan", "idhar", "udhar", "koi", "kuch", "kuchh", "sab", "jo",
        // little words
        "bhi", "phir", "fir", "agar", "abhi", "ab", "tak", "sath", "saath", "liye", "liay", "lye", "baad",
        "pehle", "pehlay", "bohat", "bohot", "bahut", "bht", "zyada", "ziada", "thora", "thoda", "kam", "ek",
        "roz", "jaldi", "theek", "thik", "acha", "achha", "achi", "sahi", "galat", "ghalat", "wala", "wali",
        "walay", "wale", "waly", "bas",
        // verbs
        "ho", "hota", "hoti", "hotay", "hote", "hoga", "hogi", "honge", "gaya", "gayi", "gaye", "gya", "gyi",
        "raha", "rahi", "rahe", "rahay", "rha", "rhi", "rhe", "karein", "karen", "karna", "kar", "kare",
        "karun", "karoon", "karo", "karte", "karta", "karti", "krna", "krn", "kren", "krein", "kro", "krun",
        "kru", "sakta", "sakti", "sakte", "skta", "chahiye", "chahye", "chahie", "chaiye", "lagta", "lagti",
        "laga", "lagi", "lagana", "lagayen", "lagaen", "dalen", "dalna", "dalain", "daalein", "dena", "dein",
        "dun", "btao", "batao", "bataen", "batayen", "btaen", "bata", "bta", "parhein", "parhen", "sookh",
        // farming
        "fasal", "fasl", "gandum", "gandam", "kanak", "kapas", "kapaas", "kpas", "patta", "pattay", "pattey",
        "patte", "pattiyan", "pani", "paani", "dawai", "dawa", "dwai", "keera", "keeray", "keeda", "keede",
        "sundi", "bimari", "beemari", "bemari", "ilaj", "ilaaj", "illaj", "elaj", "tareeqa", "tariqa", "tarika",
        "nuksan", "nuqsan", "nuqsaan", "zameen", "zamin", "khaad", "mitti", "kisan", "kisaan", "kheti", "khet",
        "beej", "barish", "baarish", "mosam", "mausam", "dhoop", "peela", "peeli", "peelay", "peele", "zard",
        "dhabbay", "dhabbe", "daag", "zarai", "afsar", "mashwara",
    )

    /** Roman Urdu words that are also English words: they count only next to a [ROMAN_URDU_WORDS] word. */
    private val ROMAN_URDU_ALSO_ENGLISH = setOf(
        "or", "he", "hay", "hey", "hen", "me", "main", "par", "to", "the", "do", "so", "is", "us", "na", "hi",
        "din", "den", "hum", "ham", "lag", "rang", "bad", "lie", "teen", "mere",
    )
}
