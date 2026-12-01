package com.example.temitest.face

import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Constraints
import kotlin.math.abs
import kotlin.math.roundToInt

/** How a part is coloured: line art as drawn, or tinted/faded for blush, marks and freckles. */
internal enum class Ink { LINE, BLUSH, BLUSH_LINES, FRECKLES }

/** One part to draw: which drawable, where, and how. */
internal data class Sprite(
    @param:DrawableRes val res: Int,
    val spot: Spot,
    val mirror: Boolean = false,
    val ink: Ink = Ink.LINE,
    val squash: Boolean = false,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
)

/** Height of a part as a fraction of the face box height. */
private fun heightOf(res: Int, scale: Float = 1f) =
    FaceAssets.artSize(res).second / ART_UNITS_PER_FACE_WIDTH * FACE_ASPECT * scale

/** Half the height of the eye slot on a side: at least a neutral open eye, taller for round eyes. */
private fun eyeHalfHeight(style: String?): Float {
    val neutral = FaceAssets.openEye("neutral", Gaze.CENTER)?.let { heightOf(it) } ?: 0f
    val own = style?.takeUnless { FaceAssets.isClosedEye(it) }?.let { FaceAssets.openEye(it, Gaze.CENTER) }
        ?.let { heightOf(it) } ?: 0f
    return maxOf(neutral, own) / 2
}

/**
 * A brow (drawable, mirrored?) and its centre y: on guideline 2, or higher if the eye under it is
 * tall (round eyes), keeping at least [BROW_GAP] above the eye.
 */
private fun browCenterY(parts: ExpressionParts, side: Side, extraLift: Float = 0f): Pair<Pair<Int, Boolean>, Float>? {
    if (parts.glasses != null) return null // glasses are busy enough: no brows with them
    val name = (if (side == Side.LEFT) parts.browLeft else parts.browRight) ?: return null
    val brow = FaceAssets.sided(LayerType.BROWS, name, side) ?: return null
    val eyeStyle = if (side == Side.LEFT) parts.eyeLeft else parts.eyeRight
    val eyeTop = FACE_PLACEMENT.getValue(LayerType.EYES).y - eyeHalfHeight(eyeStyle)
    val onLine = FACE_PLACEMENT.getValue(LayerType.BROWS).y
    val clearOfEye = eyeTop - BROW_GAP - heightOf(brow.first) / 2
    return brow to (minOf(onLine, clearOfEye) - parts.browLift - extraLift)
}

/** Where the mole goes: a fixed spot by the eye, or just above the end of the current mouth that has room. */
private fun moleSpot(spot: MoleSpot, parts: ExpressionParts, mouthY: Float): Spot = when (spot) {
    MoleSpot.BY_EYE -> MOLE_BY_EYE
    MoleSpot.BY_MOUTH -> {
        val mouth = FACE_PLACEMENT.getValue(LayerType.MOUTH)
        val res = parts.mouth?.let { FaceAssets.single(LayerType.MOUTH, it.name) }
        val halfWidth = res?.let { FaceAssets.artSize(it).first / ART_UNITS_PER_FACE_WIDTH / 2 } ?: 0.1f
        val offset = parts.mouth?.offset ?: 0f
        val center = mouth.x + offset * MOUTH_MAX_OFFSET
        // Beside the left corner, or the right one when the mouth has slid left (room there),
        // pushed out toward the cheek and never near the centre line.
        val side = if (offset < 0f) 1f else -1f
        val corner = center + side * halfWidth
        val outFromMiddle = maxOf(abs(corner - 0.5f) + MOLE_BY_MOUTH_DX * E_X, MOLE_MIN_FROM_CENTER_E * E_X)
        Spot(0.5f + side * outFromMiddle, mouthY + MOLE_BY_MOUTH_DY * E_Y)
    }
}

/** How far the face is moved down to centre line 1 → just below the mouth in the box. */
internal fun centringShift(): Float {
    val top = lineY(LINE_HAIR_TOP)
    val bottom = lineY(LINE_MOUTH + MOUTH_SLOT_HALF_E)
    return 0.5f - (top + bottom) / 2
}

/** The five guidelines (y in the face box, after centring), for the debug overlay. */
internal fun guidelineYs(): List<Float> =
    listOf(LINE_HAIR_TOP, LINE_BROWS, 0f, LINE_NOSE, LINE_MOUTH).map { lineY(it) + centringShift() }

/**
 * Everything to draw, back to front (internal so tests can check the layout).
 *
 * Layout follows Steph's guidelines (FacePlacement.kt): hair top on line 1, brows on line 2,
 * eyes on line 3, nose on line 4, mouth on line 5. The block from line 1 to just below the
 * mouth is centred in the box, so the face doesn't move when the expression or hair changes.
 * With glasses, the hair moves up to clear the frames.
 */
internal fun sprites(parts: ExpressionParts, identity: FaceIdentity, gaze: Gaze, blinking: Boolean, yawn: Float): List<Sprite> {
    val hairSpot = FACE_PLACEMENT.getValue(LayerType.HAIR)
    val hairRes = identity.hair?.let { FaceAssets.single(LayerType.HAIR, it) }
    val hairHeight = hairRes?.let { heightOf(it, hairSpot.scale) } ?: 0f
    var hairCenterY = hairSpot.y + hairHeight / 2 // hair hangs from line 1
    parts.glasses?.let { FaceAssets.single(LayerType.GLASSES, it) }?.let { glasses ->
        val g = FACE_PLACEMENT.getValue(LayerType.GLASSES)
        val glassesTop = g.y - heightOf(glasses, g.scale) / 2
        hairCenterY = minOf(hairCenterY, glassesTop - HAIR_GAP - hairHeight / 2)
    }
    // The mouth sits on line 5, but drops just enough to clear a tall nose (e.g. triangle + "ooh").
    val noseRes = identity.nose?.let { FaceAssets.single(LayerType.NOSE, it) }
    val mouthRes = parts.mouth?.let { FaceAssets.single(LayerType.MOUTH, it.name) }
    val mouthSpot = FACE_PLACEMENT.getValue(LayerType.MOUTH)
    val mouthY = if (noseRes != null && mouthRes != null) {
        val noseBottom = FACE_PLACEMENT.getValue(LayerType.NOSE).y + heightOf(noseRes) / 2
        maxOf(mouthSpot.y, noseBottom + MOUTH_GAP + heightOf(mouthRes) / 2)
    } else mouthSpot.y

    val shift = centringShift()

    return buildList {
        fun spot(layer: LayerType) = FACE_PLACEMENT.getValue(layer)

        fun paired(layer: LayerType, name: String?, ink: Ink = Ink.LINE) {
            for (side in Side.entries) {
                val (res, mirror) = FaceAssets.sided(layer, name ?: return, side) ?: continue
                add(Sprite(res, spot(layer).forSide(side), mirror, ink))
            }
        }

        fun single(layer: LayerType, name: String?, at: Spot = spot(layer)) {
            FaceAssets.single(layer, name ?: return)?.let { add(Sprite(it, at)) }
        }

        fun eye(style: String, side: Side) {
            val at = spot(LayerType.EYES).forSide(side)
            val outward = if (side == Side.LEFT) CLOSED_EYE_OFFSET_X else -CLOSED_EYE_OFFSET_X
            fun closedAt(closedStyle: String) =
                at.moved(dx = outward, dy = CLOSED_EYE_OFFSETS_Y[closedStyle] ?: CLOSED_EYE_OFFSET_Y)
            when {
                FaceAssets.isClosedEye(style) ->
                    FaceAssets.closedEye(style, side)?.let { (res, mirror) -> add(Sprite(res, closedAt(style), mirror)) }
                blinking && parts.blinks -> {
                    val closed = FaceAssets.closedEye(BLINK_EYE_STYLE, side)
                    if (closed != null) add(Sprite(closed.first, closedAt(BLINK_EYE_STYLE), closed.second))
                    else FaceAssets.openEye(style, gaze)?.let { add(Sprite(it, at, squash = true)) }
                }
                else -> FaceAssets.openEye(style, gaze)?.let { add(Sprite(it, at)) } // never mirrored
            }
        }

        for (layer in LayerType.entries) when (layer) {
            LayerType.EARS -> Unit // no ear art yet
            LayerType.BLUSH -> parts.blush?.let { name ->
                for (side in Side.entries) {
                    val (res, mirror) = FaceAssets.sided(layer, name, side) ?: continue
                    val at = (BLUSH_SPOTS[name] ?: spot(layer)).forSide(side)
                    add(Sprite(res, at, mirror, Ink.BLUSH))
                }
            }
            // One set of blush lines at most (blushLines is a single choice). Freckles sit under the eye, clear of them.
            LayerType.BLUSH_LINES -> paired(layer, parts.blushLines, Ink.BLUSH_LINES)
            // Freckles sit just under the eye; under tall (round) eyes they drop to keep a gap.
            LayerType.FRECKLES -> for (side in Side.entries) {
                val (res, mirror) = FaceAssets.sided(layer, identity.freckles ?: break, side) ?: continue
                val eyeStyle = if (side == Side.LEFT) parts.eyeLeft else parts.eyeRight
                val eyeBottom = FACE_PLACEMENT.getValue(LayerType.EYES).y + eyeHalfHeight(eyeStyle)
                val at = spot(layer).forSide(side)
                val y = maxOf(at.y, eyeBottom + BROW_GAP + heightOf(res, at.scale) / 2)
                add(Sprite(res, at.copy(y = y), mirror, Ink.FRECKLES))
            }
            LayerType.CRINKLES -> paired(layer, parts.crinkles)
            LayerType.MOLE -> identity.mole?.let { name ->
                FaceAssets.single(layer, name)?.let { res -> add(Sprite(res, moleSpot(identity.moleSpot, parts, mouthY))) }
            }
            LayerType.BROWS -> for (side in Side.entries) {
                // A gap above the eyes; lifted a little more while yawning.
                val (brow, y) = browCenterY(parts, side, extraLift = YAWN_BROW_LIFT * yawn) ?: continue
                add(Sprite(brow.first, Spot(spot(layer).forSide(side).x, y), brow.second))
            }
            LayerType.HAIR -> if (hairRes != null) {
                add(Sprite(hairRes, Spot(hairSpot.x, hairCenterY, hairSpot.scale)))
            }
            LayerType.EYES -> {
                parts.eyeLeft?.let { eye(it, Side.LEFT) }
                parts.eyeRight?.let { eye(it, Side.RIGHT) }
            }
            LayerType.NOSE -> single(layer, identity.nose)
            LayerType.MOUTH -> parts.mouth?.let {
                single(layer, it.name, Spot(mouthSpot.x + it.offset * MOUTH_MAX_OFFSET, mouthY))
                // Yawning stretches the mouth open, mostly vertically.
                if (yawn > 0f && isNotEmpty()) {
                    this[lastIndex] = this[lastIndex].copy(
                        scaleX = 1f + (YAWN_MOUTH_SCALE - 1f) * 0.3f * yawn,
                        scaleY = 1f + (YAWN_MOUTH_SCALE - 1f) * yawn,
                    )
                }
            }
            LayerType.GLASSES -> single(layer, parts.glasses)
        }
    }.map { it.copy(spot = it.spot.moved(dy = shift)) } // centre the whole face
}

/** One part, centred on its spot and sized at the shared art scale (ART_UNITS_PER_FACE_WIDTH). */
@Composable
internal fun PartImage(sprite: Sprite, blush: Color, background: Color) {
    // Freckles and blush lines: Overlay blend with the background on Android 10+, a darker tint below that.
    val blended = sprite.ink == Ink.FRECKLES || sprite.ink == Ink.BLUSH_LINES
    val overlay = blended && Build.VERSION.SDK_INT >= 29
    val painter = painterResource(sprite.res)
    val density = LocalDensity.current.density
    Image(
        painter = painter,
        contentDescription = null,
        contentScale = ContentScale.FillBounds,
        colorFilter = when {
            sprite.ink == Ink.BLUSH -> ColorFilter.tint(blush.copy(alpha = 1f))
            sprite.ink == Ink.FRECKLES && !overlay -> ColorFilter.tint(frecklesFallbackFor(background).copy(alpha = 1f))
            sprite.ink == Ink.BLUSH_LINES && !overlay -> ColorFilter.tint(blushLinesFallbackFor(background).copy(alpha = 1f))
            else -> null
        },
        alpha = when (sprite.ink) {
            Ink.LINE -> 1f
            Ink.BLUSH -> blush.alpha
            Ink.BLUSH_LINES -> if (overlay) BLUSH_LINES_ALPHA else BLUSH_LINES_FALLBACK_ALPHA
            Ink.FRECKLES -> if (overlay) FRECKLES_ALPHA else FRECKLES_FALLBACK_ALPHA
        },
        modifier = Modifier
            .layout { measurable, constraints ->
                // Vector intrinsic size is in dp = art units; scale it to the face box.
                val unit = constraints.maxWidth / ART_UNITS_PER_FACE_WIDTH * sprite.spot.scale
                val w = (painter.intrinsicSize.width / density * unit).roundToInt()
                val h = (painter.intrinsicSize.height / density * unit).roundToInt()
                val placeable = measurable.measure(Constraints.fixed(w, h))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.place(
                        x = (constraints.maxWidth * sprite.spot.x).roundToInt() - w / 2,
                        y = (constraints.maxHeight * sprite.spot.y).roundToInt() - h / 2,
                    )
                }
            }
            .graphicsLayer {
                if (overlay) blendMode = BlendMode.Overlay
                if (sprite.mirror) scaleX = -1f
                scaleX *= sprite.scaleX
                scaleY = sprite.scaleY
                if (sprite.scaleY != 1f) transformOrigin = TransformOrigin(0.5f, 0.15f) // yawn opens downward
                if (sprite.squash) scaleY = 0.1f // blink without closed-eye art
            },
    )
}
