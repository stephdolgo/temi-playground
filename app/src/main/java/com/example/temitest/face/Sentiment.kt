package com.example.temitest.face

import java.io.InputStream
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sqrt

/**
 * Offline sentiment for any sentence: a small Kotlin port of VADER (C.J. Hutto, MIT licence,
 * assets/vader_LICENSE.txt). The word list (assets/vader_lexicon.txt) has ~7,500 words and
 * emoticons rated -4 (very negative) to +4 (very positive) by people.
 *
 * Handles negation ("not good"), intensifiers ("so", "really", "kind of"), "but" (the part after
 * it counts more), ALL CAPS and "!". Also estimates arousal (how intense or excited, 0–1), which
 * VADER doesn't do: strong words, "!", CAPS and intensifiers push it up.
 */
class Sentiment(private val lexicon: Map<String, Float>) {

    /** [compound]: -1 (very negative) … +1 (very positive). [arousal]: 0 (calm) … 1 (intense). */
    data class Score(val compound: Float, val arousal: Float)

    fun score(text: String): Score {
        val words = text.split(Regex("\\s+")).map { it.trim(*PUNCTUATION) }.filter { it.isNotEmpty() }
        if (words.isEmpty()) return Score(0f, 0f)
        val lower = words.map { it.lowercase() }
        val mixedCase = words.any { it.isAllCaps() } && words.any { !it.isAllCaps() }

        var boosters = 0
        var capsWords = 0
        val valences = FloatArray(words.size)
        for (i in words.indices) {
            val w = lower[i]
            if (w in BOOSTERS || (w == "kind" && lower.getOrNull(i + 1) == "of") || (w == "sort" && lower.getOrNull(i + 1) == "of")) {
                boosters++
                continue
            }
            var v = lexicon[w] ?: continue
            if (mixedCase && words[i].isAllCaps()) {
                v += sign(v) * CAPS_INCREASE
                capsWords++
            }
            // Intensifiers up to three words before: "so good", "really very good", "kind of bad".
            for (j in 1..3) {
                val prev = i - j
                if (prev < 0) break
                val scale = when (j) { 1 -> 1f; 2 -> 0.95f; else -> 0.9f }
                boosterScalar(lower, prev, v)?.let { v += it * scale }
            }
            // Negation up to three words before: "not good", "isn't very happy".
            for (j in 1..3) {
                val prev = i - j
                if (prev >= 0 && lower[prev] in NEGATIONS) v *= NEGATION_SCALAR
            }
            valences[i] = v
        }

        // "but": what comes after it matters more than what came before.
        lower.indexOf("but").takeIf { it >= 0 }?.let { b ->
            for (i in valences.indices) valences[i] *= if (i < b) 0.5f else if (i > b) 1.5f else 1f
        }

        var sum = valences.sum()
        val exclamations = min(text.count { it == '!' }, 4)
        val questions = text.count { it == '?' }
        val emphasis = exclamations * 0.292f +
            (if (questions > 1) (if (questions <= 3) questions * 0.18f else 0.96f) else 0f)
        if (sum != 0f) sum += sign(sum) * emphasis
        val compound = (sum / sqrt(sum * sum + ALPHA)).coerceIn(-1f, 1f)

        val strength = valences.sumOf { abs(it).toDouble() }.toFloat()
        val arousal = (strength / (strength + 4f) * 0.8f +
            exclamations * 0.12f + capsWords * 0.15f + boosters * 0.08f).coerceIn(0f, 1f)
        return Score(compound, arousal)
    }

    /** How much an intensifier at [i] changes a word of valence [v], or null if it isn't one. */
    private fun boosterScalar(lower: List<String>, i: Int, v: Float): Float? {
        val w = lower[i]
        val twoWord = if (i + 1 < lower.size) "$w ${lower[i + 1]}" else w
        val delta = BOOSTERS[w] ?: BOOSTERS[twoWord] ?: return null
        return if (v < 0) -delta else delta
    }

    private fun String.isAllCaps() = length > 1 && any { it.isLetter() } && this == uppercase()

    companion object {
        /** Reads "word<TAB>score" lines (assets/vader_lexicon.txt). */
        fun load(input: InputStream): Sentiment = Sentiment(
            input.bufferedReader().useLines { lines ->
                lines.mapNotNull { line ->
                    val parts = line.split('\t')
                    parts.getOrNull(1)?.toFloatOrNull()?.let { parts[0] to it }
                }.toMap()
            }
        )

        private const val ALPHA = 15f
        private const val CAPS_INCREASE = 0.733f
        private const val NEGATION_SCALAR = -0.74f
        private const val INCREASE = 0.293f
        private const val DECREASE = -0.293f
        private val PUNCTUATION = ".,!?;:\"()[]{}…".toCharArray()

        private val BOOSTERS: Map<String, Float> = listOf(
            "absolutely", "amazingly", "awfully", "completely", "considerably", "decidedly", "deeply",
            "enormously", "entirely", "especially", "exceptionally", "extremely", "fabulously", "fully",
            "greatly", "hella", "highly", "hugely", "incredibly", "intensely", "majorly", "more", "most",
            "particularly", "purely", "quite", "really", "remarkably", "so", "substantially", "super",
            "thoroughly", "totally", "tremendously", "unbelievably", "unusually", "utterly", "very",
        ).associateWith { INCREASE } + listOf(
            "almost", "barely", "hardly", "kind of", "kinda", "kindof", "less", "little", "marginally",
            "occasionally", "partly", "scarcely", "slightly", "somewhat", "sort of", "sorta", "sortof",
        ).associateWith { DECREASE }

        private val NEGATIONS = setOf(
            "aint", "ain't", "arent", "aren't", "cannot", "cant", "can't", "couldnt", "couldn't",
            "didnt", "didn't", "doesnt", "doesn't", "dont", "don't", "hadnt", "hadn't", "hasnt", "hasn't",
            "havent", "haven't", "isnt", "isn't", "never", "no", "none", "nope", "nor", "not", "nothing",
            "nowhere", "shouldnt", "shouldn't", "wasnt", "wasn't", "werent", "weren't", "without",
            "wont", "won't", "wouldnt", "wouldn't", "rarely", "seldom",
        )
    }
}
