package com.example.temitest.face

import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Switch
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.example.temitest.ui.preview.TemiPreview
import com.example.temitest.ui.theme.TemiTestTheme
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlin.random.Random

/** True enables the hidden debug panel (long-press the top-right corner): every expression + Yawn. */
const val SHOW_TEST_BUTTONS = false

/** Yawn: how much the mouth grows (vertically; a third of that sideways) and how far the brows lift. */
internal const val YAWN_MOUTH_SCALE = 1.4f
internal const val YAWN_BROW_LIFT = 0.02f

/** Blinks: the eyes stay closed this long (no in-between art, so it holds the closed frame)… */
internal const val BLINK_MS = 300L
/** …every 4–7 s. */
internal const val BLINK_EVERY_MIN_MS = 4_000L
internal const val BLINK_EVERY_MAX_MS = 7_000L

/** A wink lasts this long, then the eye opens again. */
internal const val WINK_MS = 400L

/** The closed-eye style used for blinks. Without it, open eyes are squashed instead. */
internal const val BLINK_EYE_STYLE = "closeddown"

/**
 * The face: background colour plus every part placed from FacePlacement.kt, in [LayerType]
 * order. Long-press the face to exit.
 *
 * Open eyes blink every 3–6 s (unless [ExpressionParts.blinks] is off) and, while [idle],
 * glance left or right for about 1 s every 5–10 s. Closed eyes and winks stay as they are.
 */
@Composable
fun FaceView(
    parts: ExpressionParts,
    identity: FaceIdentity,
    background: Color,
    modifier: Modifier = Modifier,
    gaze: Gaze = Gaze.CENTER,
    idle: Boolean = false,
    /** True while a yawn plays (FaceState.yawn): the mouth stretches open and the brows lift. */
    yawning: Boolean = false,
    onExit: () -> Unit = {},
    /** The bottom bar (Customize, Shuffle, Mimic). Null hides it (previews, the Customize panel). */
    controls: FaceControls? = null,
    /** The hidden debug panel (long-press the top-right corner). Null, or SHOW_TEST_BUTTONS off, disables it. */
    debug: DebugActions? = null,
    /** Draw Steph's five layout guidelines over the face (for checking the layout). */
    showGuides: Boolean = false,
    /** Bump to play FaceState.WAKE_BLINKS slow blinks (the wake-up sequence). */
    blinkRequest: Int = 0,
) {
    val hasOpenEye = listOfNotNull(parts.eyeLeft, parts.eyeRight).any { !FaceAssets.isClosedEye(it) }
    var blinking by remember { mutableStateOf(false) }
    var glance by remember { mutableStateOf<Gaze?>(null) }

    // Winks are brief: after WINK_MS the winking eye opens again (same style as the other eye).
    var winkOver by remember { mutableStateOf(false) }
    LaunchedEffect(parts.eyeLeft, parts.eyeRight, parts.briefWink) {
        winkOver = false
        if (parts.briefWink && (parts.eyeLeft == "wink" || parts.eyeRight == "wink")) {
            delay(WINK_MS)
            winkOver = true
        }
    }
    val shownParts = if (!winkOver) parts else {
        fun open(other: String?) = other?.takeUnless { FaceAssets.isClosedEye(it) } ?: "neutral"
        parts.copy(
            eyeLeft = if (parts.eyeLeft == "wink") open(parts.eyeRight) else parts.eyeLeft,
            eyeRight = if (parts.eyeRight == "wink") open(parts.eyeLeft) else parts.eyeRight,
        )
    }

    val canBlink = hasOpenEye && parts.blinks
    LaunchedEffect(canBlink) {
        blinking = false
        while (canBlink) {
            delay(Random.nextLong(BLINK_EVERY_MIN_MS, BLINK_EVERY_MAX_MS))
            blinking = true
            delay(BLINK_MS)
            blinking = false
        }
    }

    LaunchedEffect(blinkRequest) {
        if (blinkRequest == 0) return@LaunchedEffect
        repeat(FaceState.WAKE_BLINKS) {
            blinking = true
            delay(BLINK_MS)
            blinking = false
            delay(FaceState.WAKE_BLINK_GAP_MS)
        }
    }

    val canGlance = hasOpenEye && idle
    LaunchedEffect(canGlance) {
        glance = null
        while (canGlance) {
            delay(Random.nextLong(5_000, 10_000))
            glance = listOf(Gaze.LEFT, Gaze.RIGHT).random()
            delay(1_000)
            glance = null
        }
    }

    // Yawn: 0 -> 1 (mouth fully open, brows up) -> 0 over YAWN_MS.
    val yawn = remember { Animatable(0f) }
    LaunchedEffect(yawning) {
        if (yawning) {
            yawn.animateTo(1f, tween(durationMillis = (YAWN_MS * 0.4).toInt()))
            delay((YAWN_MS * 0.2).toLong())
            yawn.animateTo(0f, tween(durationMillis = (YAWN_MS * 0.4).toInt()))
        } else {
            yawn.snapTo(0f)
        }
    }

    val blush = blushFor(background)
    var debugOpen by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(background)
            .pointerInput(onExit) { detectTapGestures(onLongPress = { onExit() }) }, // hidden exit
        contentAlignment = Alignment.Center,
    ) {
        // The face lives in a fixed 16:9 box (like Steph's board), as big as fits, centred on the
        // screen. The buttons float on top, so they never shrink or move it.
        Box(
            Modifier
                .aspectRatio(FACE_ASPECT)
                // Own layer, so freckles can blend with the background drawn into it.
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .background(background),
        ) {
            sprites(shownParts, identity, glance ?: gaze, blinking, yawn.value).forEach { PartImage(it, blush, background) }
            if (showGuides) {
                Canvas(Modifier.matchParentSize()) {
                    guidelineYs().forEach { y ->
                        drawLine(Color.Red.copy(alpha = 0.6f), Offset(0f, y * size.height), Offset(size.width, y * size.height), strokeWidth = 3f)
                    }
                }
            }
        }
        if (controls != null) {
            BottomBar(controls, Modifier.align(Alignment.BottomCenter).fillMaxWidth())
        }
        if (debug != null && SHOW_TEST_BUTTONS) {
            // Long-press the top-right corner to open the debug panel.
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .size(140.dp)
                    .pointerInput(Unit) { detectTapGestures(onLongPress = { debugOpen = true }) },
            )
            if (debugOpen) DebugPanel(debug, onClose = { debugOpen = false }, Modifier.align(Alignment.TopCenter))
        }
    }
}

/** The bottom bar: Customize, and the Mimic switch (greyed out when there's no camera). */
data class FaceControls(
    val onCustomize: () -> Unit = {},
    val mimicAvailable: Boolean = false,
    val mimicOn: Boolean = false,
    val onToggleMimic: () -> Unit = {},
)

/** What the hidden debug panel can do. */
data class DebugActions(
    val onPickExpression: (Expression) -> Unit = {},
    val onYawn: () -> Unit = {},
)

private val BarColor = Color.Black.copy(alpha = 0.3f)
private val BarOnColor = Color(0xFF1A237E).copy(alpha = 0.75f)
private val MimicOnColor = Color(0xFF2E6B2E) // the confirm green
private val MimicText = Color(0xFF1B1B1B)    // same ink as the face lines

@Composable
private fun SmallButton(text: String, color: Color = BarColor, onClick: () -> Unit) = Button(
    onClick = onClick,
    colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White),
) { Text(text) }

@Composable
private fun BottomBar(controls: FaceControls, modifier: Modifier = Modifier) {
    // Customize bottom-left with a margin; "mimic me" + switch centred on the same line.
    Box(modifier.padding(start = 32.dp, end = 32.dp, bottom = 32.dp)) {
        Box(Modifier.align(Alignment.CenterStart)) { SmallButton("Customize", onClick = controls.onCustomize) }
        MimicSwitch(
            on = controls.mimicOn && controls.mimicAvailable,
            enabled = controls.mimicAvailable,
            onToggle = controls.onToggleMimic,
            modifier = Modifier.align(Alignment.Center),
        )
    }
}

/**
 * "mimic me" followed by an on/off switch (green when on, grey when off), with no background.
 * Always shown; greyed out with a small "no camera" note when the camera isn't in use (e.g. on temi).
 */
@Composable
private fun MimicSwitch(on: Boolean, enabled: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clickable(enabled = enabled, onClick = onToggle)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "mimic me",
                color = MimicText.copy(alpha = if (enabled) 1f else 0.4f),
                style = MaterialTheme.typography.titleMedium,
            )
            Switch(
                checked = on,
                onCheckedChange = { onToggle() },
                enabled = enabled,
                colors = SwitchDefaults.colors(
                    checkedTrackColor = MimicOnColor,
                    checkedThumbColor = Color.White,
                    checkedBorderColor = MimicOnColor,
                    uncheckedTrackColor = Color(0xFFDCDCDC),
                    uncheckedThumbColor = Color.White,
                    uncheckedBorderColor = Color(0xFFBDBDBD),
                ),
            )
        }
        if (!enabled) Text("no camera", color = MimicText.copy(alpha = 0.4f), style = MaterialTheme.typography.labelSmall)
    }
}

/** Test-only: every expression and a yawn, on demand. Off unless SHOW_TEST_BUTTONS is true. */
@Composable
private fun DebugPanel(debug: DebugActions, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .padding(16.dp)
            .background(Color.White.copy(alpha = 0.85f), RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Expression.entries.forEach { e -> SmallButton(e.label, BarOnColor) { debug.onPickExpression(e) } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallButton("Yawn", BarOnColor, debug.onYawn)
            SmallButton("Close", BarOnColor, onClose)
        }
    }
}

// ---------- Previews ----------

/** Steph's sample A: wink + open eye, round nose, cat mouth, peach blush. */
val SAMPLE_A_PARTS = ExpressionParts(
    eyeLeft = "wink", eyeRight = "neutral",
    mouth = Mouth("tasty_left", offset = -0.2f), blush = "oval",
)
val SAMPLE_A_IDENTITY = FaceIdentity(nose = "front_round")
val SAMPLE_A_BACKGROUND = Color(0xFFFFF0E4)

/** Steph's sample B: saggy hair, wink + eye looking right, square nose, wavy mouth, blue blush with marks. */
val SAMPLE_B_PARTS = ExpressionParts(
    eyeLeft = "wink", eyeRight = "neutral",
    mouth = Mouth("duckface"), blush = "oval", blushLines = "two",
)
val SAMPLE_B_IDENTITY = FaceIdentity(nose = "front_rectangle", hair = "saggy")
val SAMPLE_B_BACKGROUND = Color(0xFFE4F1FF)

private val PREVIEW_IDENTITY = FaceIdentity(nose = "front_round")

@Composable
private fun Preview(expression: Expression, identity: FaceIdentity = PREVIEW_IDENTITY) {
    TemiTestTheme { FaceView(expression.parts, identity, backgroundFor(expression)) }
}

@TemiPreview @Composable fun SampleAPreview() =
    TemiTestTheme { FaceView(SAMPLE_A_PARTS, SAMPLE_A_IDENTITY, SAMPLE_A_BACKGROUND) }
@TemiPreview @Composable fun SampleBPreview() =
    TemiTestTheme { FaceView(SAMPLE_B_PARTS, SAMPLE_B_IDENTITY, SAMPLE_B_BACKGROUND, gaze = Gaze.RIGHT) }
@TemiPreview @Composable fun CheekyFacePreview() = Preview(Expression.CHEEKY)
@TemiPreview @Composable fun HappyFacePreview() = Preview(Expression.HAPPY)
@TemiPreview @Composable fun InquisitiveFacePreview() = Preview(Expression.INQUISITIVE)
@TemiPreview @Composable fun NerdyFacePreview() = Preview(Expression.NERDY)
@TemiPreview @Composable fun SurpriseFacePreview() = Preview(Expression.SURPRISE)
@TemiPreview @Composable fun UnsureFacePreview() = Preview(Expression.UNSURE)
@TemiPreview @Composable fun PoutyFacePreview() = Preview(Expression.POUTY)
@TemiPreview @Composable fun RestfulFacePreview() = Preview(Expression.RESTFUL)
@TemiPreview @Composable fun ShuffledFacePreview() = Preview(Expression.HAPPY, FaceIdentity.random())
