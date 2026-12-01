package com.example.temitest.robot

import android.util.Log
import com.robotemi.sdk.NlpResult
import com.robotemi.sdk.Robot
import com.robotemi.sdk.SttLanguage
import com.robotemi.sdk.TtsRequest
import com.robotemi.sdk.face.ContactModel
import com.robotemi.sdk.face.OnFaceRecognizedListener
import com.robotemi.sdk.listeners.OnBeWithMeStatusChangedListener
import com.robotemi.sdk.listeners.OnDetectionStateChangedListener
import com.robotemi.sdk.listeners.OnGoToLocationStatusChangedListener
import com.robotemi.sdk.listeners.OnRobotDragStateChangedListener
import com.robotemi.sdk.listeners.OnRobotLiftedListener
import com.robotemi.sdk.listeners.OnRobotReadyListener
import com.robotemi.sdk.permission.OnRequestPermissionResultListener
import com.robotemi.sdk.permission.Permission
import com.robotemi.sdk.voice.WakeupOrigin

/** The temi robot, via the temi SDK. Only sends onReady when running on a real temi. */
class TemiBridge : RobotBridge,
    OnRobotReadyListener,
    Robot.WakeupWordListener,
    Robot.AsrListener,
    Robot.NlpListener,
    Robot.TtsListener,
    Robot.ConversationViewAttachesListener,
    OnDetectionStateChangedListener,
    OnBeWithMeStatusChangedListener,
    OnGoToLocationStatusChangedListener,
    OnRobotLiftedListener,
    OnRobotDragStateChangedListener,
    OnFaceRecognizedListener,
    OnRequestPermissionResultListener {

    override val name = "temi"
    private val robot by lazy { Robot.getInstance() }
    private var events: RobotEvents? = null

    override fun start(events: RobotEvents) {
        this.events = events
        robot.addOnRobotReadyListener(this)
        robot.addWakeupWordListener(this)
        robot.addAsrListener(this)
        robot.addNlpListener(this)
        robot.addTtsListener(this)
        robot.addConversationViewAttachesListener(this)
        robot.addOnDetectionStateChangedListener(this)
        robot.addOnBeWithMeStatusChangedListener(this)
        robot.addOnGoToLocationStatusChangedListener(this)
        robot.addOnRobotLiftedListener(this)
        robot.addOnRobotDragStateChangedListener(this)
        robot.addOnFaceRecognizedListener(this)
        robot.addOnRequestPermissionResultListener(this)
    }

    override fun stop() {
        robot.removeOnRobotReadyListener(this)
        robot.removeWakeupWordListener(this)
        robot.removeAsrListener(this)
        robot.removeNlpListener(this)
        robot.removeTtsListener(this)
        robot.removeConversationViewAttachesListener(this)
        robot.removeOnDetectionStateChangedListener(this)
        robot.removeOnBeWithMeStatusChangedListener(this)
        robot.removeOnGoToLocationStatusChangedListener(this)
        robot.removeOnRobotLiftedListener(this)
        robot.removeOnRobotDragStateChangedListener(this)
        robot.removeOnFaceRecognizedListener(this)
        robot.removeOnRequestPermissionResultListener(this)
        robot.stopFaceRecognition()
        events = null
    }

    override fun speak(text: String) = robot.speak(TtsRequest.create(text, false))

    override fun releaseScreen() = robot.showTopBar()

    override fun onRobotReady(isReady: Boolean) {
        if (!isReady) return
        Log.d(TAG, "temi ready")
        robot.hideTopBar()
        robot.setDetectionModeOn(true, 1.5f) // person detection within 1.5 m
        startFaceRecognitionIfAllowed()
        events?.onReady()
    }

    // ---------- Face recognition ----------

    private fun startFaceRecognitionIfAllowed() {
        if (robot.checkSelfPermission(Permission.FACE_RECOGNITION) == Permission.GRANTED) {
            robot.startFaceRecognition()
            Log.d(TAG, "Face recognition started")
        } else {
            robot.requestPermissions(listOf(Permission.FACE_RECOGNITION), REQUEST_FACE)
        }
    }

    override fun onRequestPermissionResult(permission: Permission, grantResult: Int, requestCode: Int) {
        if (requestCode != REQUEST_FACE) return
        if (grantResult == Permission.GRANTED) startFaceRecognitionIfAllowed()
        else events?.onPermissionDenied("face recognition")
    }

    override fun onFaceRecognized(contactModelList: List<ContactModel>) {
        contactModelList.forEach {
            Log.d(TAG, "Face: firstName=${it.firstName} userId=${it.userId} userType=${it.userType} similarity=${it.similarity}")
        }
        events?.onPeopleRecognized(contactModelList.map { Person(it.firstName, it.userId) })
    }

    // ---------- Voice ----------

    override fun onWakeupWord(wakeupWord: String, direction: Int, origin: WakeupOrigin) {
        events?.onWakeWord()
    }

    override fun onConversationAttaches(isAttached: Boolean) {
        events?.onListening(isAttached)
    }

    override fun onAsrResult(asrResult: String, sttLanguage: SttLanguage) {
        Log.d(TAG, "ASR: $asrResult")
        events?.onHeard(asrResult)
    }

    /** Only fires for intents set up for this app in the temi console. */
    override fun onNlpCompleted(nlpResult: NlpResult) {
        Log.d(TAG, "NLP action: ${nlpResult.action}")
        events?.onUnderstood(nlpResult.action)
    }

    override fun onTtsStatusChanged(ttsRequest: TtsRequest) {
        when (ttsRequest.status) {
            TtsRequest.Status.STARTED -> events?.onSpeaking(SpeechStatus.STARTED)
            TtsRequest.Status.COMPLETED, TtsRequest.Status.CANCELED -> events?.onSpeaking(SpeechStatus.DONE)
            TtsRequest.Status.ERROR, TtsRequest.Status.NOT_ALLOWED -> events?.onSpeaking(SpeechStatus.FAILED)
            else -> Unit
        }
    }

    // ---------- People, following, travel, handling ----------

    override fun onDetectionStateChanged(state: Int) {
        when (state) {
            OnDetectionStateChangedListener.DETECTED -> events?.onPersonSeen()
            OnDetectionStateChangedListener.LOST -> events?.onPersonLost()
            else -> Unit // IDLE
        }
    }

    override fun onBeWithMeStatusChanged(status: String) {
        Log.d(TAG, "Follow: $status")
        when (status) {
            OnBeWithMeStatusChangedListener.START,
            OnBeWithMeStatusChangedListener.CALCULATING,
            OnBeWithMeStatusChangedListener.SEARCH -> events?.onFollow(FollowStatus.SEARCHING)
            OnBeWithMeStatusChangedListener.TRACK -> events?.onFollow(FollowStatus.TRACKING)
            OnBeWithMeStatusChangedListener.OBSTACLE_DETECTED -> events?.onFollow(FollowStatus.OBSTACLE)
            OnBeWithMeStatusChangedListener.ABORT -> events?.onFollow(FollowStatus.STOPPED)
        }
    }

    override fun onGoToLocationStatusChanged(location: String, status: String, descriptionId: Int, description: String) {
        Log.d(TAG, "GoTo $location: $status ($description)")
        when (status) {
            OnGoToLocationStatusChangedListener.START,
            OnGoToLocationStatusChangedListener.CALCULATING,
            OnGoToLocationStatusChangedListener.GOING -> events?.onTravel(TravelStatus.GOING)
            OnGoToLocationStatusChangedListener.COMPLETE -> events?.onTravel(TravelStatus.ARRIVED)
            OnGoToLocationStatusChangedListener.ABORT -> events?.onTravel(TravelStatus.FAILED)
            OnGoToLocationStatusChangedListener.REPOSING -> events?.onTravel(TravelStatus.REPOSITIONING)
        }
    }

    override fun onRobotLifted(isLifted: Boolean, reason: String) {
        events?.onHandled(isLifted)
    }

    override fun onRobotDragStateChanged(isDragged: Boolean) {
        events?.onHandled(isDragged)
    }

    private companion object {
        const val TAG = "TemiFaces"
        const val REQUEST_FACE = 1002
    }
}
