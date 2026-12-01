package com.example.temitest.face

/**
 * The parts an expression controls. Names refer to files in res/drawable (see FaceAssets.kt);
 * null means that part isn't drawn. Nose, hair, freckles and mole are identity traits instead.
 *
 * Eye styles: "neutral", "round", "squinty" are open eyes that follow the gaze;
 * "wink", "closedup", "closeddown" are closed eyes drawn per side.
 * Mouths with a side in the name ("tasty_left") belong on that side: give them an offset that way.
 */

/** A mouth and how far it slides sideways under the nose: -1 = left … 0 = centre … 1 = right (see MOUTH_MAX_OFFSET). */
data class Mouth(val name: String, val offset: Float = 0f)

data class ExpressionParts(
    val eyeLeft: String?,
    val eyeRight: String?,
    val browLeft: String? = "regular",
    val browRight: String? = "regular",
    val mouth: Mouth?,
    /** Other mouths this expression sometimes uses instead; one is picked at random each time it's shown. */
    val mouthAlternates: List<Mouth> = emptyList(),
    val blush: String? = null,       // "oval", "circle"
    val blushLines: String? = null,  // "two", "three": marks on the blush
    val crinkles: String? = null,    // "curve": smile lines at the outer eye corners
    val glasses: String? = null,     // "square"
    /** Raise the brows (fraction of the face height), e.g. above tall round eyes. */
    val browLift: Float = 0f,
    val blinks: Boolean = true,
    /** Winks open again after WINK_MS. Off for mimic, which holds a wink as long as the person does. */
    val briefWink: Boolean = true,
)

/** The six expressions temi shows. Their parts are in [EXPRESSION_PARTS]. */
enum class Expression {
    CHEEKY, HAPPY, INQUISITIVE, NERDY, SURPRISE, UNSURE, POUTY, RESTFUL;

    /** Button / preview label, e.g. "Happy". */
    val label: String get() = name.lowercase().replaceFirstChar { it.uppercase() }

    val parts: ExpressionParts get() = EXPRESSION_PARTS.getValue(this)
}

/** Expression -> parts, following Steph's expression board. Change these to restyle an expression. */
val EXPRESSION_PARTS: Map<Expression, ExpressionParts> = mapOf(
    Expression.HAPPY to ExpressionParts(              // board 01
        eyeLeft = "neutral", eyeRight = "neutral",
        mouth = Mouth("tasty_left", offset = -0.5f),  // dimpled smile, slid a bit to its side
        mouthAlternates = listOf(Mouth("tasty_right", offset = 0.5f)),
        blush = "circle",
    ),
    Expression.INQUISITIVE to ExpressionParts(        // board 02
        eyeLeft = "neutral", eyeRight = "neutral",
        browLeft = "straight", browRight = "straight",
        mouth = Mouth("huh", offset = 0.8f),
    ),
    Expression.CHEEKY to ExpressionParts(             // board 03
        eyeLeft = "squinty", eyeRight = "squinty",
        browLeft = "straight", browRight = "straight",
        mouth = Mouth("cheeky"),
        mouthAlternates = listOf(Mouth("duckface")),  // "wow you're so cute"
        blushLines = "three",                         // marks only, no blush underneath
    ),
    Expression.SURPRISE to ExpressionParts(           // board 04
        eyeLeft = "round", eyeRight = "round",
        browLeft = "surprise", browRight = "surprise",
        mouth = Mouth("ooh"), blinks = false,
    ),
    Expression.NERDY to ExpressionParts(              // board 05: glasses, so no brows
        eyeLeft = "neutral", eyeRight = "neutral",
        browLeft = null, browRight = null,
        mouth = Mouth("nerdy"), glasses = "square",
    ),
    Expression.UNSURE to ExpressionParts(             // board 06
        eyeLeft = "wink", eyeRight = "neutral",
        mouth = Mouth("duckface"), blush = "oval", blushLines = "two",
    ),
    Expression.RESTFUL to ExpressionParts(            // calm, eyes closed: nobody around for a while
        eyeLeft = "closeddown", eyeRight = "closeddown",
        mouth = Mouth("smile"), blinks = false,
    ),
    Expression.POUTY to ExpressionParts(              // not on the board yet
        eyeLeft = "neutral", eyeRight = "neutral",
        mouth = Mouth("grumpy"), blush = "oval",
    ),
)

/**
 * Placeholder for a future "feelings" mode: something decides how temi feels, and the face
 * follows from that one value via [expressionFor]. Nothing uses this yet.
 */
enum class Mood { CALM, PLAYFUL, JOYFUL, CURIOUS, FOCUSED, STARTLED, CONFUSED }

fun expressionFor(mood: Mood): Expression = when (mood) {
    Mood.CALM, Mood.PLAYFUL -> Expression.CHEEKY
    Mood.JOYFUL -> Expression.HAPPY
    Mood.CURIOUS -> Expression.INQUISITIVE
    Mood.FOCUSED -> Expression.NERDY
    Mood.STARTLED -> Expression.SURPRISE
    Mood.CONFUSED -> Expression.UNSURE
}
