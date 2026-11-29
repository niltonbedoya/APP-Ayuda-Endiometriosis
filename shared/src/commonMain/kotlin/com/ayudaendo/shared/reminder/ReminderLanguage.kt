package com.ayudaendo.shared.reminder

import com.ayudaendo.shared.text.TextNormalizer

/**
 * S5: the feature says "Recordatorios" and "Recordatorio", never a drug word. App string tests scan their own
 * strings with [forbiddenTermsIn]; the edge WEL-6 test scans strings.xml and Localizable.xcstrings with the same list,
 * read from `reminder_rules.json`. The name the user types is user content and is never checked.
 */
object ReminderLanguage {
    val FORBIDDEN_TERMS: List<String> = listOf("medicación", "medicamento", "pastilla", "dosis", "fármaco", "comprimido", "cápsula")

    private val forms: List<Pair<String, Set<String>>> = FORBIDDEN_TERMS.map { term -> term to inflections(TextNormalizer.normalize(term)) }

    /**
     * The [FORBIDDEN_TERMS] that [text] uses, in list order: whole words, with case and accents folded and the usual
     * Spanish inflections, the same rules as the edge glossary matcher.
     */
    fun forbiddenTermsIn(text: String): List<String> {
        val words = TextNormalizer.normalize(text).split(' ').filter { it.isNotEmpty() }.toSet()
        return forms.filter { (_, inflected) -> words.any { it in inflected } }.map { it.first }
    }

    /** `dosis` is invariant, `pastilla` takes `pastillo/as/os`, `medicación` takes `medicaciones`. */
    private fun inflections(word: String): Set<String> = when {
        word.endsWith("s") -> setOf(word)
        word.endsWith("a") || word.endsWith("o") -> word.dropLast(1).let { stem -> setOf("${stem}a", "${stem}o", "${stem}as", "${stem}os") }
        word.endsWith("e") || word.endsWith("i") || word.endsWith("u") -> setOf(word, "${word}s")
        else -> setOf(word, "${word}es")
    }
}
