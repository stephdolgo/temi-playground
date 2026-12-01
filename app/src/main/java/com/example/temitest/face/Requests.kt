package com.example.temitest.face

/**
 * Things you can ask temi to do with its face: "can you yawn?", "wink!", "do a surprised face",
 * "close your eyes", "look left", "go to sleep", "wake up". Checked before everything else in
 * Conversation, so a request is done rather than just read as a question.
 *
 * To add one: add a line to [REQUESTS] (words to listen for → what to do).
 */
sealed interface Request {
    data class ShowFace(val expression: Expression) : Request
    data object Yawn : Request
    data object Wink : Request
    data object CloseEyes : Request
    data class Look(val gaze: Gaze) : Request
    data object Sleep : Request
    data object WakeUp : Request
}

/** Words → request. Checked top to bottom (more specific first); whole words, any case. */
private val REQUESTS: List<Pair<Regex, Request>> = listOf(
    Regex("\\b(go to sleep|go to bed|take a nap|nap time|good ?night|sleep now)\\b") to Request.Sleep,
    Regex("\\b(wake up|rise and shine)\\b") to Request.WakeUp,
    Regex("\\b(yawn|sleepy|tired)\\b") to Request.Yawn,
    Regex("\\bwink") to Request.Wink,
    Regex("\\b(close|shut) your eyes\\b") to Request.CloseEyes,
    Regex("\\blook (to the |to your )?left\\b") to Request.Look(Gaze.LEFT),
    Regex("\\blook (to the |to your )?right\\b") to Request.Look(Gaze.RIGHT),
    Regex("\\blook (at me|straight|ahead)\\b") to Request.Look(Gaze.CENTER),
)

/** Feeling words → the face to show when asked ("do a happy face", "be surprised", "smile"). */
private val FACE_WORDS: List<Pair<Regex, Expression>> = listOf(
    Regex("\\b(surprised?|shocked|amazed|scared)\\b") to Expression.SURPRISE,
    Regex("\\b(happy|smile|smiley|grin|joyful|excited|glad)\\b") to Expression.HAPPY,
    Regex("\\b(curious|thinking|wondering|inquisitive)\\b") to Expression.INQUISITIVE,
    Regex("\\b(confused|unsure|puzzled|worried|nervous)\\b") to Expression.UNSURE,
    Regex("\\b(pouty|pout|grumpy|sad|mad|angry|upset|sulk|frown|cranky|annoyed)\\b") to Expression.POUTY,
    Regex("\\b(nerdy|nerd|smart|geeky|clever)\\b") to Expression.NERDY,
    Regex("\\b(cheeky|cute|silly|kissy|duck ?face|funny)\\b") to Expression.CHEEKY,
    Regex("\\b(calm|relaxed|peaceful|restful)\\b") to Expression.RESTFUL,
)

/**
 * Asking for a face needs a request: "can you…", "could you…", "please…", "do/make/show/give/
 * pull a … face", "be/look/act …", or starting with the feeling ("smile!", "happy face!"). So "I'm sad" is
 * just a sentence (sentiment), but "be sad" or "make a sad face" is a request.
 */
private val ASKING = Regex(
    "^(please |hey temi,? |temi,? )?(can you|could you|will you|would you|please|do|make|show|give|pull|try|be|look|act|let me see|let's see)\\b" +
        "|\\bplease\\b"
)

/** The request in [text], or null if it isn't one. */
fun requestFor(text: String): Request? {
    val lower = text.lowercase().trim()
    REQUESTS.firstOrNull { (re, _) -> re.containsMatchIn(lower) }?.let { return it.second }
    val face = FACE_WORDS.firstOrNull { (re, _) -> re.containsMatchIn(lower) }?.second ?: return null
    val startsWithFeeling = FACE_WORDS.any { (re, _) -> re.find(lower)?.range?.first == 0 }
    return if (ASKING.containsMatchIn(lower) || startsWithFeeling) Request.ShowFace(face) else null
}
