package com.example.temitest.face

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Talking to the face: does each sentence push the mood and face the right way? */
class ConversationTest {

    private val sentiment = File("src/main/assets/vader_lexicon.txt").inputStream().use { Sentiment.load(it) }
    private val conversation = Conversation(sentiment)

    /** Hear a sentence on a fresh mood; return what's decided and the mood face afterwards. */
    private fun hear(text: String): Pair<Conversation.Heard, Mood> {
        val heard = conversation.analyze(text)
        val mood = Mood().apply { nudge(heard.dValence, heard.dArousal) }
        println("%-32s compound=%+.2f arousal=%.2f cue=%-9s -> %s / mood v=%+.2f a=%.2f %s".format(
            "\"$text\"", heard.score.compound, heard.score.arousal, heard.cue, heard.expression,
            mood.valence, mood.arousal, mood.face()))
        return heard to mood
    }

    private fun positive(text: String) = hear(text).also { (_, m) -> assertTrue("$text: mood should be happy", m.valence > 0.15f) }
    private fun negative(text: String) = hear(text).also { (_, m) -> assertTrue("$text: mood should be unhappy", m.valence < -0.15f) }

    @Test fun requestsAreDone() {
        val cases = mapOf(
            "are you sleepy? can you yawn?" to Request.Yawn,
            "can you yawn" to Request.Yawn,
            "can you wink" to Request.Wink,
            "wink at me" to Request.Wink,
            "can you do a surprise face" to Request.ShowFace(Expression.SURPRISE),
            "make a happy face" to Request.ShowFace(Expression.HAPPY),
            "smile!" to Request.ShowFace(Expression.HAPPY),
            "be grumpy" to Request.ShowFace(Expression.POUTY),
            "can you frown" to Request.ShowFace(Expression.POUTY),
            "show me your nerdy face please" to Request.ShowFace(Expression.NERDY),
            "close your eyes" to Request.CloseEyes,
            "look left" to Request.Look(Gaze.LEFT),
            "look at me" to Request.Look(Gaze.CENTER),
            "go to sleep" to Request.Sleep,
            "wake up" to Request.WakeUp,
        )
        for ((text, expected) in cases) assertEquals(text, expected, conversation.analyze(text).request)
    }

    @Test fun feelingsAreNotRequests() {
        // Saying how you feel, or asking how temi feels, isn't asking for a face.
        for (text in listOf("I'm sad", "are you happy?", "that is so funny", "you look happy today")) {
            assertNull(text, conversation.analyze(text).request)
        }
    }

    @Test fun loveIsHappy() { positive("I love you"); assertEquals(Expression.HAPPY, hear("I love you").second.face()?.expression) }
    @Test fun youAreGreat() { positive("you are great") }
    @Test fun niceJob() { positive("nice job, that was really fun") }
    @Test fun thankYou() { positive("thank you so much") }
    @Test fun wowAmazing() { positive("wow that's amazing!") }
    @Test fun annoying() {
        negative("you're kind of annoying")
        assertEquals("shows its own face right away", Expression.POUTY, hear("you're kind of annoying").first.expression)
    }

    @Test fun negativeRightAfterPositiveStillShows() {
        // Even when the mood is still happy from before, the sentence gets its own face first.
        val heard = conversation.analyze("this is not good")
        assertEquals(Expression.POUTY, heard.expression)
    }
    @Test fun notGood() { negative("this is not good") }
    @Test fun hate() { negative("I hate this") }
    @Test fun badDay() { negative("I had a really bad day") }
    @Test fun boring() { negative("this is boring") }
    @Test fun sad() { negative("that makes me sad") }

    @Test fun negationFlipsLove() {
        val (h, m) = hear("I don't love you")
        assertTrue("negated love should not be happy", m.valence < 0.15f)
        assertTrue("the 'love' keyword must not force a happy face", h.expression != Expression.HAPPY)
        assertTrue(hear("you're cute but annoying").first.expression != Expression.CHEEKY)
    }

    @Test fun butWeighsTheEnd() {
        val (a, _) = hear("you're cute but annoying")
        val (b, _) = hear("you're annoying but cute")
        assertTrue("the part after 'but' counts more", a.score.compound < b.score.compound)
    }

    @Test fun capsAndBangsAreMoreIntense() {
        val calm = conversation.analyze("this is great").score
        val loud = conversation.analyze("this is GREAT!!!").score
        assertTrue(loud.arousal > calm.arousal)
        assertTrue(loud.compound > calm.compound)
    }

    @Test fun angryYellingIsIntenseAndNegative() {
        val (_, m) = hear("I HATE THIS SO MUCH!!!")
        assertTrue(m.valence < -0.3f && m.arousal > 0.3f)
    }

    @Test fun questionsLookCurious() {
        for (q in listOf("what are you doing?", "do you like music", "how does this work")) {
            val (h, _) = hear(q)
            assertEquals(q, Expression.INQUISITIVE, h.expression)
        }
    }

    @Test fun laughterIsCheeky() {
        for (l in listOf("hahaha", "lol that's funny", "hehe")) {
            val (h, m) = hear(l)
            assertEquals(l, Conversation.Cue.LAUGH, h.cue)
            assertTrue(m.valence > 0f)
        }
    }

    @Test fun greetingsAreHappy() {
        val (h, _) = hear("hey temi")
        assertEquals(Expression.HAPPY, h.expression)
    }

    @Test fun overridesStillWin() {
        assertEquals(Request.Yawn, hear("I'm so tired").first.request) // tired/sleepy → yawn
        assertEquals(Conversation.Cue.OVERRIDE, hear("you are so cute").first.cue)
    }

    @Test fun complimentsBlush() {
        assertTrue(hear("you look beautiful today").first.compliment)
        assertTrue(!hear("the weather is nice").first.compliment)
    }

    @Test fun neutralStaysIdle() {
        val (h, m) = hear("the table is over there")
        assertNull(h.expression)
        assertNull(m.face())
    }

    @Test fun moodFadesBackToNeutral() {
        val m = Mood().apply { nudge(0.8f, 0.6f) }
        m.decay(120_000) // two minutes
        assertNull(m.face())
    }

    @Test fun moodQuadrants() {
        assertEquals(Expression.CHEEKY, Mood().apply { nudge(0.7f, 0.8f) }.face()?.expression)
        assertEquals(Expression.HAPPY, Mood().apply { nudge(0.5f, 0.4f) }.face()?.expression)
        assertEquals(Mouth("smile"), Mood().apply { nudge(0.5f, 0.1f) }.face()?.mouth)
        assertEquals(Expression.UNSURE, Mood().apply { nudge(-0.5f, 0.5f) }.face()?.expression)
        assertEquals(Expression.POUTY, Mood().apply { nudge(-0.5f, 0.1f) }.face()?.expression)
    }
}
