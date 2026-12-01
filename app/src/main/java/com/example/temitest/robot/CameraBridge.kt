package com.example.temitest.robot

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * A "robot" made from any device camera: the front camera (or back, if there's no front one)
 * plus Google ML Kit face detection, fully on-device (bundled model, works offline).
 *
 * Sends: onPersonSeen / onPersonLost, onPersonDirection (so the eyes follow you) and
 * onPersonExpression (smile / eyes-open / head tilt, for mimic mode). setListening(true) listens
 * in the background with Android's speech recognizer.
 * The caller must already have the CAMERA permission.
 */
class CameraBridge(private val activity: ComponentActivity) : RobotBridge {

    override val name = "camera"

    private var events: RobotEvents? = null
    private var detector: FaceDetector? = null
    private var executor: ExecutorService? = null
    private var provider: ProcessCameraProvider? = null

    private var present = false
    private var lastSeenAt = 0L
    private var lastFrameAt = 0L
    private var lastLogAt = 0L
    private var lastLook = Look.CENTER

    override fun start(events: RobotEvents) {
        this.events = events
        detector = FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL) // smile + eyes open
                .build()
        )
        executor = Executors.newSingleThreadExecutor()
        val future = ProcessCameraProvider.getInstance(activity)
        future.addListener({
            runCatching { bind(future.get()) }
                .onFailure { Log.e(TAG, "Camera failed to start", it) }
        }, ContextCompat.getMainExecutor(activity))
        events.onReady()
    }

    private fun bind(cameraProvider: ProcessCameraProvider) {
        provider = cameraProvider
        val selector = when {
            cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
            else -> CameraSelector.DEFAULT_BACK_CAMERA
        }
        frontCamera = selector == CameraSelector.DEFAULT_FRONT_CAMERA
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST) // always the newest frame
            .build()
        analysis.setAnalyzer(executor!!) { analyze(it) }
        cameraProvider.unbindAll()
        cameraProvider.bindToLifecycle(activity, selector, analysis)
        Log.d(TAG, "Camera started (${if (frontCamera) "front" else "back"})")
    }

    private var frontCamera = true

    @OptIn(ExperimentalGetImage::class)
    private fun analyze(frame: ImageProxy) {
        val now = SystemClock.elapsedRealtime()
        val image = frame.image
        val detector = detector
        if (now - lastFrameAt < FRAME_INTERVAL_MS || image == null || detector == null) {
            frame.close()
            return
        }
        lastFrameAt = now
        val rotation = frame.imageInfo.rotationDegrees
        val width = if (rotation % 180 == 0) frame.width else frame.height
        detector.process(InputImage.fromMediaImage(image, rotation))
            .addOnSuccessListener { faces -> onFaces(faces, width, now) } // runs on the main thread
            .addOnFailureListener { Log.w(TAG, "Face detection failed", it) }
            .addOnCompleteListener { frame.close() }
    }

    private fun onFaces(faces: List<Face>, imageWidth: Int, now: Long) {
        val events = events ?: return
        val face = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
        if (face == null) {
            if (present && now - lastSeenAt > LOST_AFTER_MS) {
                present = false
                setLook(Look.CENTER)
                events.onPersonLost()
                Log.d(TAG, "Camera: person lost")
            }
            return
        }
        lastSeenAt = now
        if (!present) {
            present = true
            events.onPersonSeen()
            Log.d(TAG, "Camera: person seen")
        }

        // The camera faces the person, so someone on the screen's left shows up on the image's
        // right. Front-camera frames reach the analyzer unmirrored. Flip MIRROR if the eyes
        // look the wrong way on a device.
        var x = face.boundingBox.exactCenterX() / imageWidth
        if (frontCamera xor MIRROR) x = 1f - x
        // A little hysteresis: move to a side past SIDE, come back to centre only inside BACK,
        // so someone standing right on the line doesn't make the eyes flicker.
        setLook(
            when {
                x < 0.5f - SIDE -> Look.LEFT
                x > 0.5f + SIDE -> Look.RIGHT
                lastLook == Look.LEFT && x < 0.5f - BACK -> Look.LEFT
                lastLook == Look.RIGHT && x > 0.5f + BACK -> Look.RIGHT
                else -> Look.CENTER
            }
        )

        events.onPersonExpression(face.smilingProbability, face.leftEyeOpenProbability, face.rightEyeOpenProbability, face.headEulerAngleZ)
        if (now - lastLogAt > 1_000) {
            lastLogAt = now
            Log.d(
                TAG, "Camera face: x=%.2f look=%s smile=%s leftEyeOpen=%s rightEyeOpen=%s tilt=%.0f".format(
                    x, lastLook, face.smilingProbability, face.leftEyeOpenProbability, face.rightEyeOpenProbability,
                    face.headEulerAngleZ,
                )
            )
        }
    }

    private fun setLook(look: Look) {
        if (look == lastLook) return
        lastLook = look
        events?.onPersonDirection(look)
    }

    // ---------- Listening (Android speech recognition, in the background) ----------

    private var recognizer: SpeechRecognizer? = null
    private var keepListening = false
    private var backoffMs = MIN_BACKOFF_MS
    private val listenHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val listenAgain = Runnable { listenOnce() }

    /**
     * Listen continuously for the reaction words: one phrase at a time with Android's speech
     * recognizer, restarting after each result or error (waiting longer after repeated errors).
     * Needs RECORD_AUDIO (the caller asks). Off pauses it, e.g. while the robot speaks.
     */
    override fun setListening(on: Boolean) {
        keepListening = on
        listenHandler.removeCallbacks(listenAgain)
        if (on) {
            backoffMs = MIN_BACKOFF_MS
            listenOnce()
        } else {
            recognizer?.cancel()
        }
    }

    private fun scheduleNext(delayMs: Long) {
        if (keepListening) listenHandler.postDelayed(listenAgain, delayMs)
    }

    private fun listenOnce() {
        if (!keepListening || events == null) return
        if (!SpeechRecognizer.isRecognitionAvailable(activity)) {
            Log.w(TAG, "Speech recognition isn't available on this device: speech reactions off")
            keepListening = false
            return
        }
        // One recognizer, reused: creating a new one each time makes the service report "busy".
        val r = recognizer ?: createRecognizer().also { recognizer = it }
        earlyHeard = null
        lastPartial = ""
        r.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true) // so temi can look attentive mid-sentence
                // Decide a sentence is over after a shorter pause than the default (~1.5–2 s).
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, END_OF_SPEECH_SILENCE_MS)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, END_OF_SPEECH_SILENCE_MS)
        )
        // Watchdog: some recognizers wait forever on a silent mic; restart if nothing comes back.
        listenHandler.removeCallbacks(stuck)
        listenHandler.postDelayed(stuck, STUCK_AFTER_MS)
    }

    // Mic loudness per listening round, logged so "can it hear me?" has an answer in Logcat.
    private var roundMaxDb = -100f
    private var roundSumDb = 0f
    private var roundSamples = 0

    private fun logRoundLevel(end: String) {
        if (roundSamples > 0) {
            Log.d(TAG, "Mic level this round: max %.1f dB, avg %.1f dB (%d samples), ended with %s"
                .format(roundMaxDb, roundSumDb / roundSamples, roundSamples, end))
        } else {
            Log.d(TAG, "Mic level this round: no level reported, ended with $end")
        }
        roundMaxDb = -100f
        roundSumDb = 0f
        roundSamples = 0
    }

    private val stuck = Runnable {
        Log.w(TAG, "Listening got stuck (no result in ${STUCK_AFTER_MS / 1000} s), restarting")
        recognizer?.destroy()
        recognizer = null
        events?.onMicActive(false)
        scheduleNext(RESTART_MS)
    }

    // React early: when the partial words stop changing for STABLE_PARTIAL_MS, treat them as the
    // sentence (the final result can lag). The final result is then skipped if it says the same.
    private var lastPartial = ""
    private var earlyHeard: String? = null
    private val stablePartial = Runnable {
        if (lastPartial.isNotBlank() && earlyHeard == null) {
            earlyHeard = lastPartial
            Log.d(TAG, "Heard (early): \"$lastPartial\"")
            events?.onHeard(lastPartial)
        }
    }

    private fun same(a: String, b: String) =
        a.lowercase().filter { it.isLetterOrDigit() } == b.lowercase().filter { it.isLetterOrDigit() }

    private fun createRecognizer(): SpeechRecognizer {
        val onDevice = Build.VERSION.SDK_INT >= 33 && SpeechRecognizer.isOnDeviceRecognitionAvailable(activity)
        Log.d(TAG, "Listening in the background (${if (onDevice) "on-device" else "system"} recognizer)")
        val r = if (onDevice) SpeechRecognizer.createOnDeviceSpeechRecognizer(activity)
        else SpeechRecognizer.createSpeechRecognizer(activity)
        r.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                logRoundLevel("result")
                listenHandler.removeCallbacks(stuck)
                listenHandler.removeCallbacks(stablePartial)
                this@CameraBridge.events?.onMicActive(false)
                val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                val early = earlyHeard
                if (heard.isNotBlank() && (early == null || !same(early, heard))) {
                    this@CameraBridge.events?.onHeard(heard) // logged as "Heard:" by the app
                }
                backoffMs = MIN_BACKOFF_MS
                scheduleNext(RESTART_MS)
            }

            override fun onError(error: Int) {
                logRoundLevel("error $error")
                listenHandler.removeCallbacks(stuck)
                listenHandler.removeCallbacks(stablePartial)
                this@CameraBridge.events?.onMicActive(false)
                when (error) {
                    // Nothing said / timed out: normal while listening in the background.
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> scheduleNext(RESTART_MS)
                    // On-device recognizers report silence as "server disconnected" (11).
                    SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> scheduleNext(MIN_BACKOFF_MS)
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                        recognizer?.cancel()
                        scheduleNext(MIN_BACKOFF_MS)
                    }
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                        Log.w(TAG, "No microphone permission: speech reactions off")
                        keepListening = false
                    }
                    else -> {
                        Log.w(TAG, "Speech recognition error $error, retrying in $backoffMs ms")
                        scheduleNext(backoffMs)
                        backoffMs = (backoffMs * 2).coerceAtMost(MAX_BACKOFF_MS)
                    }
                }
            }

            override fun onReadyForSpeech(params: Bundle?) {
                this@CameraBridge.events?.onMicActive(true)
            }
            override fun onBeginningOfSpeech() {
                this@CameraBridge.events?.onHearing("")
            }
            override fun onRmsChanged(rmsdB: Float) {
                roundMaxDb = maxOf(roundMaxDb, rmsdB)
                roundSumDb += rmsdB
                roundSamples++
                this@CameraBridge.events?.onMicLevel(rmsdB)
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (partial.isNotBlank()) {
                    this@CameraBridge.events?.onHearing(partial)
                    if (partial != lastPartial) {
                        lastPartial = partial
                        listenHandler.removeCallbacks(stablePartial)
                        listenHandler.postDelayed(stablePartial, STABLE_PARTIAL_MS)
                    }
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        return r
    }

    override fun stop() {
        keepListening = false
        listenHandler.removeCallbacks(listenAgain)
        listenHandler.removeCallbacks(stuck)
        listenHandler.removeCallbacks(stablePartial)
        recognizer?.destroy()
        recognizer = null
        provider?.unbindAll()
        detector?.close()
        executor?.shutdown()
        provider = null
        detector = null
        executor = null
        events = null
        present = false
    }

    override fun speak(text: String) {
        Log.d(TAG, "Would say: $text") // no speech output on a plain camera device yet
    }

    private companion object {
        const val TAG = "TemiFaces"
        const val FRAME_INTERVAL_MS = 100L // ~10 frames a second is plenty
        const val LOST_AFTER_MS = 1_500L   // ignore brief dropouts before saying the person left
        const val MIRROR = false
        const val SIDE = 0.12f  // look to a side when the face is this far from the middle…
        const val BACK = 0.08f  // …and back to centre once it's within this
        const val RESTART_MS = 100L       // pause between phrases (short, to catch back-to-back sentences)
        const val END_OF_SPEECH_SILENCE_MS = 700L // a pause this long ends the sentence
        const val STABLE_PARTIAL_MS = 1_500L      // partial words unchanged this long: react already (only when the final result lags)
        const val STUCK_AFTER_MS = 12_000L        // no result or error this long: restart listening
        const val MIN_BACKOFF_MS = 1_000L // after an error, wait this long, doubling…
        const val MAX_BACKOFF_MS = 8_000L // …up to this
    }
}
