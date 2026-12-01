package com.example.temitest.face

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReactionAndMimicTest {

    @Test
    fun reactionsMatchWholeWordsIgnoringCase() {
        assertEquals(Expression.CHEEKY, reactionFor("You're so CUTE")?.expression)
        assertEquals(Expression.HAPPY, reactionFor("thank you temi")?.expression)
        assertEquals(Expression.SURPRISE, reactionFor("no way!")?.expression)
        assertEquals(Expression.POUTY, reactionFor("go away")?.expression)
        assertEquals(Expression.NERDY, reactionFor("do you like math")?.expression)
        assertEquals(Expression.INQUISITIVE, reactionFor("why is the sky blue")?.expression)
        assertNull(reactionFor("othello"))   // "hello" only as a whole word
        assertNull(reactionFor("nice weather"))
    }

    @Test
    fun tiredWordsYawn() {
        assertEquals(true, reactionFor("I'm so sleepy")?.yawn)
        assertEquals(false, reactionFor("wow")?.yawn)
    }

    @Test
    fun earlierRulesWin() {
        // "sorry" (POUTY) is listed before "what" (INQUISITIVE)
        assertEquals(Expression.POUTY, reactionFor("sorry, what?")?.expression)
    }

    @Test
    fun mimicNeedsASteadySignal() {
        val mimic = Mimic(Expression.CHEEKY)
        assertNull(mimic.update(0.9f, 1f, 1f, 0f, now = 0))          // first sight: wait
        assertNull(mimic.update(0.9f, 1f, 1f, 0f, now = 100))        // not steady long enough
        assertEquals(MimicTarget(Expression.HAPPY), mimic.update(0.9f, 1f, 1f, 0f, now = 300))
        assertNull(mimic.update(0.9f, 1f, 1f, 0f, now = 400))        // unchanged: nothing new
    }

    @Test
    fun mimicMirrorsAWink() {
        val mimic = Mimic(Expression.CHEEKY)
        mimic.update(0f, 0.1f, 0.9f, 0f, now = 0)   // the person closes their LEFT eye
        val target = mimic.update(0f, 0.1f, 0.9f, 0f, now = 300)
        assertEquals("wink" to "neutral", target?.eyes) // left as you look at the screen
    }

    @Test
    fun mimicHeadTiltIsInquisitive() {
        val mimic = Mimic(Expression.CHEEKY)
        mimic.update(0f, 1f, 1f, 20f, now = 0)
        assertEquals(Expression.INQUISITIVE, mimic.update(0f, 1f, 1f, 20f, now = 300)?.expression)
    }
}
