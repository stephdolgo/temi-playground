package com.example.temitest.robot

/**
 * What the face app needs from a robot, without knowing which robot it is.
 * TemiBridge talks to the temi SDK; CameraBridge uses any device camera (emulator, phone, tablet,
 * or later a Raspberry Pi build). Nothing outside this package imports com.robotemi.
 */
interface RobotBridge {
    val name: String
    fun start(events: RobotEvents)
    fun stop()

    /** Say something out loud, if this robot can. */
    fun speak(text: String) {}

    /** Listen in the background for things said (results arrive as onHeard). Off = pause. */
    fun setListening(on: Boolean) {}

    /** Give the screen back to the robot's own UI before the app closes (temi's top bar). */
    fun releaseScreen() {}
}

/** A recognised person. [name] is blank or null for someone the robot doesn't know. */
data class Person(val name: String?, val id: String?)

enum class Look { LEFT, CENTER, RIGHT }          // where the person is, as you look at the screen
enum class SpeechStatus { STARTED, DONE, FAILED }
enum class FollowStatus { SEARCHING, TRACKING, OBSTACLE, STOPPED }
enum class TravelStatus { GOING, ARRIVED, FAILED, REPOSITIONING }

/** Everything a robot can tell the app. All optional: a bridge sends what it can. */
interface RobotEvents {
    fun onReady() {}
    fun onPersonSeen() {}
    fun onPersonLost() {}
    fun onPeopleRecognized(people: List<Person>) {}
    /** Where the nearest person is, so the eyes can follow them. */
    fun onPersonDirection(look: Look) {}
    /** For mimic mode: 0–1 probabilities (null = unknown) and head roll in degrees. Eyes are the person's own. */
    fun onPersonExpression(smiling: Float?, leftEyeOpen: Float?, rightEyeOpen: Float?, headTilt: Float?) {}
    fun onWakeWord() {}
    fun onListening(active: Boolean) {}
    /** Someone is talking right now: [partial] is what's been heard so far (may be empty). */
    fun onHearing(partial: String) {}
    /** Background listening is on (the mic is open) or off, for the listening dot. Doesn't change the face. */
    fun onMicActive(active: Boolean) {}
    /** Microphone loudness while listening (dB, roughly -2 silent … 10 loud), for the listening dot. */
    fun onMicLevel(rmsDb: Float) {}
    fun onHeard(text: String) {}
    fun onUnderstood(action: String?) {}
    fun onSpeaking(status: SpeechStatus) {}
    fun onFollow(status: FollowStatus) {}
    fun onTravel(status: TravelStatus) {}
    /** Picked up or pushed by hand ([active] = still being handled). */
    fun onHandled(active: Boolean) {}
    /** A permission the robot needs was refused. */
    fun onPermissionDenied(what: String) {}
}
