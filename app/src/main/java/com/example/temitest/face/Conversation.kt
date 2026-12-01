package com.example.temitest.face

/**
 * Turns something heard into a reaction. In order:
 *  0. Requests.kt: things temi is asked to do ("can you yawn?", "wink", "look left").
 *  1. ReactionRules.kt overrides for specific words (cute → duckface, tired → yawn, …).
 *  2. Conversation cues: laughter → cheeky, greetings / temi's name → happy, questions → curious.
 *  3. Sentiment of the whole sentence nudges the Mood; the mood then picks the face.
 * Compliments (positive and about "you") also make the blush stronger for a while.
 */
class Conversation(private val sentiment: Sentiment) {

    enum class Cue { NONE, REQUEST, OVERRIDE, LAUGH, GREETING, QUESTION }

    /** Everything decided about one sentence (also shown in the debug overlay). */
    data class Heard(
        val text: String,
        val score: Sentiment.Score,
        val cue: Cue,
        /** A face to show right away (for [holdMs]), or null to let the mood decide. */
        val expression: Expression? = null,
        val mouth: Mouth? = null,
        val holdMs: Long = 0,
        val yawn: Boolean = false,
        val dValence: Float = 0f,
        val dArousal: Float = 0f,
        val compliment: Boolean = false,
        /** Something temi was asked to do ("can you yawn?"); FaceState does it. */
        val request: Request? = null,
    )

    fun analyze(text: String): Heard {
        val score = sentiment.score(text)
        val lower = text.lowercase().trim()
        // Every sentence moves the mood by its sentiment; cues add their own nudge on top.
        val dv = score.compound * SENTIMENT_TO_VALENCE
        val da = score.arousal * SENTIMENT_TO_AROUSAL
        val compliment = score.compound >= COMPLIMENT_MIN && YOU.containsMatchIn(lower)

        // A request ("can you wink?", "do a surprised face") is done, not just read as a question.
        requestFor(text)?.let { req ->
            return Heard(text, score, Cue.REQUEST, request = req, dValence = dv, dArousal = da, compliment = compliment)
        }
        reactionFor(text)?.takeUnless { disagrees(it, score) }?.let { r ->
            return Heard(text, score, Cue.OVERRIDE, r.expression.takeUnless { r.yawn }, r.mouth, r.holdMs, r.yawn, dv, da, compliment)
        }
        return when {
            LAUGH.containsMatchIn(lower) ->
                Heard(text, score, Cue.LAUGH, Expression.CHEEKY, Mouth("cheeky"), CUE_HOLD_MS, dValence = dv + 0.3f, dArousal = da + 0.35f, compliment = compliment)
            GREETING.containsMatchIn(lower) ->
                Heard(text, score, Cue.GREETING, Expression.HAPPY, null, CUE_HOLD_MS, dValence = dv + 0.25f, dArousal = da + 0.15f, compliment = compliment)
            lower.endsWith("?") || QUESTION_START.containsMatchIn(lower) ->
                Heard(text, score, Cue.QUESTION, Expression.INQUISITIVE, null, CUE_HOLD_MS, dValence = dv, dArousal = da + 0.15f, compliment = compliment)
            // No cue: the sentence still gets its own face right away (judged on its own), so a
            // negative remark after a happy one is visible; then the longer-running mood takes over.
            else -> Mood().apply { nudge(dv, da) }.face().let { f ->
                Heard(text, score, Cue.NONE, f?.expression, f?.mouth, if (f != null) CUE_HOLD_MS else 0, dValence = dv, dArousal = da, compliment = compliment)
            }
        }
    }

    /**
     * A keyword's happy or sulky face is skipped when the whole sentence means the opposite:
     * "I don't love you", "you're cute but annoying". Neutral reactions (curious, surprised,
     * nerdy, yawn) always apply.
     */
    private fun disagrees(r: Reaction, score: Sentiment.Score): Boolean = when (r.expression) {
        Expression.HAPPY, Expression.CHEEKY -> !r.yawn && score.compound < -DISAGREE
        Expression.POUTY -> score.compound > DISAGREE
        else -> false
    }

    companion object {
        /** A sentence at least this far the other way overrules a keyword's face. */
        const val DISAGREE = 0.05f
        /** How strongly a sentence's sentiment moves the mood. */
        const val SENTIMENT_TO_VALENCE = 0.7f
        const val SENTIMENT_TO_AROUSAL = 0.6f
        /** How long a cue's face shows before the mood takes over again. */
        const val CUE_HOLD_MS = 2_500L
        /** A positive sentence about "you" this positive counts as a compliment (blush). */
        const val COMPLIMENT_MIN = 0.3f

        private val LAUGH = Regex("\\b(ha(ha)+h?|he(he)+|hihi+|lol+|lmao+|rofl)\\b")
        private val GREETING = Regex("\\b(hi|hello|hey|hiya|good morning|good afternoon|good evening|temi)\\b")
        private val QUESTION_START = Regex(
            "^(why|what|how|where|who|when|which|do you|did you|are you|can you|could you|will you|would you|is it|is that|have you)\\b"
        )
        private val YOU = Regex("\\b(you|you're|youre|your|ur|u)\\b")
    }
}
