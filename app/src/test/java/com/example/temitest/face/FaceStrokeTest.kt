package com.example.temitest.face

import com.example.temitest.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/**
 * Steph's rule: every line on the face has the same weight as the open eyes and the mouth.
 * The only lines allowed to differ are eye-orbit lines (closed eyes, winks, crinkles), which keep
 * whatever weight they were drawn with relative to the open eye.
 *
 * On screen, a line is (stroke width in the art) × (the scale the part is drawn at), so this
 * checks every part drawn for every expression and look.
 */
class FaceStrokeTest {

    private val idToName = R.drawable::class.java.fields.associate { it.getInt(null) to it.name }

    /** Stroke widths used in a drawable (art units); empty for filled shapes like blush or freckles. */
    private fun strokes(res: Int): Set<Float> {
        val xml = File("src/main/res/drawable/${idToName.getValue(res)}.xml").readText()
        return Regex("android:strokeWidth=\"([0-9.]+)\"").findAll(xml).map { it.groupValues[1].toFloat() }.toSet()
    }

    private fun isEyeOrbit(name: String) =
        name.startsWith("face_crinkles_") || (name.startsWith("face_eyes_") && name.endsWith("eye"))

    @Test
    fun allLinesMatchTheOpenEyesAndMouth() {
        val reference = strokes(FaceAssets.openEye("neutral", Gaze.CENTER)!!).single()
        val mouthStroke = strokes(FaceAssets.single(LayerType.MOUTH, "smile")!!).single()
        assertEquals("open eye and mouth should match", reference, mouthStroke, 0.01f)

        val problems = mutableSetOf<String>()
        var checked = 0
        for (expression in Expression.entries) for (nose in FaceAssets.names(LayerType.NOSE) + null)
            for (hair in FaceAssets.names(LayerType.HAIR) + null) {
                val identity = FaceIdentity(nose = nose, hair = hair, freckles = "dots", mole = "dot")
                for (sprite in sprites(expression.parts, identity, Gaze.CENTER, blinking = false, yawn = 0f)) {
                    val name = idToName.getValue(sprite.res)
                    for (art in strokes(sprite.res)) {
                        checked++
                        val onScreen = art * sprite.spot.scale
                        // Eye-orbit lines keep their drawn weight (art ratio); everything else matches.
                        val expected = if (isEyeOrbit(name)) art else reference
                        if (abs(onScreen - expected) > expected * 0.05f) {
                            problems += "$name: line $onScreen, expected $expected (scale ${sprite.spot.scale})"
                        }
                    }
                }
            }
        println("FaceStrokeTest: $checked lines checked, reference $reference art units")
        assertTrue("nothing checked", checked > 100)
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }
}
