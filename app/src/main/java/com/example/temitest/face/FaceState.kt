package com.example.temitest.face

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.random.Random

/** How long a yawn lasts. */
const val YAWN_MS = 2_000L

/**
 * What the face is showing right now. Compose redraws whenever any of this changes.
 * Safe to call from temi SDK callbacks on any thread.
 *
 * [store] saves the identity and mode; pass null to keep everything in memory (previews).
 */
class FaceState(
    private val store: FaceIdentityStore? = null,
    private val idle: Expression = Expression.CHEEKY,
) {
    var expression by mutableStateOf(idle)
        private set

    /** Where the eyes look. FaceView adds idle glances on top of this. */
    var gaze by mutableStateOf(Gaze.CENTER)

    /** Overrides the mouth's sideways slide (-1..1) when set, e.g. for a future feelings mode. */
    var mouthOffset: Float? by mutableStateOf(null)

    /** The mouth picked for the current expression (it may have alternates, chosen at random). */
    private var mouth by mutableStateOf(pickMouth(idle))

    /** True while a yawn plays. FaceView animates it; see [yawn]. */
    var yawning by mutableStateOf(false)
        private set

    /** Eye styles that replace the expression's (left, right), e.g. a mimicked wink. Null = the expression's own. */
    var eyesOverride: Pair<String, String>? by mutableStateOf(null)

    /** The parts to draw right now: the expression's, with the picked mouth and any overrides. */
    val parts: ExpressionParts
        get() {
            val m = mouth?.let { m -> mouthOffset?.let { m.copy(offset = it) } ?: m }
            val p = expression.parts.copy(mouth = m)
            if (yawning) {
                // Closed eyes + the "ooh" mouth; the colour stays the current expression's.
                return p.copy(eyeLeft = "closeddown", eyeRight = "closeddown", mouth = Mouth("ooh"), blinks = false)
            }
            return eyesOverride?.let { (l, r) -> p.copy(eyeLeft = l, eyeRight = r, briefWink = false) } ?: p
        }

    var mode by mutableStateOf(store?.mode ?: IdentityMode.AUTO)
        private set

    /**
     * The first launch picks a random look and keeps it; after that the confirmed look is kept.
     * (AUTO, a new random look at every start, still works if the mode is set back to AUTO.)
     */
    var identity by mutableStateOf(
        if (mode == IdentityMode.CUSTOM) store?.identity ?: FaceIdentity() else FaceIdentity.random()
    )
        private set

    init {
        if (store != null && mode == IdentityMode.AUTO && store.firstLaunch) confirmIdentity(identity)
    }

    /** Keep this look (the Customize page's confirm). */
    fun confirmIdentity(newIdentity: FaceIdentity) {
        identity = newIdentity
        mode = IdentityMode.CUSTOM
        store?.mode = IdentityMode.CUSTOM
        store?.identity = newIdentity
    }

    /** Set while temi is busy (e.g. following), so "back to idle" returns to this instead. */
    var busy: Expression? by mutableStateOf(null)

    /** True when nothing is happening (used to allow idle glances). */
    val isIdle: Boolean get() = expression == idle && busy == null

    private val handler = Handler(Looper.getMainLooper())
    private val backToIdle = Runnable {
        holdUntil = 0L
        moodShowing = false
        val next = busy ?: idle
        if (next != expression) mouth = pickMouth(next)
        expression = next
    }

    /** A mouth for this expression (alternates at random) and where it sits: centre, or a bit left or right. */
    private fun pickMouth(e: Expression): Mouth? {
        val mouth = (listOfNotNull(e.parts.mouth) + e.parts.mouthAlternates).randomOrNull() ?: return null
        val sided = mouth.name.endsWith("_left") || mouth.name.endsWith("_right")
        if (sided || mouth.offset != 0f) return mouth
        val offset = when {
            Random.nextFloat() < MOUTH_CENTER_CHANCE -> 0f
            Random.nextBoolean() -> -MOUTH_SIDE_OFFSET
            else -> MOUTH_SIDE_OFFSET
        }
        return mouth.copy(offset = offset)
    }

    /**
     * Show an expression. If [holdMs] > 0 it goes back to idle (or [busy]) after that long;
     * if 0 it stays until something else changes it.
     */
    fun show(newExpression: Expression, holdMs: Long = 0, withMouth: Mouth? = null, urgent: Boolean = false) {
        handler.post {
            // Waking up: hold the latest event until the sequence ends (urgent ones cut it short).
            if (waking && !urgent) {
                pendingShow = { apply(newExpression, holdMs, withMouth) }
                return@post
            }
            if (waking) endWakeUp(applyPending = false)
            // Resting and something happens: a short wake-up (two blinks), then react.
            if (expression == Expression.RESTFUL && !urgent && newExpression != Expression.RESTFUL) {
                pendingShow = { apply(newExpression, holdMs, withMouth) }
                startWakeUp(full = false)
                return@post
            }
            apply(newExpression, holdMs, withMouth)
        }
    }

    private fun apply(newExpression: Expression, holdMs: Long, withMouth: Mouth?) {
        run {
            restartIdleYawnTimer(IDLE_YAWN_FIRST_MS) // something happened: not bored any more
            restartRestTimer()
            handler.removeCallbacks(backToIdle)
            if (withMouth != null) mouth = withMouth
            else if (newExpression != expression) mouth = pickMouth(newExpression)
            expression = newExpression
            if (holdMs > 0) handler.postDelayed(backToIdle, holdMs)
            // A specific face holds until its time is up (or until changed); then the mood can show.
            moodShowing = false
            holdUntil = when {
                holdMs > 0 -> now() + holdMs
                newExpression == idle -> 0L
                else -> Long.MAX_VALUE
            }
        }
    }

    fun backToIdleNow() = show(busy ?: idle)

    // ---------- Mood (feelings from conversation) ----------

    /** How temi feels; see Mood. Drifts back to neutral; shown when nothing more specific is. */
    private val mood = Mood()

    /** For the debug overlay. */
    var moodValence by mutableStateOf(0f)
        private set
    var moodArousal by mutableStateOf(0f)
        private set

    /** Extra blush after a compliment, 0–1, fading away. */
    var blushBoost by mutableStateOf(0f)
        private set

    /** The last thing heard and what was decided about it (debug overlay). */
    var lastHeard: Conversation.Heard? by mutableStateOf(null)
        private set

    private var holdUntil = 0L
    private var moodShowing = false
    private fun now() = android.os.SystemClock.uptimeMillis()

    /** React to something said: a cue's face right away, and the mood nudged by its sentiment. */
    fun hear(heard: Conversation.Heard) = handler.post {
        lastHeard = heard
        mood.nudge(heard.dValence, heard.dArousal)
        if (heard.compliment) blushBoost = 1f
        when {
            heard.request != null -> doRequest(heard.request)
            heard.yawn -> yawn()
            heard.expression != null -> show(heard.expression, heard.holdMs.takeIf { it > 0 } ?: Conversation.CUE_HOLD_MS, heard.mouth)
            expression == Expression.RESTFUL -> show(idle) // wakes up, then the mood shows
            else -> moodTick()
        }
    }

    /** Do what was asked: show a face, yawn, wink, close eyes, look somewhere, sleep or wake up. */
    private fun doRequest(request: Request) {
        when (request) {
            is Request.ShowFace -> show(request.expression, REQUESTED_FACE_MS)
            Request.Yawn -> yawn()
            Request.Wink -> flashEyes("wink" to "neutral", REQUESTED_WINK_MS)
            Request.CloseEyes -> flashEyes("closeddown" to "closeddown", REQUESTED_CLOSED_EYES_MS)
            is Request.Look -> {
                gaze = request.gaze
                handler.removeCallbacks(lookBack)
                handler.postDelayed(lookBack, REQUESTED_LOOK_MS)
            }
            Request.Sleep -> show(Expression.RESTFUL)                     // stays asleep until something happens
            Request.WakeUp -> if (expression == Expression.RESTFUL) show(idle) else blinkRequest++
        }
    }

    private val lookBack = Runnable { gaze = Gaze.CENTER }
    private val eyesBack = Runnable { eyesOverride = null }

    /** Show these eyes for a moment, then the expression's own again. */
    private fun flashEyes(eyes: Pair<String, String>, ms: Long) {
        handler.removeCallbacks(eyesBack)
        eyesOverride = eyes
        handler.postDelayed(eyesBack, ms)
    }

    /** Bumped once per chirp syllable (FaceView bobs the mouth). */
    var talkPulse by mutableStateOf(0)
        private set

    fun syllable() = handler.post { talkPulse++ }

    /** Someone is talking: look attentive until they finish (refreshed by each partial result). */
    fun attentive() = show(Expression.INQUISITIVE, ATTENTIVE_HOLD_MS)

    private val moodTicker: Runnable = object : Runnable {
        override fun run() {
            mood.decay(MOOD_TICK_MS)
            blushBoost = (blushBoost * BLUSH_BOOST_FADE).let { if (it < 0.02f) 0f else it }
            moodTick()
            handler.postDelayed(this, MOOD_TICK_MS)
        }
    }

    /** Show the mood's face when nothing more specific is showing; back to idle when it fades. */
    private fun moodTick() {
        moodValence = mood.valence
        moodArousal = mood.arousal
        if (waking || yawning || busy != null || now() < holdUntil) return
        if (expression != idle && !moodShowing) return // e.g. resting, following
        val face = mood.face()
        if (face == null) {
            if (moodShowing) {
                apply(idle, 0, null)
                moodShowing = false
            }
            return
        }
        val mouthChanged = face.mouth != null && face.mouth != mouth
        if (!moodShowing || face.expression != expression || mouthChanged) {
            apply(face.expression, 0, face.mouth)
            holdUntil = 0L
            moodShowing = true
        }
    }

    init {
        handler.postDelayed(moodTicker, MOOD_TICK_MS)
    }

    // ---------- Waking up ----------

    /** True while the wake-up sequence plays. */
    var waking by mutableStateOf(false)
        private set

    /** Bumped to ask FaceView for WAKE_BLINKS slow blinks. */
    var blinkRequest by mutableStateOf(0)
        private set

    private var pendingShow: (() -> Unit)? = null
    private val wakeSteps = mutableListOf<Runnable>()

    /**
     * Wake up. Full (app start): resting face → yawn → two slow blinks → react to whatever
     * happened meanwhile (or the idle face). Short (waking from rest): two blinks → react.
     */
    fun wakeUp() = handler.post { startWakeUp(full = true) }

    private fun startWakeUp(full: Boolean) {
        cancelWakeSteps()
        waking = true
        fun after(ms: Long, step: () -> Unit) = Runnable(step).also { wakeSteps += it; handler.postDelayed(it, ms) }
        var t = 0L
        if (full) {
            mouth = pickMouth(Expression.RESTFUL)
            expression = Expression.RESTFUL
            t += WAKE_REST_MS
            after(t) { yawn() }
            t += YAWN_MS
        }
        after(t) {
            mouth = pickMouth(idle)
            expression = idle // eyes open…
            blinkRequest++   // …and two slow blinks
        }
        t += WAKE_BLINKS_MS
        after(t) { endWakeUp(applyPending = true) }
    }

    private fun endWakeUp(applyPending: Boolean) {
        cancelWakeSteps()
        waking = false
        val next = pendingShow
        pendingShow = null
        if (applyPending && next != null) next() else if (applyPending) apply(busy ?: idle, 0, null)
    }

    private fun cancelWakeSteps() {
        wakeSteps.forEach { handler.removeCallbacks(it) }
        wakeSteps.clear()
    }

    /** Play a yawn (~[YAWN_MS]), then go back to whatever the face was showing. */
    fun yawn() {
        handler.post {
            if (yawning) return@post
            yawning = true
            handler.postDelayed({ yawning = false }, YAWN_MS)
        }
    }

    /** Yawn when idle for a while: first after IDLE_YAWN_FIRST_MS, then every 1–3 min while still idle. */
    private val idleYawn: Runnable = Runnable {
        if (isIdle || expression == Expression.RESTFUL) yawn()
        restartIdleYawnTimer(Random.nextLong(IDLE_YAWN_AGAIN_MIN_MS, IDLE_YAWN_AGAIN_MAX_MS))
    }

    private fun restartIdleYawnTimer(delayMs: Long) {
        handler.removeCallbacks(idleYawn)
        handler.postDelayed(idleYawn, delayMs)
    }

    /** Set by the robot: someone is in front of it. The face only rests when nobody is. */
    var personPresent = false
        set(value) {
            field = value
            handler.post { restartRestTimer() }
        }

    /** Rest (eyes closed) after REST_AFTER_MS with nothing happening and nobody around. Anything that happens wakes it. */
    private val rest = Runnable {
        if (!personPresent && isIdle) {
            mouth = pickMouth(Expression.RESTFUL)
            expression = Expression.RESTFUL
        }
    }

    private fun restartRestTimer() {
        handler.removeCallbacks(rest)
        handler.postDelayed(rest, REST_AFTER_MS)
    }

    /** Stop pending timers (call when the app goes to the background). */
    fun cancelPending() {
        cancelWakeSteps()
        handler.removeCallbacks(backToIdle)
        handler.removeCallbacks(idleYawn)
        handler.removeCallbacks(rest)
    }

    companion object {
        /** Requests: how long an asked-for face, wink, closed eyes or look lasts. */
        const val REQUESTED_FACE_MS = 4_000L
        const val REQUESTED_WINK_MS = 700L
        const val REQUESTED_CLOSED_EYES_MS = 3_000L
        const val REQUESTED_LOOK_MS = 2_000L

        /** How often the mood drifts and is re-checked. */
        const val MOOD_TICK_MS = 500L
        /** While someone talks, the curious "listening" face holds this long after each partial word. */
        const val ATTENTIVE_HOLD_MS = 1_500L
        /** Compliment blush fades by this factor each tick (~5 s to fade). */
        const val BLUSH_BOOST_FADE = 0.88f

        /** Wake-up: rest this long before the yawn… */
        const val WAKE_REST_MS = 1_200L
        /** …then two slow blinks, each followed by this pause… */
        const val WAKE_BLINKS = 2
        const val WAKE_BLINK_GAP_MS = 200L
        /** …which takes this long in all, then the face reacts. */
        val WAKE_BLINKS_MS = WAKE_BLINKS * (BLINK_MS + WAKE_BLINK_GAP_MS)

        private const val IDLE_YAWN_FIRST_MS = 2 * 60_000L
        /** Nothing at all for this long (after the ~2 min yawn): settle into the restful face. */
        private const val REST_AFTER_MS = 3 * 60_000L
        private const val IDLE_YAWN_AGAIN_MIN_MS = 60_000L
        private const val IDLE_YAWN_AGAIN_MAX_MS = 3 * 60_000L
    }
}
