package com.example.temitest.sound

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * temi's "voice": a run of short chirpy syllables, like a cute game character babbling a reply.
 * All sound is synthesised here (no recordings): each syllable is a short tone with a quick
 * attack, a soft fade and a little pitch glide, at a slightly random pitch.
 *
 * A [Voice] sets the character: base pitch, how much it bounces around, syllable speed, and
 * whether it rises at the end (questions).
 */
data class Voice(
    /** Middle pitch of the syllables (Hz). Higher = brighter, happier. */
    val pitchHz: Float = 560f,
    /** How far each syllable's pitch can jump from the middle, in semitones. */
    val bounce: Float = 3f,
    /** Length of one syllable and the gap after it (ms). */
    val syllableMs: Int = 85,
    val gapMs: Int = 35,
    /** Semitones the last syllables rise (+) or fall (−): questions go up, sulky goes down. */
    val endTurn: Float = 0f,
) {
    companion object {
        val NEUTRAL = Voice()
        val HAPPY = Voice(pitchHz = 680f, bounce = 4.5f, syllableMs = 75, gapMs = 30)
        val EXCITED = Voice(pitchHz = 780f, bounce = 6f, syllableMs = 65, gapMs = 25, endTurn = 3f)
        val QUESTION = Voice(pitchHz = 600f, bounce = 3f, endTurn = 6f)
        val SULKY = Voice(pitchHz = 400f, bounce = 2f, syllableMs = 110, gapMs = 55, endTurn = -4f)
        val UNSURE = Voice(pitchHz = 500f, bounce = 2.5f, syllableMs = 95, gapMs = 50, endTurn = 2f)
        val SURPRISED = Voice(pitchHz = 820f, bounce = 5f, syllableMs = 70, gapMs = 30, endTurn = 4f)
        val SLEEPY = Voice(pitchHz = 380f, bounce = 1.5f, syllableMs = 130, gapMs = 70, endTurn = -5f)
    }
}

/** Pure sound maths (no Android), so it can be tested. */
object BabbleSynth {
    const val SAMPLE_RATE = 22_050

    /** Peak loudness, 0–1. The syllables are short, so this stays gentle. */
    const val VOLUME = 0.5f

    /** The samples for [syllables] syllables in [voice], plus each syllable's start time (ms) for the mouth. */
    fun render(syllables: Int, voice: Voice, random: Random = Random.Default): Pair<ShortArray, List<Long>> {
        val sylLen = voice.syllableMs * SAMPLE_RATE / 1000
        val gapLen = voice.gapMs * SAMPLE_RATE / 1000
        val out = ShortArray(syllables * (sylLen + gapLen))
        val starts = mutableListOf<Long>()
        var pos = 0
        for (s in 0 until syllables) {
            starts += pos * 1000L / SAMPLE_RATE
            // Pitch: random bounce, plus the end turn spread over the last two syllables.
            val turn = when (s) {
                syllables - 1 -> voice.endTurn
                syllables - 2 -> voice.endTurn / 3
                else -> 0f
            }
            val semis = (random.nextFloat() * 2 - 1) * voice.bounce + turn
            val f0 = voice.pitchHz * 2f.pow(semis / 12f)
            var phase = 0.0
            for (i in 0 until sylLen) {
                val t = i.toFloat() / sylLen
                val f = f0 * (1.06f - 0.12f * t)                     // slight downward glide, like a little "bup"
                phase += 2 * PI * f / SAMPLE_RATE
                val attack = (i / (0.006f * SAMPLE_RATE)).coerceAtMost(1f)
                val env = attack * exp(-3.2f * t)                       // quick attack, soft fade
                // A rounded "vowel": the tone plus a couple of quieter harmonics.
                val wave = sin(phase) + 0.35 * sin(2 * phase) + 0.15 * sin(3 * phase)
                out[pos + i] = (wave / 1.5 * env * VOLUME * Short.MAX_VALUE).toInt().toShort()
            }
            pos += sylLen + gapLen
        }
        return out to starts
    }

    /** How many syllables to reply with: about one per word heard, 2–9, a little random. */
    fun syllablesFor(heard: String, random: Random = Random.Default): Int {
        val words = heard.split(Regex("\\s+")).count { it.isNotBlank() }
        return (words + random.nextInt(-1, 2)).coerceIn(2, 9)
    }
}

/**
 * Plays babbles. [onSyllable] fires at each syllable start (for the mouth), [onDone] when finished;
 * both on the main thread.
 */
class BabblePlayer {
    private val main = Handler(Looper.getMainLooper())
    private var track: AudioTrack? = null

    var playing = false
        private set

    fun play(syllables: Int, voice: Voice, onSyllable: () -> Unit = {}, onDone: () -> Unit = {}) {
        stop()
        val (samples, starts) = BabbleSynth.render(syllables, voice)
        val t = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(BabbleSynth.SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(samples.size * 2)
            .build()
        t.write(samples, 0, samples.size)
        track = t
        playing = true
        t.play()
        starts.forEach { ms -> main.postDelayed(onSyllable, ms) }
        val totalMs = samples.size * 1000L / BabbleSynth.SAMPLE_RATE
        main.postDelayed({
            stop()
            onDone()
        }, totalMs + 60)
    }

    fun stop() {
        main.removeCallbacksAndMessages(null)
        track?.run {
            runCatching { stop() }
            release()
        }
        track = null
        playing = false
    }
}
