package com.example.temitest.sound

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class BabbleTest {

    @Test
    fun rendersTheRightNumberOfSyllables() {
        val (samples, starts) = BabbleSynth.render(5, Voice.HAPPY, Random(1))
        assertEquals(5, starts.size)
        val perSyllable = Voice.HAPPY.syllableMs * BabbleSynth.SAMPLE_RATE / 1000 + Voice.HAPPY.gapMs * BabbleSynth.SAMPLE_RATE / 1000
        assertEquals(5 * perSyllable, samples.size)
    }

    @Test
    fun isAudibleButNeverClips() {
        val (samples, _) = BabbleSynth.render(6, Voice.EXCITED, Random(2))
        val peak = samples.maxOf { abs(it.toInt()) }
        assertTrue("too quiet: $peak", peak > Short.MAX_VALUE * 0.2)
        assertTrue("clips: $peak", peak < Short.MAX_VALUE)
    }

    @Test
    fun replyLengthFollowsWhatWasSaid() {
        val r = Random(3)
        assertTrue(BabbleSynth.syllablesFor("hi", r) in 2..3)
        assertTrue(BabbleSynth.syllablesFor("what are you doing today my little friend", r) in 6..9)
        assertEquals(9, BabbleSynth.syllablesFor("one two three four five six seven eight nine ten eleven twelve", r))
    }

    @Test
    fun moodsSoundDifferent() {
        assertTrue(Voice.HAPPY.pitchHz > Voice.SULKY.pitchHz)
        assertTrue(Voice.QUESTION.endTurn > 0 && Voice.SULKY.endTurn < 0)
        assertTrue(Voice.SLEEPY.syllableMs > Voice.EXCITED.syllableMs)
    }
}
