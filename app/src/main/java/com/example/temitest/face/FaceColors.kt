package com.example.temitest.face

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import android.graphics.Color as AndroidColor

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
 * Today each expression has its own color. To switch to a few fixed alert colors later,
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
fun backgroundFor(expression: Expression): Color = when (expression) {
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
fun blushFor(background: Color): Color {
    val hsv = FloatArray(3)
    AndroidColor.colorToHSV(background.toArgb(), hsv)
    hsv[1] = (hsv[1] + BLUSH_EXTRA_SATURATION).coerceAtMost(1f)
    hsv[2] = hsv[2] * BLUSH_DARKEN
    return Color(AndroidColor.HSVToColor(hsv)).copy(alpha = BLUSH_ALPHA)
}
