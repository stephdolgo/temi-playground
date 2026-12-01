package com.example.temitest.face

/*
 * FACE LAYOUT, from Steph's guidelines. Everything is measured in E = the width of an open eye.
 *
 *   line 1  hair top ............ 0.62 E above the eye line
 *   line 2  brows / hair bottom . 0.34 E above the eye line
 *   line 3  eye line ............ eye centres, 1.0 E either side of the middle
 *   line 4  nose ................ 0.20 E below the eye line (nudged up from 0.29: cuter, squashed)
 *   line 5  mouth ............... 0.67 E below the eye line
 *   blush: 0.30 E further out than each eye and 0.30 E below it, tucked under the eye
 *
 * Line width: every part is drawn at the art's own scale, so all lines are the same weight on
 * screen (24 art units). Don't give a part with lines a scale other than 1: FaceStrokeTest checks it.
 *
 * The whole face (line 1 down to the mouth) is centred in the face box.
 */

/** The face is laid out in a 16:9 box, centred on the screen. */
const val FACE_ASPECT = 16f / 9f

/** How wide an open eye (E) is, as a fraction of the face box width. Bigger = bigger face. */
const val EYE_WIDTH_FRACTION = 0.21f

/** An open eye is 430 art units wide, so this is the face box width in art units. */
const val ART_UNITS_PER_FACE_WIDTH = 430f / EYE_WIDTH_FRACTION

/** E as a fraction of the box width (x) and of the box height (y). */
const val E_X = EYE_WIDTH_FRACTION
const val E_Y = EYE_WIDTH_FRACTION * FACE_ASPECT

/** Where the guidelines are, in E from the eye line (negative = above). */
const val LINE_HAIR_TOP = -0.62f
const val LINE_BROWS = -0.34f
const val LINE_NOSE = 0.20f
const val LINE_MOUTH = 0.67f

/** The eye line's position before centring (centring moves the whole face anyway). */
private const val EYE_LINE = 0.40f

/** Guideline y in the face box (before centring), for a value in E from the eye line. */
fun lineY(e: Float) = EYE_LINE + e * E_Y

/**
 * Where a part's centre sits in the face box:
 * [x], [y] as fractions (0,0 = top-left, 1,1 = bottom-right). [scale] resizes just this layer.
 */
data class Spot(val x: Float, val y: Float, val scale: Float = 1f) {
    fun forSide(side: Side) = if (side == Side.LEFT) this else copy(x = 1f - x)
    fun moved(dx: Float = 0f, dy: Float = 0f) = copy(x = x + dx, y = y + dy)
}

/** Eye centres: 1.0 E either side of the middle. */
private const val EYE_X = 0.5f - 1.0f * E_X

/**
 * All positions, from the guidelines above. Paired layers list the LEFT side (as you look at
 * the screen); the right is mirrored. Brows and hair y are worked out in FaceLayout.kt.
 */
val FACE_PLACEMENT: Map<LayerType, Spot> = mapOf(
    LayerType.EARS to Spot(EYE_X - 0.8f * E_X, lineY(0f)),
    LayerType.BLUSH to Spot(EYE_X - 0.30f * E_X, lineY(0.30f)),        // tucked under the eye
    LayerType.BLUSH_LINES to Spot(EYE_X - 0.45f * E_X, lineY(0.36f)),  // toward the outer cheek, spacing as drawn
    LayerType.FRECKLES to Spot(EYE_X + 0.03f * E_X, lineY(0.40f)),     // just under the eye, nose side of the blush
    LayerType.MOLE to Spot(0.5f + 0.75f * E_X, lineY(0.55f)),          // unused: see MOLE_SPOTS
    LayerType.CRINKLES to Spot(EYE_X - 0.62f * E_X, lineY(0.10f)),     // outer eye corners
    LayerType.BROWS to Spot(EYE_X, lineY(LINE_BROWS)),                  // on line 2 (raised for tall eyes)
    LayerType.HAIR to Spot(0.5f, lineY(LINE_HAIR_TOP)),                 // y = TOP of the hair, on line 1; full size, hangs past line 2
    LayerType.EYES to Spot(EYE_X, lineY(0f)),
    LayerType.NOSE to Spot(0.5f, lineY(LINE_NOSE)),
    LayerType.MOUTH to Spot(0.5f, lineY(LINE_MOUTH)),
    LayerType.GLASSES to Spot(0.505f, lineY(0f)),                       // lenses over the eyes
)

/**
 * Where the mole can go (picked in Customize > Sprinkles). Add more entries to add spots.
 * BY_EYE is a fixed spot; BY_MOUTH follows the mouth (see FaceLayout.kt), because some mouths
 * slide sideways.
 */
enum class MoleSpot(val label: String) { BY_EYE("by eye"), BY_MOUTH("by mouth") }

/** By the eye: just off the right eye's outer-lower corner, on the top edge of the blush. */
val MOLE_BY_EYE = Spot((1f - EYE_X) + 0.56f * E_X, lineY(0.10f))

/** By the mouth: beside a mouth corner toward the cheek, this far out from the corner and up (in E)… */
const val MOLE_BY_MOUTH_DX = 0.10f
const val MOLE_BY_MOUTH_DY = -0.12f
/** …but never closer than this to the face's centre line (no moles in the middle of the face). */
const val MOLE_MIN_FROM_CENTER_E = 0.65f

/** Blush spots by style: the circle sits centred under the eye (with the freckles); others use FACE_PLACEMENT. */
val BLUSH_SPOTS: Map<String, Spot> = mapOf(
    "circle" to Spot(EYE_X, lineY(0.40f)),
)

/** Smallest gap between a brow and the top of the eye under it (fraction of the face height). */
const val BROW_GAP = 0.02f

/** Smallest gap between the nose and the mouth (fraction of the face height). */
const val MOUTH_GAP = 0.015f

/** Hair stays this far above glasses (fraction of the face height). */
const val HAIR_GAP = 0.02f

/** For centring the face: the face ends this far below the mouth line, in E. */
const val MOUTH_SLOT_HALF_E = 0.2f

/**
 * Each time an expression shows, its mouth goes centre (MOUTH_CENTER_CHANCE) or a bit left or
 * right (offset ±MOUTH_SIDE_OFFSET), cute and silly. Mouths drawn for one side (tasty_left/right)
 * and mouths with their own offset keep it.
 */
const val MOUTH_CENTER_CHANCE = 0.5f
const val MOUTH_SIDE_OFFSET = 0.5f

/** The furthest the mouth slides sideways (offset = ±1), as a fraction of the face width. */
const val MOUTH_MAX_OFFSET = 0.12f

/** Winks are arcs: drawn a little above an open eye's centre, same x. */
const val CLOSED_EYE_OFFSET_X = 0f
const val CLOSED_EYE_OFFSET_Y = -0.1f * E_Y

/**
 * Closed eyes with an eye-orbit line above them (closedup, closeddown) are taller, so they sit a
 * little lower to keep the orbit line clear of the brows.
 */
val CLOSED_EYE_OFFSETS_Y: Map<String, Float> = mapOf(
    "closedup" to 0.04f * E_Y,
    "closeddown" to 0.04f * E_Y,
)
