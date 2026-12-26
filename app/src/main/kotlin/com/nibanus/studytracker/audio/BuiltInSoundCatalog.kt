package com.nibanus.studytracker.audio

import androidx.annotation.RawRes
import com.nibanus.studytracker.R

/**
 * Built-in real-world recorded ambient background sound bundled in `res/raw/`.
 *
 * Kept decoupled from `core/model` so Wave 5B UI/settings can map these descriptors cleanly
 * alongside user-imported custom sounds.
 */
data class BuiltInAmbientSound(
    val id: String,
    val title: String,
    val subtitle: String,
    @RawRes val rawResId: Int,
)

/**
 * Distinct real-world interval cue chimes bundled in `res/raw/`.
 */
enum class AudioCueType(
    @RawRes val rawResId: Int,
) {
    /** Gentle metallic chime warning before a focus/break interval ends. */
    WARNING(R.raw.yast_cue_warning),

    /** Warm resonant singing bowl chime when a focus or countdown session completes. */
    COMPLETE(R.raw.yast_cue_complete),

    /** Crisp bronze bell chime signaling break end / return to focus. */
    BREAK_OVER(R.raw.yast_cue_break_over),
}

/**
 * Authoritative catalog of YAST's bundled Public Domain real audio recordings.
 *
 * See `docs/AUDIO_LICENSES.md` for full source provenance and licensing.
 */
object BuiltInSoundCatalog {

    const val ID_RAIN: String = "builtin_rain"
    const val ID_FIREPLACE: String = "builtin_fireplace"
    const val ID_LIBRARY: String = "builtin_library"
    const val ID_STREAM: String = "builtin_stream"

    val ambientSounds: List<BuiltInAmbientSound> = listOf(
        BuiltInAmbientSound(
            id = ID_RAIN,
            title = "Gentle Rain",
            subtitle = "Steady rainfall for calm focus",
            rawResId = R.raw.yast_amb_rain,
        ),
        BuiltInAmbientSound(
            id = ID_FIREPLACE,
            title = "Warm Fireplace",
            subtitle = "Cozy crackling open hearth",
            rawResId = R.raw.yast_amb_fireplace,
        ),
        BuiltInAmbientSound(
            id = ID_LIBRARY,
            title = "Study Room",
            subtitle = "Quiet ambient study space",
            rawResId = R.raw.yast_amb_library,
        ),
        BuiltInAmbientSound(
            id = ID_STREAM,
            title = "Flowing Stream",
            subtitle = "Calm woodland river over stones",
            rawResId = R.raw.yast_amb_stream,
        ),
    )

    private val ambientById: Map<String, BuiltInAmbientSound> =
        ambientSounds.associateBy(BuiltInAmbientSound::id)

    fun findById(id: String): BuiltInAmbientSound? = ambientById[id]

    @RawRes
    fun cueRawResId(type: AudioCueType): Int = type.rawResId
}
