package com.studio.data.model

import com.squareup.moshi.JsonClass
import java.util.Locale

/** A named channel-strip preset: EQ + compressor + sends + de-esser at once. */
@JsonClass(generateAdapter = false)
data class TrackPreset(
    val name: String,
    val hint: String,
    val eqLowDb: Float = 0f,
    val eqMidDb: Float = 0f,
    val eqHighDb: Float = 0f,
    val compEnabled: Boolean = false,
    val compThresholdDb: Float = -18f,
    val compRatio: Float = 4f,
    val reverbSend: Float = 0f,
    val delaySend: Float = 0f,
    val deEssAmount: Float = 0f,
)

/** Ready-made vocal chains and instrument starting points, plus a flat reset. */
fun trackPresets(): List<TrackPreset> = listOf(
    TrackPreset(
        name = "VOCAL",
        hint = "Lead vocal: de-ess, air, compression, light room",
        eqLowDb = -2f, eqMidDb = 1.5f, eqHighDb = 2.5f,
        compEnabled = true, compThresholdDb = -20f, compRatio = 4f,
        reverbSend = 0.16f, delaySend = 0.07f, deEssAmount = 0.65f,
    ),
    TrackPreset(
        name = "RAP",
        hint = "Upfront rap / hip-hop vocal: tight comp, de-ess, short delay",
        eqLowDb = -1.5f, eqMidDb = 2f, eqHighDb = 3f,
        compEnabled = true, compThresholdDb = -22f, compRatio = 5f,
        reverbSend = 0.10f, delaySend = 0.12f, deEssAmount = 0.7f,
    ),
    TrackPreset(
        name = "VOICE-OVER",
        hint = "Podcast / voice-over: warm, dry and steady",
        eqLowDb = -3f, eqMidDb = 2.5f, eqHighDb = 2f,
        compEnabled = true, compThresholdDb = -22f, compRatio = 5f,
        reverbSend = 0.04f, delaySend = 0f, deEssAmount = 0.55f,
    ),
    TrackPreset(
        name = "ACOUSTIC",
        hint = "Acoustic guitar: air, gentle comp, natural room",
        eqLowDb = 1f, eqMidDb = -1f, eqHighDb = 2.5f,
        compEnabled = true, compThresholdDb = -18f, compRatio = 3f,
        reverbSend = 0.22f, delaySend = 0.08f, deEssAmount = 0f,
    ),
    TrackPreset(
        name = "BASS",
        hint = "Bass: low-end weight, controlled dynamics, dry",
        eqLowDb = 4f, eqMidDb = -1f, eqHighDb = -1f,
        compEnabled = true, compThresholdDb = -20f, compRatio = 4f,
        reverbSend = 0f, delaySend = 0f, deEssAmount = 0f,
    ),
    TrackPreset(
        name = "DRUMS",
        hint = "Drum bus / loop: punchy comp, tight room",
        eqLowDb = 2f, eqMidDb = -1.5f, eqHighDb = 1.5f,
        compEnabled = true, compThresholdDb = -14f, compRatio = 6f,
        reverbSend = 0.08f, delaySend = 0f, deEssAmount = 0f,
    ),
    TrackPreset(
        name = "FLAT",
        hint = "Reset EQ, compressor, sends and de-esser",
    ),
)

/** Returns a copy of the track with the preset's channel strip applied. */
fun Track.withPreset(preset: TrackPreset): Track = copy(
    eqLowDb = preset.eqLowDb.coerceIn(-18f, 18f),
    eqMidDb = preset.eqMidDb.coerceIn(-18f, 18f),
    eqHighDb = preset.eqHighDb.coerceIn(-18f, 18f),
    compEnabled = preset.compEnabled,
    compThresholdDb = preset.compThresholdDb.coerceIn(-60f, 0f),
    compRatio = preset.compRatio.coerceIn(1f, 20f),
    reverbSend = preset.reverbSend.coerceIn(0f, 1f),
    delaySend = preset.delaySend.coerceIn(0f, 1f),
    deEssAmount = preset.deEssAmount.coerceIn(0f, 1f),
)

const val MAX_USER_PRESETS = 30
const val MAX_PRESET_NAME = 24

/** Trimmed, length-limited preset name; empty means not usable yet. */
fun cleanPresetName(raw: String): String = raw.trim().take(MAX_PRESET_NAME)

/** One-line summary of a channel strip for saved preset hints. */
fun presetHint(
    eqLowDb: Float,
    eqMidDb: Float,
    eqHighDb: Float,
    compEnabled: Boolean,
    compThresholdDb: Float,
    compRatio: Float,
    reverbSend: Float,
    delaySend: Float,
    deEssAmount: Float,
): String {
    val parts = ArrayList<String>(5)
    parts += String.format(Locale.US, "EQ %+.1f / %+.1f / %+.1f dB", eqLowDb, eqMidDb, eqHighDb)
    parts += if (compEnabled) {
        String.format(Locale.US, "comp %.1f:1 @ %.0f dB", compRatio, compThresholdDb)
    } else {
        "comp off"
    }
    if (deEssAmount > 0.005f) parts += "de-ess " + Math.round(deEssAmount * 100f) + "%"
    if (reverbSend > 0.005f) parts += "room " + Math.round(reverbSend * 100f) + "%"
    if (delaySend > 0.005f) parts += "echo " + Math.round(delaySend * 100f) + "%"
    return parts.joinToString(" · ")
}

/** Captures this track's live channel strip as a reusable user preset. */
fun Track.toPreset(name: String): TrackPreset {
    val clean = cleanPresetName(name)
    val low = eqLowDb.coerceIn(-18f, 18f)
    val mid = eqMidDb.coerceIn(-18f, 18f)
    val high = eqHighDb.coerceIn(-18f, 18f)
    val threshold = compThresholdDb.coerceIn(-60f, 0f)
    val ratio = compRatio.coerceIn(1f, 20f)
    val room = reverbSend.coerceIn(0f, 1f)
    val echo = delaySend.coerceIn(0f, 1f)
    val deEss = deEssAmount.coerceIn(0f, 1f)
    return TrackPreset(
        name = clean,
        hint = presetHint(low, mid, high, compEnabled, threshold, ratio, room, echo, deEss),
        eqLowDb = low,
        eqMidDb = mid,
        eqHighDb = high,
        compEnabled = compEnabled,
        compThresholdDb = threshold,
        compRatio = ratio,
        reverbSend = room,
        delaySend = echo,
        deEssAmount = deEss,
    )
}

/** Adds a saved preset, replacing any existing one with the same name (any case). */
fun upsertUserPreset(existing: List<TrackPreset>, preset: TrackPreset): List<TrackPreset> {
    val clean = cleanPresetName(preset.name)
    if (clean.isEmpty()) return existing
    val cleaned = preset.copy(name = clean)
    val at = existing.indexOfFirst { it.name.equals(clean, ignoreCase = true) }
    return if (at >= 0) {
        existing.toMutableList().also { it[at] = cleaned.copy(name = existing[at].name) }
    } else {
        existing + cleaned
    }
}

/** Removes a saved preset by name (case-insensitive). */
fun deleteUserPreset(existing: List<TrackPreset>, name: String): List<TrackPreset> {
    val clean = cleanPresetName(name)
    if (clean.isEmpty()) return existing
    return existing.filterNot { it.name.equals(clean, ignoreCase = true) }
}
