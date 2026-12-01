package com.example.temitest.face

import kotlin.math.abs

/** What mimic mode wants the face to show: an expression, optionally with replaced eyes (left, right). */
data class MimicTarget(val expression: Expression, val eyes: Pair<String, String>? = null)

/**
 * Mimic mode: copies the person's face from camera data, like a mirror.
 * Feed it every camera frame with [update]; it returns a new target only once that target has
 * held steady for [STEADY_MS] (so it doesn't flicker), otherwise null.
 *
 * Probabilities are 0–1 (null = unknown). [headTilt] is the head roll in degrees.
 * Thresholds are the constants below; tweak freely.
 */
class Mimic(private val idle: Expression) {

    private var candidate: MimicTarget? = null
    private var candidateSince = 0L
    private var shown: MimicTarget? = null
    private var bothClosedSince = 0L

    fun update(smiling: Float?, leftEyeOpen: Float?, rightEyeOpen: Float?, headTilt: Float?, now: Long): MimicTarget? {
        val left = leftEyeOpen ?: 1f    // the person's own left eye
        val right = rightEyeOpen ?: 1f
        val bothClosed = left < EYE_CLOSED && right < EYE_CLOSED
        if (!bothClosed) bothClosedSince = 0L else if (bothClosedSince == 0L) bothClosedSince = now

        // Like a mirror: the person's left eye is on the left of the screen as they look at it.
        val target = when {
            left < EYE_CLOSED && right > EYE_OPEN -> MimicTarget(idle, eyes = "wink" to "neutral")
            right < EYE_CLOSED && left > EYE_OPEN -> MimicTarget(idle, eyes = "neutral" to "wink")
            bothClosed && now - bothClosedSince > CLOSED_MS -> MimicTarget(idle, eyes = "closeddown" to "closeddown")
            (smiling ?: 0f) > SMILE -> MimicTarget(Expression.HAPPY)
            abs(headTilt ?: 0f) > HEAD_TILT_DEGREES -> MimicTarget(Expression.INQUISITIVE)
            else -> MimicTarget(idle, eyes = "neutral" to "neutral")
        }

        if (target != candidate) {
            candidate = target
            candidateSince = now
            return null
        }
        if (now - candidateSince < STEADY_MS || target == shown) return null
        shown = target
        return target
    }

    /** Forget the current state (call when the person leaves or mimic is switched off). */
    fun reset() {
        candidate = null
        shown = null
        bothClosedSince = 0L
    }

    private companion object {
        const val SMILE = 0.7f
        const val EYE_CLOSED = 0.3f
        const val EYE_OPEN = 0.6f
        const val CLOSED_MS = 500L           // both eyes shut this long = closed, not a blink
        const val HEAD_TILT_DEGREES = 15f
        const val STEADY_MS = 250L           // a change must hold this long before it shows
    }
}
