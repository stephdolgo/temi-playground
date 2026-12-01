package com.example.temitest.face

import androidx.annotation.DrawableRes
import com.example.temitest.R

/*
 * HOW TO ADD FACE ART
 *
 * 1. Export the part as an SVG, cropped tight, at the same scale as the rest (24 px strokes).
 *    Line art in #191919. Opacity doesn't matter: blush/freckle transparency is set in FaceColors.kt.
 * 2. Name it face_<layer>_<name>.svg (lowercase, underscores, no hyphens) and put it in art/svg/.
 * 3. Run:  python3 tools/svg_to_vector.py
 *    It writes face_<layer>_<name>.xml into res/drawable. The app finds it automatically.
 * Positions are in FacePlacement.kt.
 *
 * NAMES ("left"/"right" always means as you look at the screen)
 *   Eyes with a pupil (gaze = where the PUPIL looks, not which side of the face):
 *                 face_eyes_<style>_center / _left / _right   e.g. face_eyes_neutral_left
 *                 face_eyes_<style>                          one image for any gaze
 *                 Both eyes use the same image, never mirrored, so they look the same way.
 *   Closed eyes and winks (which SIDE of the face, hence "eye" in the suffix):
 *                 face_eyes_<style>_lefteye / _righteye      e.g. face_eyes_wink_lefteye
 *                 Only one side drawn? It's mirrored for the other side.
 *   Brows, blush, blushlines, freckles, crinkles, ears (SIDE of the face):
 *                 face_brows_<name>_left / _right            e.g. face_brows_surprise_left
 *                 face_brows_<name>                          one image, mirrored for the other side
 *   Mouths: face_mouth_<name>. A side in the name (face_mouth_tasty_left) is the side of the
 *                 face it belongs to; Expression.kt slides it there with Mouth(offset).
 *   Single parts: face_nose_<name>, face_hair_<name>, face_mole_<name>, face_glasses_<name>
 *
 * Which parts each expression uses: Expression.kt.
 * Identity traits (nose, hair, freckles, mole) are picked in the Customize panel.
 */
object FaceAssets {

    /** Every drawable whose name starts with "face_", by name. Read once from the generated R class. */
    private val byName: Map<String, Int> by lazy {
        R.drawable::class.java.fields
            .filter { it.name.startsWith("face_") }
            .associate { it.name to it.getInt(null) }
    }

    fun find(name: String): Int? = byName[name]

    private val nameById: Map<Int, String> by lazy { byName.entries.associate { (k, v) -> v to k } }

    /** Art size (width to height, art units) of a drawable, from the generated FaceArtSizes.kt. */
    fun artSize(res: Int): Pair<Float, Float> = FACE_ART_SIZES[nameById[res]] ?: (1f to 1f)

    /** A single part, e.g. single(MOUTH, "smile") -> face_mouth_smile. */
    @DrawableRes
    fun single(layer: LayerType, name: String): Int? = find(layer.prefix + name)

    /**
     * One side of a paired part: name_left / name_right if drawn separately, otherwise the
     * single image (mirrored on the right). Returns the drawable and whether to mirror it.
     */
    fun sided(layer: LayerType, name: String, side: Side): Pair<Int, Boolean>? {
        find("${layer.prefix}${name}_${side.key}")?.let { return it to false }
        return find(layer.prefix + name)?.let { it to (side == Side.RIGHT) }
    }

    /** True for closed-eye styles drawn per side (wink, closedup, closeddown). */
    fun isClosedEye(style: String): Boolean =
        find("face_eyes_${style}_lefteye") != null || find("face_eyes_${style}_righteye") != null

    /** A closed eye for one side, and whether to mirror it. Falls back to the other side's image, mirrored. */
    fun closedEye(style: String, side: Side): Pair<Int, Boolean>? {
        find("face_eyes_${style}_${side.key}eye")?.let { return it to false }
        val other = if (side == Side.LEFT) Side.RIGHT else Side.LEFT
        return find("face_eyes_${style}_${other.key}eye")?.let { it to true }
    }

    /** An open eye for a gaze, falling back to _center, then the unsuffixed image. */
    fun openEye(style: String, gaze: Gaze): Int? {
        val name = "face_eyes_$style"
        return find("${name}_${gaze.key}") ?: find("${name}_center") ?: find(name)
    }

    /** The option names for a layer, e.g. names(NOSE) = [front_rectangle, front_round, …]. */
    fun names(layer: LayerType): List<String> {
        val suffixes = when {
            layer == LayerType.EYES -> listOf("_lefteye", "_righteye") + Gaze.entries.map { "_${it.key}" }
            layer.paired -> Side.entries.map { "_${it.key}" }
            else -> emptyList()
        }
        return byName.keys
            .filter { it.startsWith(layer.prefix) }
            .map { suffixes.fold(it.removePrefix(layer.prefix)) { n, s -> n.removeSuffix(s) } }
            .distinct()
            .sorted()
    }

    /** A drawable to show as this option's thumbnail (left side for pairs). */
    fun thumbnail(layer: LayerType, name: String): Int? =
        if (layer.paired) sided(layer, name, Side.LEFT)?.first else single(layer, name)
}
