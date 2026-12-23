package pk.fasaldoctor.app.presentation.profile

/**
 * Up to two initials for the avatar: first letters of the first and last word of [name], or the
 * first letter of the [email] when there is no name. Null when neither gives a letter.
 */
fun initialsOf(name: String?, email: String?): String? {
    val words = name.orEmpty().trim().split(Regex("\\s+")).filter { w -> w.any(Char::isLetter) }
    val letters = when {
        words.size >= 2 -> listOf(words.first(), words.last())
        words.size == 1 -> words
        else -> listOfNotNull(email?.trim()?.takeIf { it.isNotEmpty() })
    }.mapNotNull { word -> word.firstOrNull(Char::isLetter) }
    return letters.takeIf { it.isNotEmpty() }?.joinToString("") { it.uppercase() }
}
