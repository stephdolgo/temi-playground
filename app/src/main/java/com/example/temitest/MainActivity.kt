package com.example.temitest

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.example.temitest.face.CustomizePanel
import com.example.temitest.face.Expression
import com.example.temitest.face.FaceIdentityStore
import com.example.temitest.face.FaceState
import com.example.temitest.face.FaceView
import com.example.temitest.face.Gaze
import com.example.temitest.face.Mimic
import com.example.temitest.face.Behavior
import com.example.temitest.face.DebugActions
import com.example.temitest.face.FaceControls
import com.example.temitest.face.Conversation
import com.example.temitest.face.Request
import com.example.temitest.sound.BabblePlayer
import com.example.temitest.sound.BabbleSynth
import com.example.temitest.sound.Voice
import com.example.temitest.face.Sentiment
import com.example.temitest.face.SAMPLE_A_BACKGROUND
import com.example.temitest.face.SAMPLE_A_IDENTITY
import com.example.temitest.face.SAMPLE_A_PARTS
import com.example.temitest.face.SAMPLE_B_BACKGROUND
import com.example.temitest.face.SAMPLE_B_IDENTITY
import com.example.temitest.face.SAMPLE_B_PARTS
import com.example.temitest.face.backgroundFor
import com.example.temitest.face.screenBackground
import com.example.temitest.robot.CameraBridge
import com.example.temitest.robot.FollowStatus
import com.example.temitest.robot.Look
import com.example.temitest.robot.Person
import com.example.temitest.robot.RobotBridge
import com.example.temitest.robot.RobotEvents
import com.example.temitest.robot.SpeechStatus
import com.example.temitest.robot.TemiBridge
import com.example.temitest.robot.TravelStatus
import com.example.temitest.ui.theme.TemiTestTheme

/**
 * Shows the face and turns robot events into expressions. Which robot: temi if the temi SDK
 * reports ready within [TEMI_WAIT_MS], otherwise the device camera (emulator, phone, tablet…).
 *
 * Test only, force one:  adb shell am start -n com.example.temitest/.MainActivity --es bridge camera
 * (or --es bridge temi). Or set FORCE_BRIDGE below.
 */
class MainActivity : ComponentActivity(), RobotEvents {

    private val store by lazy { FaceIdentityStore(this) }

    /** What the face shows. All the face logic lives in the face/ package. */
    private val face by lazy { FaceState(store, idle = Expression.CHEEKY) }

    private val temi = TemiBridge()
    private val camera by lazy { CameraBridge(this) }
    private var bridge: RobotBridge? = null
        set(value) {
            field = value
            usingCamera = value === camera
        }

    /** For the UI: Mimic only makes sense with a camera. */
    private var usingCamera by mutableStateOf(false)

    private val handler = Handler(Looper.getMainLooper())
    private val fallBackToCamera = Runnable {
        Log.d(TAG, "No temi after $TEMI_WAIT_MS ms, using the camera")
        noTemiHere = true
        startCamera()
    }

    /** Once we know this device isn't a temi, skip the temi wait when the app comes back. */
    private var noTemiHere = false

    private val cameraPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) useBridge(camera) else onPermissionDenied("camera")
    }

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) bridge?.setListening(true) else Log.w(TAG, "No microphone: speech reactions off")
    }

    /** Reactive (default) or Mimic (camera only), saved. A Feelings mode can be added to [Behavior] later. */
    private var behavior by mutableStateOf(Behavior.REACTIVE)
    private val mimicOn get() = behavior == Behavior.MIMIC && usingCamera
    private val mimic = Mimic(idle = Expression.CHEEKY)

    // ---------- Lifecycle ----------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        behavior = store.behavior
        // Test only: show one of Steph's sample faces instead, e.g.
        //   adb shell am start -n com.example.temitest/.MainActivity --es sample B
        val sample = intent.getStringExtra("sample")
        // Test only: draw the five layout guidelines, e.g. --ez guides true
        val guides = intent.getBooleanExtra("guides", false)
        // Test only: start on an expression, e.g. --es expression HAPPY (skips the wake-up).
        val startExpression = intent.getStringExtra("expression")
            ?.let { name -> runCatching { Expression.valueOf(name.uppercase()) }.getOrNull() }
        if (startExpression != null) face.show(startExpression)
        else if (savedInstanceState == null && sample == null) face.wakeUp() // rest → yawn → blinks → react
        // Test only: show the debug overlay from the start, e.g. --ez overlay true
        if (intent.getBooleanExtra("overlay", false)) overlayOn = true
        // Test only: hold an eye style on both eyes, e.g. --es eyes closeddown
        intent.getStringExtra("eyes")?.let { face.eyesOverride = it to it }
        setContent {
            TemiTestTheme {
                when (sample) {
                    "A" -> return@TemiTestTheme FaceView(SAMPLE_A_PARTS, SAMPLE_A_IDENTITY, SAMPLE_A_BACKGROUND, showGuides = guides)
                    "B" -> return@TemiTestTheme FaceView(SAMPLE_B_PARTS, SAMPLE_B_IDENTITY, SAMPLE_B_BACKGROUND, gaze = Gaze.RIGHT, showGuides = guides)
                }
                var customizing by remember { mutableStateOf(false) }
                FaceView(
                    parts = face.parts,
                    identity = face.identity,
                    background = screenBackground(face.expression, face.waking), // green waking, blue resting, else orange
                    gaze = face.gaze,
                    idle = face.isIdle,
                    yawning = face.yawning,
                    blinkRequest = face.blinkRequest,
                    talkPulse = face.talkPulse,
                    blushBoost = face.blushBoost,
                    debugText = debugText(),
                    listening = if (usingCamera) micActive else null,
                    micLevel = micLevel,
                    showGuides = guides,
                    onExit = { exitApp() },
                    controls = FaceControls(
                        onCustomize = { customizing = true },
                        mimicAvailable = usingCamera,
                        mimicOn = mimicOn,
                        onToggleMimic = { toggleMimic() },
                    ),
                    debug = DebugActions(
                        onPickExpression = { face.show(it) }, // stays until the next robot event
                        onYawn = { face.yawn() },
                        onSay = { if (it.isNotBlank()) onHeard(it) },
                        overlayOn = overlayOn,
                        onToggleOverlay = { overlayOn = !overlayOn },
                    ),
                )
                if (customizing) {
                    CustomizePanel(
                        parts = face.parts,
                        background = backgroundFor(face.expression),
                        identity = face.identity,
                        onConfirm = {
                            face.confirmIdentity(it)
                            customizing = false
                        },
                        onClose = { customizing = false },
                    )
                }
            }
        }
    }

    /**
     * Test only: say something to the running app, as if it had been heard, e.g.
     *   adb shell am start -n com.example.temitest/.MainActivity -f 0x20000000 --es say "I love you"
     * (0x20000000 = single top, so it goes to the open app instead of starting a new one.)
     */
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra("say")?.let { onHeard(it) }
        if (intent.hasExtra("overlay")) overlayOn = intent.getBooleanExtra("overlay", false)
    }

    override fun onStart() {
        super.onStart()
        when (intent.getStringExtra("bridge") ?: FORCE_BRIDGE) {
            "camera" -> startCamera()
            "temi" -> useBridge(temi)
            else -> if (noTemiHere) startCamera() else {
                useBridge(temi)
                handler.postDelayed(fallBackToCamera, TEMI_WAIT_MS)
            }
        }
    }

    override fun onStop() {
        babble.stop()
        handler.removeCallbacks(fallBackToCamera)
        bridge?.stop()
        bridge = null
        face.cancelPending()
        super.onStop()
    }

    private fun useBridge(newBridge: RobotBridge) {
        bridge?.stop()
        bridge = newBridge
        Log.d(TAG, "Using bridge: ${newBridge.name}")
        newBridge.start(this)
        if (newBridge === camera) startListening()
    }

    /** Camera devices listen in the background for the reaction words (temi has its own wake word). */
    private fun startListening() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            bridge?.setListening(true)
        } else {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun startCamera() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            useBridge(camera)
        } else {
            cameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    private fun toggleMimic() {
        behavior = if (behavior == Behavior.MIMIC) Behavior.REACTIVE else Behavior.MIMIC
        store.behavior = behavior
        mimic.reset()
        face.eyesOverride = null
        Log.d(TAG, "Mode: $behavior")
        if (!mimicOn) face.backToIdleNow()
    }

    /** Hidden exit (long-press the face): give the screen back to the robot, then close the app. */
    private fun exitApp() {
        bridge?.releaseScreen()
        finish()
    }

    // ---------- Robot events -> face ----------

    override fun onReady() {
        Log.d(TAG, "Robot ready: ${bridge?.name}")
        if (bridge === temi) handler.removeCallbacks(fallBackToCamera)
        face.backToIdleNow()
    }

    override fun onPermissionDenied(what: String) {
        Log.w(TAG, "Permission denied: $what")
        face.show(Expression.UNSURE, holdMs = 3000)
    }

    override fun onPersonSeen() {
        face.personPresent = true
        if (!mimicOn) face.show(Expression.HAPPY, holdMs = 4000)
    }

    override fun onPersonLost() {
        face.personPresent = false
        if (mimicOn) {
            mimic.reset()
            face.eyesOverride = null
        }
        face.backToIdleNow()
    }

    override fun onPersonExpression(smiling: Float?, leftEyeOpen: Float?, rightEyeOpen: Float?, headTilt: Float?) {
        if (!mimicOn) return
        val target = mimic.update(smiling, leftEyeOpen, rightEyeOpen, headTilt, SystemClock.elapsedRealtime()) ?: return
        Log.d(TAG, "Mimic: ${target.expression} eyes=${target.eyes}")
        face.eyesOverride = target.eyes
        face.show(target.expression)
    }

    /** The eyes follow the person. */
    override fun onPersonDirection(look: Look) {
        face.gaze = when (look) {
            Look.LEFT -> Gaze.LEFT
            Look.CENTER -> Gaze.CENTER
            Look.RIGHT -> Gaze.RIGHT
        }
    }

    /** When we last said hi to each recognized person (id -> time), so we don't repeat it. */
    private val lastGreeted = mutableMapOf<String, Long>()

    override fun onPeopleRecognized(people: List<Person>) {
        if (people.isEmpty()) return
        face.show(Expression.HAPPY, holdMs = 4000)

        val now = System.currentTimeMillis()
        val person = people.firstOrNull { !it.name.isNullOrBlank() } ?: return
        val key = person.id ?: person.name!!
        if (now - (lastGreeted[key] ?: 0L) < GREET_COOLDOWN_MS) return
        lastGreeted[key] = now
        bridge?.speak("Hi ${person.name}!")
    }

    override fun onWakeWord() = face.show(Expression.INQUISITIVE)

    override fun onListening(active: Boolean) {
        if (active) face.show(Expression.INQUISITIVE) else face.backToIdleNow()
    }

    /** Blank means the robot didn't catch anything. Known words trigger a reaction (ReactionRules.kt). */
    override fun onHeard(text: String) {
        Log.d(TAG, "Heard: \"$text\"")
        livePartial = ""
        if (text.isBlank()) {
            face.show(Expression.UNSURE, holdMs = 3000)
            return
        }
        // Keyword overrides, conversation cues, and sentiment → mood (see face/Conversation.kt).
        val heard = conversation.analyze(text)
        Log.d(TAG, "Conversation: cue=${heard.cue} face=${heard.expression} compound=%.2f arousal=%.2f compliment=${heard.compliment}"
            .format(heard.score.compound, heard.score.arousal))
        face.hear(heard)
        if (BABBLE_REPLIES) reply(heard)
    }

    // ---------- Chirpy replies ----------

    private val babble = BabblePlayer()

    /** Reply to what was heard with a little babble of chirps, in a voice that fits the reaction. */
    private fun reply(heard: Conversation.Heard) {
        val voice = voiceFor(heard)
        val syllables = when (heard.request) {
            null -> BabbleSynth.syllablesFor(heard.text)
            Request.Yawn -> return               // the yawn is the answer
            else -> 2                            // "ok!" before doing what was asked
        }
        handler.postDelayed({
            bridge?.setListening(false)          // don't hear our own chirps
            babble.play(syllables, voice, onSyllable = { face.syllable() }) {
                if (usingCamera) handler.postDelayed({ bridge?.setListening(true) }, LISTEN_AFTER_BABBLE_MS)
            }
        }, REPLY_DELAY_MS)
    }

    private fun voiceFor(heard: Conversation.Heard): Voice {
        when (val r = heard.request) {
            Request.Sleep -> return Voice.SLEEPY
            is Request.ShowFace -> return voiceForFace(r.expression, heard.score.arousal)
            null -> Unit
            else -> return Voice.HAPPY
        }
        return when (heard.cue) {
            Conversation.Cue.QUESTION -> Voice.QUESTION
            Conversation.Cue.LAUGH -> Voice.EXCITED
            Conversation.Cue.GREETING -> Voice.HAPPY
            else -> voiceForFace(heard.expression, heard.score.arousal)
        }
    }

    private fun voiceForFace(expression: Expression?, arousal: Float): Voice = when (expression) {
        Expression.HAPPY, Expression.CHEEKY -> if (arousal > 0.55f) Voice.EXCITED else Voice.HAPPY
        Expression.SURPRISE -> Voice.SURPRISED
        Expression.POUTY -> Voice.SULKY
        Expression.UNSURE -> Voice.UNSURE
        Expression.INQUISITIVE -> Voice.QUESTION
        Expression.RESTFUL -> Voice.SLEEPY
        else -> Voice.NEUTRAL
    }

    /** Someone is mid-sentence: look attentive (curious face; the eyes already follow them). */
    override fun onHearing(partial: String) {
        livePartial = partial
        if (!mimicOn) face.attentive()
    }

    // ---------- Listening indicator ----------

    /** Mic open (background listening), its loudness 0–1, and the words heard so far (overlay). */
    private var micActive by mutableStateOf(false)
    private var micLevel by mutableStateOf(0f)
    private var livePartial by mutableStateOf("")

    override fun onMicActive(active: Boolean) {
        micActive = active
        if (!active) micLevel = 0f
    }

    override fun onMicLevel(rmsDb: Float) {
        micLevel = ((rmsDb + 2f) / 12f).coerceIn(0f, 1f) // about -2 dB (silent) … 10 dB (loud)
    }

    /** Sentiment word list (VADER, ~7,500 words) from assets, loaded once. */
    private val conversation by lazy { Conversation(Sentiment.load(assets.open("vader_lexicon.txt"))) }

    /** Debug overlay (toggled in the hidden debug panel): last heard, its score, the mood. */
    private var overlayOn by mutableStateOf(false)

    private fun debugText(): String? {
        if (!overlayOn) return null
        val h = face.lastHeard
        val heard = h?.let {
            "heard: \"${it.text}\"\n" + "score %+.2f  arousal %.2f  cue %s%s".format(
                it.score.compound, it.score.arousal, it.cue.name.lowercase(), if (it.compliment) "  (compliment)" else "")
        } ?: "heard: —"
        val mic = when {
            bridge !== camera -> "mic: (temi)"
            !micActive -> "mic: not listening"
            else -> "mic: listening, level %.0f%%".format(micLevel * 100)
        }
        val hearing = if (livePartial.isNotBlank()) "\nhearing: \"$livePartial\"" else ""
        // Format only the mood line: the other parts may contain "%" (heard text, mic level).
        val moodLine = "mood: valence %+.2f  arousal %.2f\nface: %s".format(face.moodValence, face.moodArousal, face.expression.label)
        return "$mic$hearing\n$heard\n$moodLine"
    }

    override fun onUnderstood(action: String?) {
        if (action.isNullOrBlank()) face.show(Expression.UNSURE, holdMs = 3000)
        else face.show(Expression.HAPPY, holdMs = 3000)
    }

    override fun onSpeaking(status: SpeechStatus) {
        when (status) {
            SpeechStatus.STARTED -> {
                bridge?.setListening(false) // don't hear ourselves
                if (face.expression != Expression.HAPPY) face.show(Expression.NERDY)
            }
            SpeechStatus.DONE -> {
                if (usingCamera) bridge?.setListening(true)
                face.show(face.expression, holdMs = 1500)
            }
            SpeechStatus.FAILED -> {
                if (usingCamera) bridge?.setListening(true)
                face.show(Expression.UNSURE, holdMs = 3000)
            }
        }
    }

    override fun onFollow(status: FollowStatus) {
        when (status) {
            FollowStatus.SEARCHING -> {
                face.busy = Expression.INQUISITIVE
                face.show(Expression.INQUISITIVE) // looking for you
            }
            FollowStatus.TRACKING -> {
                face.busy = Expression.HAPPY
                face.show(Expression.HAPPY) // locked on, following
            }
            FollowStatus.OBSTACLE -> face.show(Expression.SURPRISE, holdMs = 2000)
            FollowStatus.STOPPED -> {
                face.busy = null
                face.show(Expression.POUTY, holdMs = 3000) // lost you, or you walked off
            }
        }
    }

    override fun onTravel(status: TravelStatus) {
        when (status) {
            TravelStatus.GOING -> face.show(Expression.NERDY)
            TravelStatus.ARRIVED -> face.show(Expression.HAPPY, holdMs = 3000)
            TravelStatus.FAILED -> face.show(Expression.UNSURE, holdMs = 3000)
            TravelStatus.REPOSITIONING -> face.show(Expression.INQUISITIVE)
        }
    }

    override fun onHandled(active: Boolean) {
        // Being picked up or pushed interrupts anything, even waking up.
        if (active) face.show(Expression.SURPRISE, urgent = true) else face.show(Expression.SURPRISE, holdMs = 1500, urgent = true)
    }

    companion object {
        private const val TAG = "TemiFaces"

        /** Reply to sentences with chirps (set false for a silent face). */
        private const val BABBLE_REPLIES = true
        /** A short pause before replying, like taking a breath; and before listening again after. */
        private const val REPLY_DELAY_MS = 350L
        private const val LISTEN_AFTER_BABBLE_MS = 250L
        private const val GREET_COOLDOWN_MS = 60_000L

        /** How long to wait for temi before using the camera instead. */
        private const val TEMI_WAIT_MS = 4_000L

        /** Set to "camera" or "temi" to always use that one; null = automatic. */
        private val FORCE_BRIDGE: String? = null
    }
}
