package com.example.temitest.face

import com.example.temitest.R
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * Checks the layout from FacePlacement.kt: for every expression with every nose and hair,
 * the main parts must not overlap (brows/eyes, eyes/nose, nose/mouth, eyes/mouth, hair/brows).
 * Hair hangs from line 1 between the brows; like Steph's guideline drawing, its tips may come down
 * between the eyes, so hair vs eyes isn't checked (their boxes touch, the strokes don't).
 */
class FaceLayoutTest {

    private val idToName = R.drawable::class.java.fields.associate { it.getInt(null) to it.name }

    /** Art size (viewport) of a vector drawable, read from its XML. */
    private fun artSize(res: Int): Pair<Float, Float> {
        val xml = File("src/main/res/drawable/${idToName.getValue(res)}.xml").readText()
        fun attr(name: String) = Regex("android:$name=\"([0-9.]+)\"").find(xml)!!.groupValues[1].toFloat()
        return attr("viewportWidth") to attr("viewportHeight")
    }

    private data class Box(val layer: LayerType, val left: Float, val top: Float, val right: Float, val bottom: Float) {
        fun overlaps(o: Box, slack: Float) =
            left < o.right - slack && o.left < right - slack && top < o.bottom - slack && o.top < bottom - slack
    }

    /** Boxes in face-width units (the face box is 1 wide, 9/16 tall). */
    private fun boxes(parts: ExpressionParts, identity: FaceIdentity, blinking: Boolean = false): List<Box> {
        return sprites(parts, identity, Gaze.CENTER, blinking = blinking, yawn = 0f).map { s ->
            val (w, h) = artSize(s.res)
            val scale = s.spot.scale / ART_UNITS_PER_FACE_WIDTH
            val cx = s.spot.x
            val cy = s.spot.y / FACE_ASPECT
            val layer = LayerType.entries.first { idToName.getValue(s.res).startsWith(it.prefix) }
            Box(layer, cx - w * scale / 2, cy - h * scale / 2, cx + w * scale / 2, cy + h * scale / 2)
        }
    }

    private val checkedPairs = listOf(
        LayerType.BROWS to LayerType.EYES,
        LayerType.EYES to LayerType.NOSE,
        LayerType.NOSE to LayerType.MOUTH,
        LayerType.EYES to LayerType.MOUTH,
        LayerType.HAIR to LayerType.BROWS,
        LayerType.HAIR to LayerType.GLASSES,
        LayerType.BLUSH to LayerType.NOSE,
        LayerType.BLUSH to LayerType.MOUTH,
        LayerType.FRECKLES to LayerType.EYES,
        LayerType.FRECKLES to LayerType.BLUSH_LINES,
        LayerType.FRECKLES to LayerType.NOSE,
        LayerType.FRECKLES to LayerType.MOUTH,
        LayerType.MOLE to LayerType.FRECKLES,
        LayerType.MOLE to LayerType.MOUTH,
        LayerType.MOLE to LayerType.NOSE,
        LayerType.MOLE to LayerType.EYES,
        LayerType.MOLE to LayerType.BLUSH_LINES,
    )

    @Test
    fun noMolesInTheMiddleOfTheFace() {
        val e = 430f / ART_UNITS_PER_FACE_WIDTH
        for (expression in Expression.entries) for (spot in MoleSpot.entries) {
            val parts = (listOfNotNull(expression.parts.mouth) + expression.parts.mouthAlternates)
                .flatMap { m -> listOf(m, m.copy(offset = -MOUTH_SIDE_OFFSET), m.copy(offset = MOUTH_SIDE_OFFSET)) }
            for (mouth in parts) {
                val mole = boxes(expression.parts.copy(mouth = mouth), FaceIdentity(mole = "dot", moleSpot = spot))
                    .single { it.layer == LayerType.MOLE }
                val fromCenter = abs((mole.left + mole.right) / 2 - 0.5f) / e
                assertTrue("$expression ${mouth.name} $spot: mole ${"%.2f".format(fromCenter)} E from the centre", fromCenter >= 0.5f)
            }
        }
    }

    @Test
    fun onlyOneSetOfBlushLines() {
        for (expression in Expression.entries) for (freckles in listOf(null, "dots")) {
            val all = boxes(expression.parts, FaceIdentity(freckles = freckles))
            assertTrue("$expression: more than one set of blush lines", all.count { it.layer == LayerType.BLUSH_LINES } <= 2)
        }
    }

    @Test
    fun mainPartsDontOverlap() {
        val problems = mutableListOf<String>()
        val noses = FaceAssets.names(LayerType.NOSE)
        val hairs = FaceAssets.names(LayerType.HAIR) + listOf(null)
        assertTrue("no noses found", noses.size >= 5)
        var comparisons = 0
        for (expression in Expression.entries) {
            // Every mouth, at every position it can take (centre, a bit left, a bit right).
            val parts = expression.parts.let { p -> listOfNotNull(p.mouth) + p.mouthAlternates }
                .flatMap { m -> if (m.offset != 0f) listOf(m) else listOf(0f, -MOUTH_SIDE_OFFSET, MOUTH_SIDE_OFFSET).map { m.copy(offset = it) } }
                .map { expression.parts.copy(mouth = it) }
            // Also mid-blink, and with every eye style mimic can show (wink, closed).
            val eyeVariants = listOf("wink" to "neutral", "neutral" to "wink", "closeddown" to "closeddown", "closedup" to "closedup")
            val allParts = parts + eyeVariants.map { (l, r) -> expression.parts.copy(eyeLeft = l, eyeRight = r) }
            for (p in allParts) for (blink in listOf(false, true)) for (nose in noses) for (hair in hairs) {
                val looks = MoleSpot.entries.map { FaceIdentity(nose = nose, hair = hair, freckles = "dots", mole = "dot", moleSpot = it) } +
                    FaceIdentity(nose = nose, hair = hair)
                for (look in looks) {
                val all = boxes(p, look, blink)
                for ((a, b) in checkedPairs) {
                    for (x in all.filter { it.layer == a }) for (y in all.filter { it.layer == b }) {
                        comparisons++
                        // A stroke's width of slack: round caps touching is fine.
                        if (x.overlaps(y, slack = 12f / ART_UNITS_PER_FACE_WIDTH)) {
                            problems += "$expression eyes=${p.eyeLeft}/${p.eyeRight} blink=$blink mouth=${p.mouth?.name} nose=$nose hair=$hair mole=${look.moleSpot}: $a overlaps $b"
                        }
                    }
                }
                }
            }
        }
        println("FaceLayoutTest: $comparisons comparisons, ${problems.distinct().size} problems")
        assertTrue("nothing compared", comparisons > 500)
        assertTrue(problems.distinct().joinToString("\n", limit = 40), problems.isEmpty())
    }
}
