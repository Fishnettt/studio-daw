package com.studio.data.model

/** A named channel-strip preset: EQ + compressor + sends + de-esser at once. */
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
