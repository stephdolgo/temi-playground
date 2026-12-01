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
import com.example.temitest.face.reactionFor
import com.example.temitest.face.SAMPLE_A_BACKGROUND
import com.example.temitest.face.SAMPLE_A_IDENTITY
import com.example.temitest.face.SAMPLE_A_PARTS
import com.example.temitest.face.SAMPLE_B_BACKGROUND
import com.example.temitest.face.SAMPLE_B_IDENTITY
import com.example.temitest.face.SAMPLE_B_PARTS
import com.example.temitest.face.backgroundFor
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
        startCamera()
    }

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
                    background = backgroundFor(face.expression),
                    gaze = face.gaze,
                    idle = face.isIdle,
                    yawning = face.yawning,
                    blinkRequest = face.blinkRequest,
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

    override fun onStart() {
        super.onStart()
        when (intent.getStringExtra("bridge") ?: FORCE_BRIDGE) {
            "camera" -> startCamera()
            "temi" -> useBridge(temi)
            else -> {
                useBridge(temi)
                handler.postDelayed(fallBackToCamera, TEMI_WAIT_MS)
            }
        }
    }

    override fun onStop() {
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
        val reaction = reactionFor(text)
        when {
            text.isBlank() -> face.show(Expression.UNSURE, holdMs = 3000)
            reaction?.yawn == true -> {
                Log.d(TAG, "Reaction: yawn")
                face.yawn()
            }
            reaction != null -> {
                Log.d(TAG, "Reaction: ${reaction.expression}")
                face.show(reaction.expression, reaction.holdMs, reaction.mouth)
            }
            else -> face.show(Expression.NERDY, holdMs = 2000) // "thinking"
        }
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
        private const val GREET_COOLDOWN_MS = 60_000L

        /** How long to wait for temi before using the camera instead. */
        private const val TEMI_WAIT_MS = 4_000L

        /** Set to "camera" or "temi" to always use that one; null = automatic. */
        private val FORCE_BRIDGE: String? = null
    }
}
