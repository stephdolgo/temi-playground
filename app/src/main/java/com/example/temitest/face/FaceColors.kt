package com.example.temitest.face

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import android.graphics.Color as AndroidColor

/**
 * Blush timing: a new blush waits this long before appearing (brief faces don't blush), fades in,
 * and when it goes away lingers then fades out, so it doesn't bounce between faces.
 */
const val BLUSH_APPEAR_DELAY_MS = 800L
const val BLUSH_LINGER_MS = 1_500L
const val BLUSH_FADE_IN_MS = 900
const val BLUSH_FADE_OUT_MS = 1_200

/** Extra blush opacity right after a compliment (fades over a few seconds). */
const val BLUSH_COMPLIMENT_EXTRA = 0.3f

/** Blush opacity over the background. */
const val BLUSH_ALPHA = 0.6f

/** Blush lines: Overlay blend like the freckles but stronger, so they come out a deep shade of the background. */
const val BLUSH_LINES_ALPHA = 0.8f

/** Older Android (temi) can't do Overlay: blush lines are tinted a dark shade of the background instead. */
const val BLUSH_LINES_FALLBACK_ALPHA = 0.6f
private const val BLUSH_LINES_FALLBACK_EXTRA_SATURATION = 0.25f
private const val BLUSH_LINES_FALLBACK_DARKEN = 0.45f

/**
 * Freckles blend into the background like Photoshop's "Overlay" (Android 10+): they come out as
 * a deeper shade of whatever the background is. [FRECKLES_ALPHA] is how strong that is.
 */
const val FRECKLES_ALPHA = 0.5f

/** Older Android (temi runs 6) can't do Overlay: freckles are tinted a darker shade of the background instead. */
const val FRECKLES_FALLBACK_ALPHA = 0.35f
private const val FRECKLES_FALLBACK_EXTRA_SATURATION = 0.2f
private const val FRECKLES_FALLBACK_DARKEN = 0.6f

/** How much more saturated (0–1 added) and how much darker (multiplier) the blush is than the background. */
private const val BLUSH_EXTRA_SATURATION = 0.45f
private const val BLUSH_DARKEN = 0.85f

/**
 * Screen background behind the face. Every color decision goes through here.
 *
 * Today it's one steady orange (FACE_BACKGROUND). To switch to a few fixed alert colors later,
 * replace the body with something like:
 *
 *   enum class Alert(val color: Color) {
 *       CALM(Color(0xFFB4FFA9)), ATTENTION(Color(0xFFFFE75C)), ALERT(Color(0xFFFF6B6B))
 *   }
 *   fun backgroundFor(expression: Expression): Color = when (expression) {
 *       Expression.SURPRISE, Expression.UNSURE -> Alert.ATTENTION.color
 *       else -> Alert.CALM.color
 *   }
 */
fun backgroundFor(expression: Expression): Color =
    if (PER_EXPRESSION_COLORS) expressionColor(expression) else FACE_BACKGROUND

/** One steady background colour for every expression (Steph: "stick with the orange"). */
val FACE_BACKGROUND = Color(0xFFFFAE55)

/** Waking up: green, blending into the orange as the face becomes active ("hey, I'm active"). */
val WAKE_BACKGROUND = Color(0xFFB4FFA9)

/** Resting / standby (eyes closed after a quiet while): blue. */
val SLEEP_BACKGROUND = Color(0xFF9FD3FF)

/** How long the background takes to blend from one colour to the next. */
const val BACKGROUND_BLEND_MS = 1_200

/** The screen's background right now: green while waking up, blue while resting, else orange. */
fun screenBackground(expression: Expression, waking: Boolean): Color = when {
    waking -> WAKE_BACKGROUND
    expression == Expression.RESTFUL -> SLEEP_BACKGROUND
    else -> backgroundFor(expression)
}

/** Set true to go back to a different background per expression (the colours below). */
const val PER_EXPRESSION_COLORS = false

private fun expressionColor(expression: Expression): Color = when (expression) {
    Expression.CHEEKY -> Color(0xFFFFCAF5)
    Expression.HAPPY -> Color(0xFFFFAE55)
    Expression.INQUISITIVE -> Color(0xFFB4FFA9)
    Expression.NERDY -> Color(0xFF5AFBFF)
    Expression.SURPRISE -> Color(0xFFFFE75C)
    Expression.UNSURE -> Color(0xFF57BFFF)
    Expression.POUTY -> Color(0xFFC9B8FF) // soft lavender (Steph: keep for now)
    Expression.RESTFUL -> Color(0xFFFFCAF5) // same as the idle face: resting, not a mood
}

/** Freckle colour where Overlay isn't available: same hue as the background, deeper and darker. */
fun frecklesFallbackFor(background: Color): Color {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(background.toArgb(), hsv)
    hsv[1] = (hsv[1] + FRECKLES_FALLBACK_EXTRA_SATURATION).coerceAtMost(1f)
    hsv[2] = hsv[2] * FRECKLES_FALLBACK_DARKEN
    return Color(AndroidColor.HSVToColor(hsv)).copy(alpha = FRECKLES_FALLBACK_ALPHA)
}

/** Blush-line colour where Overlay isn't available: same hue as the background, much darker. */
fun blushLinesFallbackFor(background: Color): Color {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(background.toArgb(), hsv)
    hsv[1] = (hsv[1] + BLUSH_LINES_FALLBACK_EXTRA_SATURATION).coerceAtMost(1f)
    hsv[2] = hsv[2] * BLUSH_LINES_FALLBACK_DARKEN
    return Color(AndroidColor.HSVToColor(hsv)).copy(alpha = BLUSH_LINES_FALLBACK_ALPHA)
}

/** Blush: the background's hue, more saturated and a bit darker, so it reads as colour, not grey. */
fun blushFor(background: Color, complimentBoost: Float = 0f): Color {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(background.toArgb(), hsv)
    hsv[1] = (hsv[1] + BLUSH_EXTRA_SATURATION).coerceAtMost(1f)
    hsv[2] = hsv[2] * BLUSH_DARKEN
    val alpha = (BLUSH_ALPHA + complimentBoost * BLUSH_COMPLIMENT_EXTRA).coerceAtMost(0.95f)
    return Color(AndroidColor.HSVToColor(hsv)).copy(alpha = alpha)
}
