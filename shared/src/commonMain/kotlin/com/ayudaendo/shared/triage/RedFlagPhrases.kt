package com.ayudaendo.shared.triage

import com.ayudaendo.shared.model.EmergencyReason
import com.ayudaendo.shared.text.TextNormalizer

/**
 * Message phrases per red flag (rules-v1 §2.1), already normalized. A trailing `*` makes the last token
 * a stem. This table is the single place the phrases live.
 */
internal object RedFlagPhrases {
    private val TABLE: Map<EmergencyReason, List<String>> = mapOf(
        EmergencyReason.SUDDEN_SEVERE_PAIN to listOf("dolor insoportable", "dolor repentino", "dolor subito"),
        EmergencyReason.ABNORMAL_HEAVY_BLEEDING to listOf("sangrado abundante", "hemorragi*", "empap*"),
        EmergencyReason.PERITONEAL_SIGNS to listOf("abdomen duro", "vientre duro", "abdomen rigido", "tripa dura"),
        EmergencyReason.SYNCOPE to listOf("desmay*", "perdi el conocimiento", "perdi la consciencia"),
        EmergencyReason.FEVER to listOf("fiebre"),
    )

    /** A match is ignored when any of this many tokens right before it is a negation word (§2.3 step 3). */
    private const val NEGATION_WINDOW = 3
    private val NEGATION_WORDS = setOf("no", "sin", "nunca")

    private class Phrase(source: String) {
        private val stem = source.endsWith("*")
        val tokens: List<String> = source.removeSuffix("*").split(' ')

        fun matchesAt(words: List<String>, start: Int): Boolean = tokens.indices.all { i ->
            val word = words[start + i]
            if (stem && i == tokens.lastIndex) word.startsWith(tokens[i]) else word == tokens[i]
        }
    }

    private val PHRASES: List<Pair<EmergencyReason, Phrase>> =
        TABLE.flatMap { (reason, phrases) -> phrases.map { reason to Phrase(it) } }

    /** Reasons with at least one un-negated phrase occurrence in [message]. */
    fun detect(message: String?): Set<EmergencyReason> {
        if (message == null) return emptySet()
        val words = TextNormalizer.tokens(message)
        return PHRASES.filter { (_, phrase) -> occursUnnegated(words, phrase) }.mapTo(mutableSetOf()) { it.first }
    }

    private fun occursUnnegated(words: List<String>, phrase: Phrase): Boolean =
        (0..words.size - phrase.tokens.size).any { start ->
            phrase.matchesAt(words, start) && !isNegated(words, start)
        }

    private fun isNegated(words: List<String>, start: Int): Boolean =
        (maxOf(0, start - NEGATION_WINDOW) until start).any { words[it] in NEGATION_WORDS }
}
