package com.example.temitest.face

/** How the face reacts to something said: an expression for [holdMs], optionally with a specific mouth. */
data class Reaction(val expression: Expression, val holdMs: Long = 3_000, val mouth: Mouth? = null, val yawn: Boolean = false)

/**
 * Words and phrases -> reaction. Checked top to bottom; the first rule with a match wins,
 * so put the more specific rules first. Matching ignores case and only matches whole words
 * ("hello" won't match "othello"). Add words freely.
 */
val REACTION_RULES: List<Pair<List<String>, Reaction>> = listOf(
    listOf("cute", "adorable") to
        Reaction(Expression.CHEEKY, mouth = Mouth("duckface", offset = 0.3f)),
    listOf("tired", "sleepy", "yawn", "bored") to
        Reaction(Expression.CHEEKY, yawn = true),   // plays a yawn instead of changing expression
    listOf("sorry", "sad", "go away", "bad") to
        Reaction(Expression.POUTY),
    listOf("love", "thank you", "thanks", "good job", "hello") to
        Reaction(Expression.HAPPY, mouth = Mouth("tasty_right", offset = 0.5f)),
    listOf("wow", "no way") to
        Reaction(Expression.SURPRISE),
    listOf("math", "science", "robot") to
        Reaction(Expression.NERDY),
    listOf("why", "how", "what") to
        Reaction(Expression.INQUISITIVE),
)

/** The reaction for something heard, or null if no rule matches. */
fun reactionFor(heard: String): Reaction? {
    val text = heard.lowercase()
    return REACTION_RULES.firstOrNull { (phrases, _) ->
        phrases.any { Regex("\\b${Regex.escape(it)}\\b").containsMatchIn(text) }
    }?.second
}
