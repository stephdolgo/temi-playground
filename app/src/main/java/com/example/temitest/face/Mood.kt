package com.example.temitest.face

import kotlin.math.abs
import kotlin.math.pow

/**
 * How temi feels right now, the start of a feelings mode. Two numbers:
 * [valence] from -1 (unhappy) to +1 (happy), and [arousal] from 0 (calm) to 1 (excited).
 * What people say nudges them (see Conversation); both drift back to neutral by themselves.
 */
class Mood {
    var valence = 0f
        private set
    var arousal = 0f
        private set

    fun nudge(dValence: Float, dArousal: Float) {
        valence = (valence + dValence).coerceIn(-1f, 1f)
        arousal = (arousal + dArousal).coerceIn(0f, 1f)
    }

    /** Drift back toward neutral: halves every [HALF_LIFE_MS]. */
    fun decay(elapsedMs: Long) {
        val f = 0.5.pow(elapsedMs.toDouble() / HALF_LIFE_MS).toFloat()
        valence *= f
        arousal *= f
    }

    /** The face this mood shows when nothing more specific is happening, or null for the idle face. */
    fun face(): MoodFace? = when {
        valence >= POSITIVE -> when {
            arousal >= EXCITED -> MoodFace(Expression.CHEEKY)                 // giddy
            arousal >= AROUSED -> MoodFace(Expression.HAPPY)                  // happy
            else -> MoodFace(Expression.HAPPY, Mouth("smile"))               // content, soft smile
        }
        valence <= NEGATIVE -> when {
            arousal >= EXCITED -> MoodFace(Expression.SURPRISE)               // alarmed
            arousal >= AROUSED -> MoodFace(Expression.UNSURE)                 // upset
            else -> MoodFace(Expression.POUTY)                                // sulky
        }
        arousal >= EXCITED && abs(valence) < POSITIVE -> MoodFace(Expression.SURPRISE) // just intense
        else -> null
    }

    data class MoodFace(val expression: Expression, val mouth: Mouth? = null)

    companion object {
        /** Mood halves this often, so one comment fades in under a minute. */
        const val HALF_LIFE_MS = 12_000.0
        const val POSITIVE = 0.2f
        const val NEGATIVE = -0.2f
        const val AROUSED = 0.35f
        const val EXCITED = 0.65f
    }
}
