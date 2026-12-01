package com.example.temitest.face

import android.content.Context

/**
 * The traits that make the face "someone": they stay the same whatever the expression.
 * Each is an option name from res/drawable (see FaceAssets.names), or null for none.
 */
data class FaceIdentity(
    val nose: String? = null,
    val hair: String? = null,
    val freckles: String? = null,
    val mole: String? = null,
    val moleSpot: MoleSpot = MoleSpot.BY_MOUTH,
) {
    companion object {
        /** A random identity. Hair, freckles and mole can come out as none; there's always a nose. */
        fun random() = FaceIdentity(
            nose = FaceAssets.names(LayerType.NOSE).randomOrNull(),
            hair = orNone(FaceAssets.names(LayerType.HAIR)),
            freckles = orNone(FaceAssets.names(LayerType.FRECKLES)),
            mole = orNone(FaceAssets.names(LayerType.MOLE)),
            moleSpot = MoleSpot.entries.random(),
        )

        private fun orNone(options: List<String>): String? = (options + listOf(null)).random()
    }
}

/** The name of the freckles + mole category. One place, so it's easy to rename. */
const val SPRINKLES_LABEL = "Sprinkles"

/**
 * One choice in the Customize grid: what it shows (zero or more part thumbnails; none = "None"),
 * how it changes the identity, and whether it's the current choice.
 */
class TraitOption(
    val parts: List<Pair<LayerType, String>>,
    /** A short note under the thumbnails, e.g. where the mole goes. */
    val caption: String? = null,
    val apply: (FaceIdentity) -> FaceIdentity,
    val isSelected: (FaceIdentity) -> Boolean,
)

/** The Customize categories (pills): Hair, Nose, and Sprinkles (freckles and/or mole). */
enum class Trait(val label: String) {
    HAIR("Hair"),
    NOSE("Nose"),
    SPRINKLES(SPRINKLES_LABEL);

    /** The choices for this category, "None" first. */
    fun options(): List<TraitOption> = when (this) {
        HAIR -> single(LayerType.HAIR, { it.hair }) { id, v -> id.copy(hair = v) }
        NOSE -> single(LayerType.NOSE, { it.nose }) { id, v -> id.copy(nose = v) }
        SPRINKLES -> {
            // None, freckles, each mole spot, and freckles + each mole spot (from whatever art exists).
            val freckles = listOf<String?>(null) + FaceAssets.names(LayerType.FRECKLES)
            val moles = listOf<Pair<String, MoleSpot>?>(null) +
                FaceAssets.names(LayerType.MOLE).flatMap { m -> MoleSpot.entries.map { m to it } }
            freckles.flatMap { f -> moles.map { m -> f to m } }
                .sortedBy { (f, m) -> if (f == null) 0 else 1 }      // without freckles first…
                .sortedBy { (f, m) -> if (f != null && m == null) 0 else 1 }  // …"Freckles" right after None
                .sortedBy { (f, m) -> if (f == null && m == null) 0 else 1 }  // None first
                .map { (f, m) ->
                    TraitOption(
                        parts = listOfNotNull(f?.let { LayerType.FRECKLES to it }, m?.let { LayerType.MOLE to it.first }),
                        caption = m?.second?.label,
                        apply = { it.copy(freckles = f, mole = m?.first, moleSpot = m?.second ?: it.moleSpot) },
                        isSelected = { it.freckles == f && it.mole == m?.first && (m == null || it.moleSpot == m.second) },
                    )
                }
        }
    }

    private fun single(
        layer: LayerType,
        get: (FaceIdentity) -> String?,
        set: (FaceIdentity, String?) -> FaceIdentity,
    ): List<TraitOption> = (listOf<String?>(null) + FaceAssets.names(layer)).map { name ->
        TraitOption(
            parts = listOfNotNull(name?.let { layer to it }),
            apply = { set(it, name) },
            isSelected = { get(it) == name },
        )
    }
}

/** AUTO: a random identity at every app start and on Shuffle. CUSTOM: the saved identity. */
enum class IdentityMode { AUTO, CUSTOM }

/** How the face behaves. REACTIVE: robot events + speech reactions. MIMIC: copies the person (camera). */
enum class Behavior { REACTIVE, MIMIC /* FEELINGS: planned, driven by Mood */ }

/** Saves the identity and mode in SharedPreferences, so a custom look survives restarts. */
class FaceIdentityStore(context: Context) {
    private val prefs = context.getSharedPreferences("face_identity", Context.MODE_PRIVATE)

    /** True until anything has been saved. */
    val firstLaunch: Boolean get() = !prefs.contains("mode")

    var mode: IdentityMode
        get() = runCatching { IdentityMode.valueOf(prefs.getString("mode", null)!!) }.getOrDefault(IdentityMode.AUTO)
        set(value) = prefs.edit().putString("mode", value.name).apply()

    var behavior: Behavior
        get() = runCatching { Behavior.valueOf(prefs.getString("behavior", null)!!) }.getOrDefault(Behavior.REACTIVE)
        set(value) = prefs.edit().putString("behavior", value.name).apply()

    var identity: FaceIdentity
        get() = FaceIdentity(
            nose = prefs.getString("nose", null),
            hair = prefs.getString("hair", null),
            freckles = prefs.getString("freckles", null),
            mole = prefs.getString("mole", null),
            moleSpot = runCatching { MoleSpot.valueOf(prefs.getString("moleSpot", null)!!) }.getOrDefault(MoleSpot.BY_MOUTH),
        )
        set(value) = prefs.edit()
            .putString("nose", value.nose)
            .putString("hair", value.hair)
            .putString("freckles", value.freckles)
            .putString("mole", value.mole)
            .putString("moleSpot", value.moleSpot.name)
            .apply()
}
