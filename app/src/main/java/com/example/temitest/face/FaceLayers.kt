package com.example.temitest.face

/**
 * The layers of a face, in draw order: the first entry is drawn at the back, the last on top.
 * Reorder the entries to change what overlaps what.
 *
 * [prefix] is the file-name prefix in res/drawable (see FaceAssets.kt).
 * [paired] layers are drawn twice, once per side of the face.
 */
enum class LayerType(val prefix: String, val paired: Boolean = false) {
    EARS("face_ears_", paired = true),             // not used yet
    BLUSH("face_blush_", paired = true),           // colored, see FaceColors.blushFor
    BLUSH_LINES("face_blushlines_", paired = true), // marks drawn on the blush
    FRECKLES("face_freckles_", paired = true),     // identity trait
    CRINKLES("face_crinkles_", paired = true),     // smile lines at the outer eye corners
    MOLE("face_mole_"),                            // identity trait
    BROWS("face_brows_", paired = true),
    HAIR("face_hair_"),                            // identity trait, over the brows
    EYES("face_eyes_", paired = true),             // over the blush, which sits partly underneath
    NOSE("face_nose_"),                            // identity trait
    MOUTH("face_mouth_"),
    GLASSES("face_glasses_"),
}

/** Which side of the face, as you look at the screen. */
enum class Side { LEFT, RIGHT;
    val key: String get() = name.lowercase()
}

/** Which way the pupils look. Both open eyes always look the same way. */
enum class Gaze { CENTER, LEFT, RIGHT;
    val key: String get() = name.lowercase()
}
