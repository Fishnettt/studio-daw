package com.studio.daw

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.studio.audio.AudioEngine
import com.studio.data.ProjectStore
import com.studio.data.UserPresetStore
import com.studio.data.ProjectVersion
import com.studio.data.Mp3Encoder
import com.studio.data.WavFiles
import com.studio.data.model.AutomationPoint
import com.studio.data.model.CLIP_FADE_SMOOTH
import com.studio.data.model.CLIP_STRETCH_MAX
import com.studio.data.model.CLIP_STRETCH_MIN
import com.studio.data.model.CLIP_STRETCH_STEP
import com.studio.data.model.Clip
import com.studio.data.model.CompSegment
import com.studio.data.model.QuantizeGrid
import com.studio.data.model.safeStretch
import com.studio.data.model.applyComp
import com.studio.data.model.withPunchTake
import com.studio.data.model.MASTERING_MIN_DB
import com.studio.data.model.MASTERING_MAX_DB
import com.studio.data.model.Bus
import com.studio.data.model.MAX_BUSES
import com.studio.data.model.addBus
import com.studio.data.model.busIndexFor
import com.studio.data.model.busIndexForBeat
import com.studio.data.model.cleanBusName
import com.studio.data.model.defaultBusName
import com.studio.data.model.removeBusAt
import com.studio.data.model.renameBus
import com.studio.data.model.updateBus
import com.studio.data.model.withBeatBus
import com.studio.data.model.withTrackBus
import com.studio.data.model.MAX_USER_PRESETS
import com.studio.data.model.cleanPresetName
import com.studio.data.model.toPreset
import com.studio.data.model.MAX_TRACKS
import com.studio.data.model.BEAT_SOUNDS
import com.studio.data.model.COMP_ATTACK_DEFAULT_MS
import com.studio.data.model.COMP_ATTACK_MAX_MS
import com.studio.data.model.COMP_ATTACK_MIN_MS
import com.studio.data.model.COMP_KNEE_MAX_DB
import com.studio.data.model.COMP_MAKEUP_MAX_DB
import com.studio.data.model.COMP_RELEASE_MAX_MS
import com.studio.data.model.COMP_RELEASE_MIN_MS
import com.studio.data.model.GATE_ATTACK_MAX_MS
import com.studio.data.model.GATE_ATTACK_MIN_MS
import com.studio.data.model.GATE_DEFAULT_RANGE_DB
import com.studio.data.model.GATE_HOLD_MAX_MS
import com.studio.data.model.GATE_HOLD_MIN_MS
import com.studio.data.model.GATE_RELEASE_MAX_MS
import com.studio.data.model.GATE_RELEASE_MIN_MS
import com.studio.data.model.GATE_DEFAULT_THRESHOLD_DB
import com.studio.data.model.GATE_MAX_DB
import com.studio.data.model.GATE_MIN_DB
import com.studio.data.model.MAX_MARKERS
import com.studio.data.model.SOUND_BUS_MASTER
import com.studio.data.model.busIndexForBeatSound
import com.studio.data.model.soundBusRoute
import com.studio.data.model.withBeatSoundBus
import com.studio.data.model.MASTER_LIMITER_CEILING_MAX_DB
import com.studio.data.model.addMarker
import com.studio.data.model.markerById
import com.studio.data.model.moveMarker
import com.studio.data.model.nextMarkerName
import com.studio.data.model.removeMarker
import com.studio.data.model.renameMarker
import com.studio.data.model.MASTER_LIMITER_CEILING_MIN_DB
import com.studio.data.model.MASTER_LIMITER_DEFAULT_CEILING_DB
import com.studio.data.model.MASTER_LIMITER_DEFAULT_LOOKAHEAD_MS
import com.studio.data.model.MASTER_LIMITER_DEFAULT_RELEASE_MS
import com.studio.data.model.MASTER_LIMITER_DEFAULT_TRUE_PEAK
import com.studio.data.model.MASTER_LIMITER_LOOKAHEAD_MAX_MS
import com.studio.data.model.MASTER_LIMITER_LOOKAHEAD_MIN_MS
import com.studio.data.model.MASTER_LIMITER_RELEASE_MAX_MS
import com.studio.data.model.MASTER_LIMITER_RELEASE_MIN_MS
import com.studio.data.model.BeatPattern
import com.studio.data.model.MelodyPattern
import com.studio.data.model.orderedNotes
import com.studio.data.model.Project
import com.studio.data.model.TempoChange
import com.studio.data.model.Track
import com.studio.data.model.TrackPreset
import com.studio.data.model.withPreset
import com.studio.data.model.TIME_SIGNATURES
import com.studio.data.model.beatPatternMs
import com.studio.data.model.beatStepsFor
import com.studio.data.model.bpmAtMs
import com.studio.data.model.buildTempoMap
import com.studio.data.model.formatBarBeat as tempoBarBeat
import com.studio.data.model.normalizeTimeSignature
import com.studio.data.model.normalizeClipGain
import com.studio.data.model.normalizeTempoChanges
import com.studio.data.model.snapToBeatMs
import com.studio.data.model.snapToGridMs
import com.studio.data.model.stepsPerBar
import com.studio.data.model.tempoMap
import com.studio.data.model.timeSignatureLabel
import com.studio.data.model.automationEndMs
import com.studio.data.model.MidiImportException
import com.studio.data.model.beatToMidi
import com.studio.data.model.importBeatMidi
import com.studio.data.model.importMelodyMidi
import com.studio.data.model.swingValue
import com.studio.data.model.normalizedAutomation
import com.studio.data.model.chainSlot
import com.studio.data.model.soundDelaySend
import com.studio.data.model.soundLevel
import com.studio.data.model.soundMutedAt
import com.studio.data.model.soundPan
import com.studio.data.model.soundReverbSend
import com.studio.data.model.withSoundDelaySend
import com.studio.data.model.withSoundLevel
import com.studio.data.model.withSoundMuted
import com.studio.data.model.withSoundPan
import com.studio.data.model.withSoundReverbSend
import com.studio.data.model.velocityAt
import com.studio.data.model.maxFadeMs
import com.studio.data.model.nudgeValue
import com.studio.data.model.safeFadeInMs
import com.studio.data.model.safeFadeShape
import com.studio.data.model.safeFadeOutMs
import com.studio.data.model.safeSourceOffsetMs
import com.studio.data.model.sourceLengthMs
import com.studio.data.model.totalDurationMs
import com.studio.design.Accent
import com.studio.design.StudioBorder
import com.studio.design.StudioHairline
import com.studio.design.StudioMeterLow
import com.studio.design.StudioMeterMid
import com.studio.design.StudioPanel
import com.studio.design.StudioPanelRaised
import com.studio.design.StudioPanelSunken
import com.studio.design.StudioReadoutLarge
import com.studio.design.StudioReadoutMedium
import com.studio.design.StudioReadoutSmall
import com.studio.design.StudioSectionLabel
import com.studio.design.StudioTextMuted
import com.studio.design.StudioSurface
import com.studio.design.StudioSurfaceElevated
import com.studio.design.StudioTextPrimary
import com.studio.design.StudioTextSecondary
import com.studio.design.StudioTheme
import com.studio.design.TrackColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private const val MIN_SPLIT_MS = 150L
private const val MAX_UNDO = 40
private const val RECORDING_ROLL_MS = 3_600_000L
private const val FADE_STEP_MS = 50L

/** True when audio currently routes to a Bluetooth output (adds audible delay). */
private fun isBluetoothOutput(context: Context): Boolean {
    val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
    return audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { device ->
        device.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            device.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                (device.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                    device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
    }
}

@Composable
fun EditorScreen(
    projectId: String,
    store: ProjectStore,
    presetStore: UserPresetStore,
    initialStatus: String? = null,
    onBack: () -> Unit,
) {
    SystemBarIcons(darkIcons = false)
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var project by remember(projectId) { mutableStateOf(store.loadProject(projectId)) }
    var engineReady by remember(projectId) { mutableStateOf(false) }
    var playing by remember(projectId) { mutableStateOf(false) }
    var recording by remember(projectId) { mutableStateOf(false) }
    // Count-in pre-roll is running: the mic is open but the take is gated.
    var countingIn by remember(projectId) { mutableStateOf(false) }
    // Track id receiving the next take (null = create a new track).
    var punchTrackId by remember(projectId) { mutableStateOf<String?>(null) }
    // Input + output latency reported by the audio backend when the mic opened.
    var measuredLatencyMs by remember(projectId) { mutableFloatStateOf(0f) }
    var activeClipId by remember(projectId) { mutableStateOf<String?>(null) }
    var recordStartMs by remember(projectId) { mutableStateOf(0L) }
    var playheadMs by remember(projectId) { mutableStateOf(0L) }
    var loopEnabled by rememberSaveable(projectId) { mutableStateOf(false) }
    var dpPerSecond by rememberSaveable(projectId) { mutableFloatStateOf(48f) }
    var timelineWidthPx by remember { mutableStateOf(0) }
    var selectedClip by remember(projectId) { mutableStateOf<ClipRef?>(null) }
    var status by remember(projectId) { mutableStateOf(initialStatus) }
    var userPresets by remember(projectId) { mutableStateOf(presetStore.list()) }
    var menuOpen by remember { mutableStateOf(false) }
    var newTrackOpen by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var tempoMapOpen by remember { mutableStateOf(false) }
    // Studio section: 0 = Beat, 1 = Record (arrangement), 2 = Mix. Simple mode is default.
    var section by rememberSaveable(projectId) { mutableStateOf(0) }
    var beatPage by rememberSaveable(projectId) { mutableStateOf(0) }
    var midiImportTarget by remember { mutableStateOf(0) }
    var proMode by rememberSaveable { mutableStateOf(false) }
    var masterPeak by remember { mutableFloatStateOf(0f) }
    var trackPeaks by remember { mutableStateOf(List(MAX_TRACKS) { 0f }) }
    var helpOpen by remember { mutableStateOf(false) }
    var renameProjectOpen by remember { mutableStateOf(false) }
    var trackSheetIndex by remember { mutableStateOf<Int?>(null) }
    var drumMixerOpen by remember { mutableStateOf(false) }
    var limiterOpen by remember { mutableStateOf(false) }
    var markerEditId by remember { mutableStateOf<String?>(null) }
    var automationTrackIndex by remember { mutableStateOf<Int?>(null) }
    var masterAutoOpen by remember { mutableStateOf(false) }
    var masteringOpen by remember { mutableStateOf(false) }
    var compTrackIndex by remember { mutableStateOf<Int?>(null) }
    var tuneClipRef by remember { mutableStateOf<ClipRef?>(null) }
    var stretchClipRef by remember { mutableStateOf<ClipRef?>(null) }
    var tuning by remember { mutableStateOf(false) }
    var normalizingClip by remember { mutableStateOf(false) }
    var reversingClip by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var freezingTrackId by remember { mutableStateOf<String?>(null) }
    var exportResult by remember { mutableStateOf<ExportResult?>(null) }
    var exportOptionsOpen by remember { mutableStateOf(false) }
    var historyOpen by remember { mutableStateOf(false) }
    var historyVersions by remember(projectId) { mutableStateOf<List<ProjectVersion>>(emptyList()) }
    var restoreVersion by remember { mutableStateOf<ProjectVersion?>(null) }
    val undoStack = remember(projectId) { mutableStateListOf<Project>() }
    val redoStack = remember(projectId) { mutableStateListOf<Project>() }

    fun pushHistory(prev: Project) {
        undoStack.add(prev)
        while (undoStack.size > MAX_UNDO) undoStack.removeAt(0)
        redoStack.clear()
    }

    /** Commits a user-visible project edit into undo history and saves it. */
    fun commit(newProject: Project) {
        val prev = project ?: return
        if (newProject == prev) return
        pushHistory(prev)
        project = store.saveProject(newProject)
    }

    fun mutateTrack(index: Int, transform: (Track) -> Track): Project? {
        val current = project ?: return null
        val track = current.tracks.getOrNull(index) ?: return null
        if (track.frozen) {
            status = track.name + " is frozen. Open Track options to unfreeze it."
            return null
        }
        val updated = store.updateTrack(current.id, track.id, transform) ?: return null
        project = updated
        return updated
    }

    fun changeVolume(index: Int, value: Float) {
        val v = value.coerceIn(0f, 1f)
        mutateTrack(index) { it.copy(volume = v) }
        AudioEngine.setTrackGain(index, v)
    }

    fun changePan(index: Int, value: Float) {
        val p = value.coerceIn(-1f, 1f)
        mutateTrack(index) { it.copy(pan = p) }
        AudioEngine.setTrackPan(index, p)
    }

    fun changeMasterVolume(value: Float) {
        val v = value.coerceIn(0f, 1f)
        val current = project ?: return
        project = store.saveProject(current.copy(masterVolume = v))
        AudioEngine.setMasterGain(v)
    }

    fun changeMasterEq(low: Float, mid: Float, high: Float) {
        val current = project ?: return
        val l = low.coerceIn(-12f, 12f)
        val m = mid.coerceIn(-12f, 12f)
        val h = high.coerceIn(-12f, 12f)
        project = store.saveProject(
            current.copy(masterEqLowDb = l, masterEqMidDb = m, masterEqHighDb = h),
        )
        AudioEngine.setMasterEq(l, m, h)
    }

    fun changeEq(index: Int, low: Float, mid: Float, high: Float) {
        mutateTrack(index) { it.copy(eqLowDb = low, eqMidDb = mid, eqHighDb = high) }
        AudioEngine.setTrackEq(index, low, mid, high)
    }

    fun changeComp(index: Int, enabled: Boolean, thresholdDb: Float, ratio: Float) {
        val t = thresholdDb.coerceIn(-60f, 0f)
        val r = ratio.coerceIn(1f, 20f)
        mutateTrack(index) {
            it.copy(compEnabled = enabled, compThresholdDb = t, compRatio = r)
        }
        AudioEngine.setTrackComp(index, enabled, t, r)
    }

    fun changeCompAttack(index: Int, value: Float) {
        val track = project?.tracks?.getOrNull(index) ?: return
        val v = value.coerceIn(COMP_ATTACK_MIN_MS, COMP_ATTACK_MAX_MS)
        mutateTrack(index) { it.copy(compAttackMs = v) } ?: return
        AudioEngine.setTrackCompTiming(index, v, track.compReleaseMs, track.compKneeDb)
    }

    fun changeCompRelease(index: Int, value: Float) {
        val track = project?.tracks?.getOrNull(index) ?: return
        val v = value.coerceIn(COMP_RELEASE_MIN_MS, COMP_RELEASE_MAX_MS)
        mutateTrack(index) { it.copy(compReleaseMs = v) } ?: return
        AudioEngine.setTrackCompTiming(index, track.compAttackMs, v, track.compKneeDb)
    }

    fun changeCompKnee(index: Int, value: Float) {
        val track = project?.tracks?.getOrNull(index) ?: return
        val v = value.coerceIn(0f, COMP_KNEE_MAX_DB)
        mutateTrack(index) { it.copy(compKneeDb = v) } ?: return
        AudioEngine.setTrackCompTiming(index, track.compAttackMs, track.compReleaseMs, v)
    }

    fun changeCompMakeup(index: Int, value: Float) {
        val v = value.coerceIn(0f, COMP_MAKEUP_MAX_DB)
        mutateTrack(index) { it.copy(compMakeupDb = v) } ?: return
        AudioEngine.setTrackCompMakeup(index, v)
    }

    fun changeCompEnabled(index: Int, enabled: Boolean) {
        val track = project?.tracks?.getOrNull(index) ?: return
        changeComp(index, enabled, track.compThresholdDb, track.compRatio)
    }

    fun changeCompThreshold(index: Int, value: Float) {
        val track = project?.tracks?.getOrNull(index) ?: return
        changeComp(index, track.compEnabled, value, track.compRatio)
    }

    fun changeCompRatio(index: Int, value: Float) {
        val track = project?.tracks?.getOrNull(index) ?: return
        changeComp(index, track.compEnabled, track.compThresholdDb, value)
    }

    fun changeGateEnabled(index: Int, enabled: Boolean) {
        val track = project?.tracks?.getOrNull(index) ?: return
        val updated = mutateTrack(index) { it.copy(gateEnabled = enabled) } ?: return
        AudioEngine.setTrackGateEnabled(index, enabled)
        val name = updated.tracks.getOrNull(index)?.name?.ifBlank { "Track " + (index + 1) }
            ?: "Track"
        status = name + if (enabled) ": noise gate on." else ": noise gate off."
    }

    fun changeGateThreshold(index: Int, value: Float) {
        val track = project?.tracks?.getOrNull(index) ?: return
        val v = value.coerceIn(GATE_MIN_DB, GATE_MAX_DB)
        mutateTrack(index) { it.copy(gateThresholdDb = v) } ?: return
        AudioEngine.setTrackGate(index, v, track.gateRangeDb)
    }

    fun changeGateRange(index: Int, value: Float) {
        val track = project?.tracks?.getOrNull(index) ?: return
        val v = value.coerceIn(GATE_MIN_DB, GATE_MAX_DB)
        mutateTrack(index) { it.copy(gateRangeDb = v) } ?: return
        AudioEngine.setTrackGate(index, track.gateThresholdDb, v)
    }

    fun changeGateAttack(index: Int, value: Float) {
        val track = project?.tracks?.getOrNull(index) ?: return
        val v = value.coerceIn(GATE_ATTACK_MIN_MS, GATE_ATTACK_MAX_MS)
        mutateTrack(index) { it.copy(gateAttackMs = v) } ?: return
        AudioEngine.setTrackGateTiming(index, v, track.gateHoldMs, track.gateReleaseMs)
    }

    fun changeGateHold(index: Int, value: Float) {
        val track = project?.tracks?.getOrNull(index) ?: return
        val v = value.coerceIn(GATE_HOLD_MIN_MS, GATE_HOLD_MAX_MS)
        mutateTrack(index) { it.copy(gateHoldMs = v) } ?: return
        AudioEngine.setTrackGateTiming(index, track.gateAttackMs, v, track.gateReleaseMs)
    }

    fun changeGateRelease(index: Int, value: Float) {
        val track = project?.tracks?.getOrNull(index) ?: return
        val v = value.coerceIn(GATE_RELEASE_MIN_MS, GATE_RELEASE_MAX_MS)
        mutateTrack(index) { it.copy(gateReleaseMs = v) } ?: return
        AudioEngine.setTrackGateTiming(index, track.gateAttackMs, track.gateHoldMs, v)
    }

    fun changeDeEss(index: Int, value: Float) {
        val v = value.coerceIn(0f, 1f)
        mutateTrack(index) { it.copy(deEssAmount = v) }
        AudioEngine.setTrackDeEss(index, v)
    }

    fun applyTrackPreset(index: Int, preset: TrackPreset) {
        val updated = mutateTrack(index) { it.withPreset(preset) } ?: return
        val track = updated.tracks.getOrNull(index) ?: return
        AudioEngine.setTrackEq(index, track.eqLowDb, track.eqMidDb, track.eqHighDb)
        AudioEngine.setTrackComp(index, track.compEnabled, track.compThresholdDb, track.compRatio)
        AudioEngine.setTrackSends(index, track.reverbSend, track.delaySend)
        AudioEngine.setTrackDeEss(index, track.deEssAmount)
        status = (track.name.ifBlank { "Track ${index + 1}" }) + ": " + preset.name + " preset applied."
    }

    fun addBus() {
        val current = project ?: return
        if (current.buses.size >= MAX_BUSES) {
            status = "Bus limit (" + MAX_BUSES + ") reached — delete a bus first."
            return
        }
        val bus = Bus(id = UUID.randomUUID().toString(), name = defaultBusName(current.buses))
        commit(current.addBus(bus))
        status = bus.name + " added — assign tracks in Track options → Bus routing."
    }

    fun newBusForTrack(index: Int) {
        val current = project ?: return
        val track = current.tracks.getOrNull(index) ?: return
        if (current.buses.size >= MAX_BUSES) {
            status = "Bus limit (" + MAX_BUSES + ") reached — delete a bus first."
            return
        }
        val bus = Bus(id = UUID.randomUUID().toString(), name = defaultBusName(current.buses))
        val next = current.addBus(bus).withTrackBus(index, bus.id)
        commit(next)
        val name = track.name.ifBlank { "Track " + (index + 1) }
        status = bus.name + " added · " + name + " routed to it."
    }

    fun assignTrackBus(index: Int, busId: String?) {
        val current = project ?: return
        val track = current.tracks.getOrNull(index) ?: return
        if (track.busId == busId) return
        val target = busId?.let { id -> current.buses.firstOrNull { it.id == id } ?: return }
        if (busId != null && current.buses.none { it.id == busId }) return
        commit(current.withTrackBus(index, busId))
        val name = track.name.ifBlank { "Track " + (index + 1) }
        status = if (target != null) {
            name + " routed to " + target.name + "."
        } else {
            name + " routed to Master."
        }
    }

    fun assignBeatBus(busId: String?) {
        val current = project ?: return
        if (recording || exporting) {
            status = "Stop recording or exporting before rerouting the beat."
            return
        }
        if (current.beat.busId == busId) return
        val target = busId?.let { id -> current.buses.firstOrNull { it.id == id } ?: return }
        commit(current.withBeatBus(busId))
        status = if (target != null) {
            "Beat routed to " + target.name + "."
        } else {
            "Beat routed to Master."
        }
    }

    fun assignDrumBus(sound: Int, route: String) {
        val current = project ?: return
        if (recording || exporting) {
            status = "Stop recording or exporting before rerouting a drum."
            return
        }
        if (sound !in 0 until BEAT_SOUNDS) return
        if (current.beat.soundBusRoute(sound) == route) return
        val next = current.withBeatSoundBus(sound, route)
        if (next == current) return
        commit(next)
        val target = when {
            route.isEmpty() -> "the Beat strip"
            route == SOUND_BUS_MASTER -> "Master"
            else -> current.buses.firstOrNull { it.id == route }?.name ?: "Master"
        }
        status = "Drum " + (sound + 1) + " routed to " + target + "."
    }

    fun renameBus(index: Int, rawName: String) {
        val current = project ?: return
        val bus = current.buses.getOrNull(index) ?: return
        val clean = cleanBusName(rawName)
        if (clean.isEmpty() || clean == bus.name) return
        commit(current.renameBus(index, clean))
        status = "Bus renamed: " + clean + "."
    }

    fun deleteBus(index: Int) {
        if (recording || exporting) {
            status = "Stop recording or exporting before deleting a bus."
            return
        }
        val current = project ?: return
        val bus = current.buses.getOrNull(index) ?: return
        val routed = current.tracks.count { it.busId == bus.id }
        commit(current.removeBusAt(index))
        status = bus.name + " deleted — " + routed + " track" + (if (routed == 1) "" else "s") +
            " back on Master. Undo brings it back."
    }

    fun changeBusVolume(index: Int, value: Float) {
        val current = project ?: return
        val bus = current.buses.getOrNull(index) ?: return
        val v = value.coerceIn(0f, 1f)
        project = store.saveProject(current.updateBus(bus.id) { it.copy(volume = v) })
        AudioEngine.setBusGain(index, v)
    }

    fun changeBusPan(index: Int, value: Float) {
        val current = project ?: return
        val bus = current.buses.getOrNull(index) ?: return
        val p = value.coerceIn(-1f, 1f)
        project = store.saveProject(current.updateBus(bus.id) { it.copy(pan = p) })
        AudioEngine.setBusPan(index, p)
    }

    fun toggleBusMute(index: Int) {
        val current = project ?: return
        val bus = current.buses.getOrNull(index) ?: return
        val next = !bus.muted
        commit(current.updateBus(bus.id) { it.copy(muted = next) })
        AudioEngine.setBusMuted(index, next)
        status = bus.name + if (next) " muted." else " unmuted."
    }

    fun toggleBusSolo(index: Int) {
        val current = project ?: return
        val bus = current.buses.getOrNull(index) ?: return
        val next = !bus.solo
        commit(current.updateBus(bus.id) { it.copy(solo = next) })
        AudioEngine.setBusSolo(index, next)
        status = bus.name + if (next) " soloed — other buses are silent." else " solo off."
    }

    fun changeBusEq(index: Int, low: Float, mid: Float, high: Float) {
        val current = project ?: return
        val bus = current.buses.getOrNull(index) ?: return
        val l = low.coerceIn(-12f, 12f)
        val m = mid.coerceIn(-12f, 12f)
        val h = high.coerceIn(-12f, 12f)
        project = store.saveProject(
            current.updateBus(bus.id) { it.copy(eqLowDb = l, eqMidDb = m, eqHighDb = h) },
        )
        AudioEngine.setBusEq(index, l, m, h)
    }

    fun updateBusFx(index: Int, updated: Bus) {
        val current = project ?: return
        val bus = current.buses.getOrNull(index) ?: return
        val clean = updated.copy(
            reverbSend = updated.reverbSend.coerceIn(0f, 1f),
            delaySend = updated.delaySend.coerceIn(0f, 1f),
            compThresholdDb = updated.compThresholdDb.coerceIn(-60f, 0f),
            compRatio = updated.compRatio.coerceIn(1f, 20f),
            compAttackMs = updated.compAttackMs.coerceIn(COMP_ATTACK_MIN_MS, COMP_ATTACK_MAX_MS),
            compReleaseMs = updated.compReleaseMs.coerceIn(COMP_RELEASE_MIN_MS, COMP_RELEASE_MAX_MS),
            compKneeDb = updated.compKneeDb.coerceIn(0f, COMP_KNEE_MAX_DB),
            compMakeupDb = updated.compMakeupDb.coerceIn(0f, COMP_MAKEUP_MAX_DB),
        )
        if (clean == bus) return
        project = store.saveProject(current.updateBus(bus.id) { clean })
        AudioEngine.setBusComp(
            index,
            clean.compEnabled,
            clean.compThresholdDb,
            clean.compRatio,
        )
        AudioEngine.setBusCompTiming(
            index,
            clean.compAttackMs,
            clean.compReleaseMs,
            clean.compKneeDb,
        )
        AudioEngine.setBusCompMakeup(index, clean.compMakeupDb)
        AudioEngine.setBusSends(index, clean.reverbSend, clean.delaySend)
    }

    fun saveUserPreset(index: Int, rawName: String): Boolean {
        val current = project ?: return false
        val track = current.tracks.getOrNull(index) ?: return false
        val clean = cleanPresetName(rawName)
        if (clean.isEmpty()) return false
        val name = track.name.ifBlank { "Track " + (index + 1) }
        if (track.frozen) {
            status = name + " is frozen. Open Track options to unfreeze it before saving its strip."
            return false
        }
        val existing = userPresets.any { it.name.equals(clean, ignoreCase = true) }
        if (!existing && userPresets.size >= MAX_USER_PRESETS) {
            status = "Preset limit (" + MAX_USER_PRESETS + ") reached — delete one first."
            return false
        }
        userPresets = presetStore.save(track.toPreset(clean))
        val stored = userPresets.firstOrNull { it.name.equals(clean, ignoreCase = true) }?.name ?: clean
        status = (if (existing) "Preset updated: " else "Preset saved: ") + stored + " · " + name + "."
        return true
    }

    fun deleteUserPreset(name: String) {
        val clean = cleanPresetName(name)
        if (clean.isEmpty()) return
        userPresets = presetStore.delete(clean)
        status = "Preset deleted: " + clean + "."
    }

    fun changeSends(index: Int, reverb: Float, delay: Float) {
        val r = reverb.coerceIn(0f, 1f)
        val d = delay.coerceIn(0f, 1f)
        mutateTrack(index) { it.copy(reverbSend = r, delaySend = d) }
        AudioEngine.setTrackSends(index, r, d)
    }

    fun changeReverbSend(index: Int, value: Float) {
        val track = project?.tracks?.getOrNull(index) ?: return
        changeSends(index, value, track.delaySend)
    }

    fun changeDelaySend(index: Int, value: Float) {
        val track = project?.tracks?.getOrNull(index) ?: return
        changeSends(index, track.reverbSend, value)
    }

    fun applyMastering(trimDb: Float, targetLufs: Float) {
        val current = project ?: return
        val trim = trimDb.coerceIn(MASTERING_MIN_DB, MASTERING_MAX_DB)
        commit(current.copy(masteringGainDb = trim, limiterEnabled = true))
        AudioEngine.setMasterTrimDb(trim)
        AudioEngine.setLimiterEnabled(true)
        AudioEngine.setMasterGain(current.masterVolume)
        val sign = if (trim >= 0f) "+" else ""
        status = "Mastered: trim " + sign + String.format(java.util.Locale.US, "%.1f", trim) +
            " dB · target " + targetLufs.toInt() + " LUFS · limiter on."
    }

    fun clearMasteringTrim() {
        val current = project ?: return
        if (current.masteringGainDb == 0f) return
        commit(current.copy(masteringGainDb = 0f))
        AudioEngine.setMasterTrimDb(0f)
        AudioEngine.setMasterGain(current.masterVolume)
        status = "Mastering trim cleared — mix is back at 0 dB trim."
    }

    fun addMarkerAtPlayhead() {
        val current = project ?: return
        if (recording || exporting) {
            status = "Stop recording or exporting before adding a marker."
            return
        }
        if (current.markers.size >= MAX_MARKERS) {
            status = "Marker limit reached (" + MAX_MARKERS + "). Delete one to add another."
            return
        }
        val position = playheadMs.coerceAtLeast(0L)
        if (current.markers.any { abs(it.positionMs - position) < 100L }) {
            status = "A marker is already here — move the playhead or edit that marker."
            return
        }
        val name = nextMarkerName(current.markers)
        val id = "mk_" + java.util.UUID.randomUUID().toString().take(8)
        val next = current.addMarker(id, name, position)
        if (next == current) return
        commit(next)
        status = "Marker \"" + name + "\" added at " + formatTimer(position) + "."
    }

    fun renameMarkerTo(id: String, name: String) {
        val current = project ?: return
        val next = current.renameMarker(id, name)
        if (next == current) return
        commit(next)
        val marker = next.markerById(id) ?: return
        status = "Marker renamed to \"" + marker.name + "\"."
    }

    fun moveMarkerToPlayhead(id: String, name: String) {
        val current = project ?: return
        if (recording || exporting) {
            status = "Stop recording or exporting before moving a marker."
            return
        }
        val position = playheadMs.coerceAtLeast(0L)
        val next = current.renameMarker(id, name).moveMarker(id, position)
        if (next == current) return
        markerEditId = null
        commit(next)
        val marker = next.markerById(id) ?: return
        status = "Marker \"" + marker.name + "\" moved to " + formatTimer(position) + "."
    }

    fun deleteMarkerById(id: String) {
        val current = project ?: return
        val marker = current.markerById(id) ?: return
        val next = current.removeMarker(id)
        if (next == current) return
        markerEditId = null
        commit(next)
        status = "Marker \"" + marker.name + "\" deleted — Undo restores it."
    }

    fun changeLimiterCeiling(value: Float) {
        val current = project ?: return
        val ceiling = value.coerceIn(
            MASTER_LIMITER_CEILING_MIN_DB,
            MASTER_LIMITER_CEILING_MAX_DB,
        )
        if (ceiling == current.limiterCeilingDb) return
        project = store.saveProject(current.copy(limiterCeilingDb = ceiling))
        AudioEngine.setLimiterSettings(
            ceiling,
            current.limiterReleaseMs,
            current.limiterLookaheadMs,
            current.limiterTruePeak,
        )
    }

    fun changeLimiterRelease(value: Float) {
        val current = project ?: return
        val release = value.coerceIn(
            MASTER_LIMITER_RELEASE_MIN_MS,
            MASTER_LIMITER_RELEASE_MAX_MS,
        )
        if (release == current.limiterReleaseMs) return
        project = store.saveProject(current.copy(limiterReleaseMs = release))
        AudioEngine.setLimiterSettings(
            current.limiterCeilingDb,
            release,
            current.limiterLookaheadMs,
            current.limiterTruePeak,
        )
    }

    fun changeLimiterLookahead(value: Float) {
        val current = project ?: return
        val lookahead = value.coerceIn(
            MASTER_LIMITER_LOOKAHEAD_MIN_MS,
            MASTER_LIMITER_LOOKAHEAD_MAX_MS,
        )
        if (lookahead == current.limiterLookaheadMs) return
        project = store.saveProject(current.copy(limiterLookaheadMs = lookahead))
        AudioEngine.setLimiterSettings(
            current.limiterCeilingDb,
            current.limiterReleaseMs,
            lookahead,
            current.limiterTruePeak,
        )
    }

    fun changeLimiterTruePeak(enabled: Boolean) {
        val current = project ?: return
        if (enabled == current.limiterTruePeak) return
        project = store.saveProject(current.copy(limiterTruePeak = enabled))
        AudioEngine.setLimiterSettings(
            current.limiterCeilingDb,
            current.limiterReleaseMs,
            current.limiterLookaheadMs,
            enabled,
        )
    }

    fun resetLimiterSettings() {
        val current = project ?: return
        if (current.limiterCeilingDb == MASTER_LIMITER_DEFAULT_CEILING_DB &&
            current.limiterReleaseMs == MASTER_LIMITER_DEFAULT_RELEASE_MS &&
            current.limiterLookaheadMs == MASTER_LIMITER_DEFAULT_LOOKAHEAD_MS &&
            current.limiterTruePeak == MASTER_LIMITER_DEFAULT_TRUE_PEAK
        ) return
        commit(
            current.copy(
                limiterCeilingDb = MASTER_LIMITER_DEFAULT_CEILING_DB,
                limiterReleaseMs = MASTER_LIMITER_DEFAULT_RELEASE_MS,
                limiterLookaheadMs = MASTER_LIMITER_DEFAULT_LOOKAHEAD_MS,
                limiterTruePeak = MASTER_LIMITER_DEFAULT_TRUE_PEAK,
            ),
        )
        AudioEngine.setLimiterSettings(
            MASTER_LIMITER_DEFAULT_CEILING_DB,
            MASTER_LIMITER_DEFAULT_RELEASE_MS,
            MASTER_LIMITER_DEFAULT_LOOKAHEAD_MS,
            MASTER_LIMITER_DEFAULT_TRUE_PEAK,
        )
        status = "Limiter reset to -0.5 dB ceiling, 70 ms release, 2 ms lookahead, true peak on."
    }

    fun toggleLimiter() {
        val current = project ?: return
        val enabled = !current.limiterEnabled
        commit(current.copy(limiterEnabled = enabled))
        AudioEngine.setLimiterEnabled(enabled)
        status = if (enabled) {
            "Master limiter on — peaks are held below clipping."
        } else {
            "Master limiter off — watch the master meter."
        }
    }

    fun toggleMute(index: Int) {
        val current = project ?: return
        val track = current.tracks.getOrNull(index) ?: return
        val next = !track.muted
        commit(
            current.copy(
                tracks = current.tracks.map { if (it.id == track.id) it.copy(muted = next) else it },
            ),
        )
        AudioEngine.setTrackMuted(index, next)
    }

    fun toggleSolo(index: Int) {
        val current = project ?: return
        val track = current.tracks.getOrNull(index) ?: return
        val next = !track.solo
        commit(
            current.copy(
                tracks = current.tracks.map { if (it.id == track.id) it.copy(solo = next) else it },
            ),
        )
        AudioEngine.setTrackSolo(index, next)
    }

    // --- Project level edits ---

    fun renameProject(newName: String) {
        val current = project ?: return
        val trimmed = newName.trim().ifEmpty { current.name }.take(48)
        if (trimmed == current.name) return
        commit(current.copy(name = trimmed))
    }

    fun setBpm(value: Int) {
        val current = project ?: return
        val clamped = value.coerceIn(40, 240)
        if (clamped == current.bpm) return
        val normalized = normalizeTempoChanges(clamped, current.tempoChanges)
        commit(current.copy(bpm = clamped, tempoChanges = normalized))
    }

    fun setTempoMap(raw: List<TempoChange>) {
        val current = project ?: return
        if (recording) {
            status = "Stop recording before changing the tempo map."
            return
        }
        val changes = normalizeTempoChanges(current.bpm, raw)
        if (changes == current.tempoChanges) return
        commit(current.copy(tempoChanges = changes))
        status = if (changes.isEmpty()) {
            "Tempo map cleared · bar 1 at " + current.bpm + " BPM."
        } else {
            "Tempo map: bar 1 " + current.bpm + " BPM · " +
                changes.joinToString(" · ") { it.bpm.toString() + " BPM at bar " + it.bar }
        }
    }

    fun setTimeSignature(numerator: Int, denominator: Int) {
        val current = project ?: return
        if (recording) {
            status = "Stop recording before changing the time signature."
            return
        }
        val (num, den) = normalizeTimeSignature(numerator, denominator)
        if (num == current.timeSignatureNumerator && den == current.timeSignatureDenominator) return
        commit(current.copy(timeSignatureNumerator = num, timeSignatureDenominator = den))
        status = "Time signature " + timeSignatureLabel(num, den) + " — grid " +
            stepsPerBar(num, den) + " steps per bar."
    }

    fun setSnap(enabled: Boolean) {
        val current = project ?: return
        if (current.snapEnabled == enabled) return
        commit(current.copy(snapEnabled = enabled))
    }

    fun setMetronomeEnabled(enabled: Boolean) {
        val current = project ?: return
        if (current.metronomeEnabled == enabled) return
        commit(current.copy(metronomeEnabled = enabled))
    }

    fun pushBeatMixLive(beat: BeatPattern) {
        if (!engineReady) return
        AudioEngine.setBeatGain(beat.gain)
        AudioEngine.setBeatPan(beat.pan)
        AudioEngine.setBeatEq(beat.eqLowDb, beat.eqMidDb, beat.eqHighDb)
        AudioEngine.setBeatSends(beat.reverbSend, beat.delaySend)
    }

    fun pushDrumsLive(beat: BeatPattern) {
        if (!engineReady) return
        for (snd in 0 until BEAT_SOUNDS) {
            AudioEngine.setDrumLevel(snd, beat.soundLevel(snd))
            AudioEngine.setDrumMuted(snd, beat.soundMutedAt(snd))
            AudioEngine.setDrumMix(
                snd,
                beat.soundPan(snd),
                beat.soundReverbSend(snd),
                beat.soundDelaySend(snd),
            )
        }
    }

    fun drumsChanged(a: BeatPattern, b: BeatPattern): Boolean =
        a.soundLevels != b.soundLevels || a.soundMuted != b.soundMuted ||
            a.soundPans != b.soundPans || a.soundReverbSends != b.soundReverbSends ||
            a.soundDelaySends != b.soundDelaySends

    fun setBeat(newBeat: BeatPattern, message: String? = null) {
        val current = project ?: return
        if (recording) {
            status = "Stop recording before changing the beat."
            return
        }
        if (newBeat == current.beat) return
        pushBeatMixLive(newBeat)
        if (drumsChanged(current.beat, newBeat)) pushDrumsLive(newBeat)
        commit(current.copy(beat = newBeat))
        if (message != null) status = message
    }

    fun setMelody(newMelody: MelodyPattern, message: String? = null) {
        val current = project ?: return
        if (recording) {
            status = "Stop recording before editing the melody."
            return
        }
        if (newMelody == current.melody) return
        commit(current.copy(melody = newMelody))
        if (message != null) status = message
    }

    fun changeDrumLevel(sound: Int, level: Float) {
        val current = project ?: return
        if (recording) {
            status = "Stop recording before changing the drum mix."
            return
        }
        val next = current.beat.withSoundLevel(sound, level)
        if (next == current.beat) return
        pushDrumsLive(next)
        project = store.saveProject(current.copy(beat = next))
    }

    fun changeDrumPan(sound: Int, pan: Float) {
        val current = project ?: return
        if (recording) {
            status = "Stop recording before changing the drum mix."
            return
        }
        val next = current.beat.withSoundPan(sound, pan)
        if (next == current.beat) return
        pushDrumsLive(next)
        project = store.saveProject(current.copy(beat = next))
    }

    fun changeDrumReverb(sound: Int, send: Float) {
        val current = project ?: return
        if (recording) {
            status = "Stop recording before changing the drum mix."
            return
        }
        val next = current.beat.withSoundReverbSend(sound, send)
        if (next == current.beat) return
        pushDrumsLive(next)
        project = store.saveProject(current.copy(beat = next))
    }

    fun changeDrumDelay(sound: Int, send: Float) {
        val current = project ?: return
        if (recording) {
            status = "Stop recording before changing the drum mix."
            return
        }
        val next = current.beat.withSoundDelaySend(sound, send)
        if (next == current.beat) return
        pushDrumsLive(next)
        project = store.saveProject(current.copy(beat = next))
    }

    fun toggleDrumMute(sound: Int) {
        val current = project ?: return
        if (recording) {
            status = "Stop recording before changing the drum mix."
            return
        }
        val next = !current.beat.soundMutedAt(sound)
        val updated = current.beat.withSoundMuted(sound, next)
        pushDrumsLive(updated)
        commit(current.copy(beat = updated))
        status = "Drum " + (sound + 1) + if (next) " muted." else " unmuted."
    }

    /** Live mixer-strip edit of the beat bus (saved with the project, no undo step per tick). */
    fun changeBeatMix(transform: (BeatPattern) -> BeatPattern) {
        val current = project ?: return
        if (recording) {
            status = "Stop recording before changing the beat."
            return
        }
        val next = transform(current.beat)
        if (next == current.beat) return
        pushBeatMixLive(next)
        project = store.saveProject(current.copy(beat = next))
    }

    fun setCountInBars(bars: Int) {
        val current = project ?: return
        val clamped = bars.coerceIn(0, 2)
        if (clamped == current.countInBars) return
        commit(current.copy(countInBars = clamped))
    }

    fun setRecordOffsetMs(offset: Int) {
        val current = project ?: return
        val clamped = offset.coerceIn(-100, 100)
        if (clamped == current.recordOffsetMs) return
        commit(current.copy(recordOffsetMs = clamped))
    }

    // --- Track edits ---

    fun setAutomation(index: Int, lane: AutoLane, raw: List<AutomationPoint>) {
        val current = project ?: return
        val track = current.tracks.getOrNull(index) ?: return
        val points = when (lane) {
            AutoLane.Volume -> raw.normalizedAutomation()
            AutoLane.Pan -> raw.normalizedAutomation(-1f, 1f)
            AutoLane.Reverb, AutoLane.Delay -> raw.normalizedAutomation(0f, 1f)
        }
        val existing = when (lane) {
            AutoLane.Volume -> track.automation
            AutoLane.Pan -> track.panAutomation
            AutoLane.Reverb -> track.reverbAutomation
            AutoLane.Delay -> track.delayAutomation
        }
        if (points == existing) return
        commit(
            current.copy(
                tracks = current.tracks.map {
                    if (it.id != track.id) {
                        it
                    } else when (lane) {
                        AutoLane.Volume -> it.copy(automation = points)
                        AutoLane.Pan -> it.copy(panAutomation = points)
                        AutoLane.Reverb -> it.copy(reverbAutomation = points)
                        AutoLane.Delay -> it.copy(delayAutomation = points)
                    }
                },
            ),
        )
        status = if (points.isEmpty()) {
            lane.title + " automation cleared on " + track.name + "."
        } else {
            "Automation: " + points.size + " points · " + lane.title.lowercase() + " · " + track.name + "."
        }
    }

    fun setMasterAutomation(raw: List<AutomationPoint>) {
        val current = project ?: return
        val points = raw.normalizedAutomation(0f, 1f)
        if (points == current.masterAutomation) return
        commit(current.copy(masterAutomation = points))
        status = if (points.isEmpty()) {
            "Master automation cleared."
        } else {
            "Automation: " + points.size + " points · master."
        }
    }

    fun setBusAutomation(index: Int, lane: AutoLane, raw: List<AutomationPoint>) {
        val current = project ?: return
        val bus = current.buses.getOrNull(index) ?: return
        val points = when (lane) {
            AutoLane.Volume -> raw.normalizedAutomation(0f, 1.5f)
            AutoLane.Pan -> raw.normalizedAutomation(-1f, 1f)
            AutoLane.Reverb, AutoLane.Delay -> raw.normalizedAutomation(0f, 1f)
        }
        val existing = when (lane) {
            AutoLane.Volume -> bus.automation
            AutoLane.Pan -> bus.panAutomation
            AutoLane.Reverb -> bus.reverbAutomation
            AutoLane.Delay -> bus.delayAutomation
        }
        if (points == existing) return
        project = store.saveProject(
            current.updateBus(bus.id) {
                when (lane) {
                    AutoLane.Volume -> it.copy(automation = points)
                    AutoLane.Pan -> it.copy(panAutomation = points)
                    AutoLane.Reverb -> it.copy(reverbAutomation = points)
                    AutoLane.Delay -> it.copy(delayAutomation = points)
                }
            },
        )
        val label = bus.name.ifBlank { "Bus " + (index + 1) }
        status = if (points.isEmpty()) {
            "Bus automation cleared on " + label + " · " + lane.title + "."
        } else {
            "Automation: " + points.size + " points · " + lane.title.lowercase() + " · " + label + "."
        }
    }

    fun renameTrack(index: Int, newName: String) {
        val current = project ?: return
        val track = current.tracks.getOrNull(index) ?: return
        val trimmed = newName.trim().ifEmpty { track.name }.take(32)
        if (trimmed == track.name) return
        commit(current.copy(tracks = current.tracks.map { if (it.id == track.id) it.copy(name = trimmed) else it }))
    }

    fun recolorTrack(index: Int, colorIndex: Int) {
        val current = project ?: return
        val track = current.tracks.getOrNull(index) ?: return
        if (track.colorIndex == colorIndex) return
        commit(
            current.copy(
                tracks = current.tracks.map { if (it.id == track.id) it.copy(colorIndex = colorIndex) else it },
            ),
        )
    }

    fun duplicateTrack(index: Int) {
        if (recording) {
            status = "Stop recording before changing tracks."
            return
        }
        val current = project ?: return
        if (current.tracks.size >= MAX_TRACKS) {
            status = "All $MAX_TRACKS tracks are in use. Delete a track to duplicate another."
            return
        }
        val track = current.tracks.getOrNull(index) ?: return
        val copiedClips = track.clips.map {
            it.copy(id = UUID.randomUUID().toString(), groupId = null)
        }
        val usedNames = current.tracks.map { it.name.trim().lowercase() }.toSet()
        val base = (track.name.trim().ifEmpty { "Track" } + " copy").take(24)
        var name = base
        var n = 2
        while (name.lowercase() in usedNames && n < 100) {
            name = (base.take(22) + " " + n)
            n++
        }
        val copy = track.copy(
            id = UUID.randomUUID().toString(),
            name = name,
            clips = copiedClips,
            frozen = false,
            frozenFile = null,
        )
        val list = current.tracks.toMutableList().apply { add(index + 1, copy) }
        selectedClip = null
        trackSheetIndex = null
        commit(current.copy(tracks = list))
        status = "Duplicated track — clips share the same audio file."
    }

    fun moveTrack(index: Int, delta: Int) {
        if (recording) {
            status = "Stop recording before changing tracks."
            return
        }
        val current = project ?: return
        val target = index + delta
        if (index !in current.tracks.indices || target !in current.tracks.indices) return
        val list = current.tracks.toMutableList()
        val item = list.removeAt(index)
        list.add(target, item)
        selectedClip = selectedClip?.let { ref ->
            when (ref.trackIndex) {
                index -> ref.copy(trackIndex = target)
                target -> ref.copy(trackIndex = index)
                else -> ref
            }
        }
        trackSheetIndex = null
        commit(current.copy(tracks = list))
    }

    fun deleteTrack(index: Int) {
        if (recording) {
            status = "Stop recording before deleting a track."
            return
        }
        val current = project ?: return
        if (index !in current.tracks.indices) return
        if (punchTrackId == current.tracks[index].id) punchTrackId = null
        val list = current.tracks.toMutableList().also { it.removeAt(index) }
        selectedClip = selectedClip?.let { ref ->
            when {
                ref.trackIndex == index -> null
                ref.trackIndex > index -> ref.copy(trackIndex = ref.trackIndex - 1)
                else -> ref
            }
        }
        val removing = current.tracks[index]
        if (removing.frozen) store.deleteFrozenFile(current, removing)
        trackSheetIndex = null
        commit(current.copy(tracks = list))
        status = "Track deleted — Undo brings it back until you close the project."
    }

    // --- Clip edits ---

    fun linkNextClip(ref: ClipRef) {
        if (recording) {
            status = "Stop recording before editing clips."
            return
        }
        val current = project ?: return
        val track = current.tracks.getOrNull(ref.trackIndex) ?: return
        if (track.frozen) {
            status = track.name + " is frozen. Open Track options to unfreeze it before editing clips."
            return
        }
        val clip = track.clips.firstOrNull { it.id == ref.clipId } ?: return
        val next = track.clips
            .filter { it.id != clip.id && it.startMs >= clip.startMs }
            .minByOrNull { it.startMs }
        if (next == null) {
            status = "No later clip on this track to link."
            return
        }
        if (next.groupId != null && next.groupId == clip.groupId) {
            status = "These clips are already linked."
            return
        }
        if (clip.groupId != null) {
            val groupMax = track.clips.filter { it.groupId == clip.groupId }.maxOf { it.startMs }
            if (clip.startMs < groupMax) {
                status = "Select the last clip in the group to link another one."
                return
            }
        }
        val merging = clip.groupId ?: next.groupId
        val groupId = merging ?: UUID.randomUUID().toString()
        val touchesFrozen = current.tracks.any { t ->
            t.frozen && t.clips.any { c ->
                c.id == clip.id || c.id == next.id ||
                    (c.groupId != null && (c.groupId == clip.groupId || c.groupId == next.groupId))
            }
        }
        if (touchesFrozen) {
            status = "A frozen track has linked clips here. Unfreeze it first."
            return
        }
        val updatedTracks = current.tracks.map { t ->
            if (t.id == track.id) {
                t.copy(
                    clips = t.clips.map { c ->
                        when {
                            c.id == clip.id || c.id == next.id -> c.copy(groupId = groupId)
                            merging != null && c.groupId == merging -> c.copy(groupId = groupId)
                            else -> c
                        }
                    },
                )
            } else if (merging != null && t.clips.any { c -> c.groupId == merging }) {
                t.copy(
                    clips = t.clips.map { c ->
                        if (c.groupId == merging) c.copy(groupId = groupId) else c
                    },
                )
            } else {
                t
            }
        }
        commit(current.copy(tracks = updatedTracks))
        status = "Clips linked — drag one and they move together."
    }

    fun unlinkClip(ref: ClipRef) {
        if (recording) {
            status = "Stop recording before editing clips."
            return
        }
        val current = project ?: return
        val track = current.tracks.getOrNull(ref.trackIndex) ?: return
        val clip = track.clips.firstOrNull { it.id == ref.clipId } ?: return
        val groupId = clip.groupId ?: return
        val touchesFrozen = current.tracks.any { t ->
            t.frozen && t.clips.any { it.groupId == groupId }
        }
        if (touchesFrozen) {
            status = "A frozen track has linked clips here. Unfreeze it first."
            return
        }
        commit(
            current.copy(
                tracks = current.tracks.map { t ->
                    if (t.clips.none { it.groupId == groupId }) {
                        t
                    } else {
                        t.copy(
                            clips = t.clips.map { c ->
                                if (c.groupId == groupId) c.copy(groupId = null) else c
                            },
                        )
                    }
                },
            ),
        )
        status = "Clips unlinked."
    }

    fun replaceTrackClips(trackIndex: Int, clips: List<Clip>) {
        val current = project ?: return
        val track = current.tracks.getOrNull(trackIndex) ?: return
        if (track.frozen) {
            status = track.name + " is frozen. Open Track options to unfreeze it before editing clips."
            return
        }
        commit(
            current.copy(
                tracks = current.tracks.map { if (it.id == track.id) it.copy(clips = clips) else it },
            ),
        )
    }

    fun setClipGain(ref: ClipRef, deltaDb: Float) {
        if (recording) {
            status = "Stop recording before editing clips."
            return
        }
        val current = project ?: return
        val track = current.tracks.getOrNull(ref.trackIndex) ?: return
        val clip = track.clips.firstOrNull { it.id == ref.clipId } ?: return
        val next = (clip.gainDb + deltaDb).coerceIn(-24f, 12f)
        if (next == clip.gainDb) return
        replaceTrackClips(
            ref.trackIndex,
            track.clips.map { if (it.id == clip.id) it.copy(gainDb = next) else it },
        )
        status = "Clip gain " + formatClipGainDb(next) + " dB."
    }

    fun normalizeClip(ref: ClipRef) {
        if (normalizingClip || tuning || reversingClip) return
        if (recording || exporting) {
            status = "Stop recording before editing clips."
            return
        }
        val current = project ?: return
        val track = current.tracks.getOrNull(ref.trackIndex) ?: return
        if (track.frozen) {
            status = track.name + " is frozen. Open Track options to unfreeze it before normalizing clips."
            return
        }
        val clip = track.clips.firstOrNull { it.id == ref.clipId } ?: return
        val src = store.clipFile(current, clip)
        if (!src.isFile) {
            status = "The clip's audio file is missing."
            return
        }
        val rate = clip.speed.coerceIn(0.5f, 2f) / clip.safeStretch()
        val startMs = clip.safeSourceOffsetMs()
        val spanMs = (clip.durationMs * rate).roundToLong().coerceAtLeast(1L)
        val endMs = startMs + spanMs
        normalizingClip = true
        status = "Measuring clip peak…"
        scope.launch {
            val peak = withContext(Dispatchers.IO) {
                WavFiles.peakLinear(src, startMs, endMs)
            }
            normalizingClip = false
            val result = normalizeClipGain(peak ?: 0f)
            if (result == null) {
                status = "This clip is silent — nothing to normalize."
                return@launch
            }
            val latest = project
            if (latest == null || latest.id != current.id) return@launch
            val latestTrack = latest.tracks.getOrNull(ref.trackIndex) ?: return@launch
            val latestClip = latestTrack.clips.firstOrNull { it.id == clip.id }
            if (latestClip == null || latestClip.file != clip.file) {
                status = "Clip changed while measuring — try again."
                return@launch
            }
            if (latestTrack.frozen) {
                status = latestTrack.name + " is frozen. Unfreeze it before normalizing clips."
                return@launch
            }
            if (latestClip.gainDb == result.gainDb) {
                status = "Clip is already normalized (peak " +
                    String.format(Locale.US, "%.1f", result.peakDb) + " dB)."
                return@launch
            }
            commit(
                latest.copy(
                    tracks = latest.tracks.map {
                        if (it.id == latestTrack.id) {
                            it.copy(
                                clips = it.clips.map { c ->
                                    if (c.id == latestClip.id) {
                                        c.copy(gainDb = result.gainDb)
                                    } else {
                                        c
                                    }
                                },
                            )
                        } else {
                            it
                        }
                    },
                ),
            )
            status = "Clip normalized to -1 dBFS (peak " +
                String.format(Locale.US, "%.1f", result.peakDb) + " dB)." +
                if (result.capped) {
                    " Gain capped at " + formatClipGainDb(result.gainDb) + " dB."
                } else {
                    ""
                }
        }
    }

    fun reverseClip(ref: ClipRef) {
        if (reversingClip || tuning || normalizingClip) return
        if (recording || exporting) {
            status = "Stop recording before reversing clips."
            return
        }
        val current = project ?: return
        val track = current.tracks.getOrNull(ref.trackIndex) ?: return
        if (track.frozen) {
            status = track.name + " is frozen. Open Track options to unfreeze it before reversing clips."
            return
        }
        val clip = track.clips.firstOrNull { it.id == ref.clipId } ?: return
        if (clip.groupId != null) {
            status = "Linked clips: unlink them before reversing a clip."
            return
        }
        val src = store.clipFile(current, clip)
        if (!src.isFile) {
            status = "The clip's audio file is missing."
            return
        }
        if (playing) {
            AudioEngine.pause()
            playing = false
        }
        val descriptor = buildClipRenderDescriptor(current, store, track, clip)
        val newId = UUID.randomUUID().toString()
        val temp = store.newClipFile(current.id, "revtmp-" + newId)
        val out = store.newClipFile(current.id, newId)
        val minMs = clip.durationMs.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        reversingClip = true
        status = "Reversing " + track.name + " clip…"
        scope.launch {
            val renderedMs = withContext(Dispatchers.IO) {
                val ms = AudioEngine.exportWavMinDuration(
                    descriptor,
                    temp.absolutePath,
                    24,
                    minMs,
                )
                if (ms <= 0L) {
                    temp.delete()
                    return@withContext -1L
                }
                val ok = WavFiles.reverseWav(temp, out)
                temp.delete()
                if (!ok) -1L else ms
            }
            reversingClip = false
            if (renderedMs <= 0L) {
                out.delete()
                status = "Could not reverse that clip — try again."
                return@launch
            }
            val latest = project
            if (latest == null || latest.id != current.id) {
                out.delete()
                return@launch
            }
            val latestIdx = latest.tracks.indexOfFirst { it.id == track.id }
            if (latestIdx < 0) {
                out.delete()
                return@launch
            }
            val latestTrack = latest.tracks[latestIdx]
            val latestClip = latestTrack.clips.firstOrNull { it.id == clip.id }
            if (latestClip == null || latestClip != clip || latestTrack.frozen) {
                out.delete()
                status = "Clip changed while reversing — try again."
                return@launch
            }
            val rel = "clips/" + newId + ".wav"
            pushHistory(latest)
            val updated = store.updateTrack(latest.id, latestTrack.id) { t ->
                t.copy(
                    clips = t.clips.map {
                        if (it.id == clip.id) {
                            it.copy(
                                file = rel,
                                durationMs = renderedMs,
                                sourceOffsetMs = 0L,
                                sourceDurationMs = renderedMs,
                                speed = 1f,
                                pitchSemitones = 0f,
                                stretch = 1f,
                            )
                        } else {
                            it
                        }
                    },
                )
            }
            if (updated == null) {
                out.delete()
                status = "Could not save the reversed clip."
                return@launch
            }
            project = updated
            status = "Clip reversed."
        }
    }

    fun toggleClipMuted(ref: ClipRef) {
        if (recording) {
            status = "Stop recording before editing clips."
            return
        }
        val current = project ?: return
        val track = current.tracks.getOrNull(ref.trackIndex) ?: return
        val clip = track.clips.firstOrNull { it.id == ref.clipId } ?: return
        val next = !clip.muted
        replaceTrackClips(
            ref.trackIndex,
            track.clips.map { if (it.id == clip.id) it.copy(muted = next) else it },
        )
        status = if (next) "Clip muted — it stays in place but is silent." else "Clip unmuted."
    }

    fun setClipSpeed(ref: ClipRef, delta: Float) {
        if (recording) {
            status = "Stop recording before editing clips."
            return
        }
        val current = project ?: return
        val track = current.tracks.getOrNull(ref.trackIndex) ?: return
        val clip = track.clips.firstOrNull { it.id == ref.clipId } ?: return
        val oldSpeed = clip.speed.coerceIn(0.5f, 2f)
        val newSpeed = (oldSpeed + delta).coerceIn(0.5f, 2f)
        if (newSpeed == oldSpeed) return
        val available = (clip.sourceLengthMs() - clip.safeSourceOffsetMs()).coerceAtLeast(1L)
        val maxDuration = (available * clip.safeStretch() / newSpeed).toLong().coerceAtLeast(100L)
        val newDuration = (clip.durationMs * oldSpeed / newSpeed)
            .roundToLong()
            .coerceIn(100L, maxDuration)
        val base = clip.copy(speed = newSpeed, durationMs = newDuration)
        val maxFade = base.maxFadeMs()
        val updated = base.copy(
            fadeInMs = base.fadeInMs.coerceAtMost(maxFade),
            fadeOutMs = base.fadeOutMs.coerceAtMost(maxFade),
        )
        replaceTrackClips(
            ref.trackIndex,
            track.clips.map { if (it.id == clip.id) updated else it },
        )
        status = "Clip speed " + (newSpeed * 100f).roundToInt() + "% — pitch follows."
    }

    fun setClipPitch(ref: ClipRef, deltaSemitones: Float) {
        if (recording) {
            status = "Stop recording before editing clips."
            return
        }
        val current = project ?: return
        val track = current.tracks.getOrNull(ref.trackIndex) ?: return
        val clip = track.clips.firstOrNull { it.id == ref.clipId } ?: return
        val next = (clip.pitchSemitones + deltaSemitones).coerceIn(-12f, 12f)
        if (next == clip.pitchSemitones) return
        replaceTrackClips(
            ref.trackIndex,
            track.clips.map { if (it.id == clip.id) it.copy(pitchSemitones = next) else it },
        )
        status = "Clip pitch " + formatClipPitch(next) + " — duration unchanged."
    }

    fun applyClipStretch(
        ref: ClipRef,
        targetRaw: Float,
        exactDurationMs: Long? = null,
        newStartMs: Long? = null,
    ): Float? {
        if (recording) {
            status = "Stop recording before editing clips."
            return null
        }
        val current = project ?: return null
        val track = current.tracks.getOrNull(ref.trackIndex) ?: return null
        val clip = track.clips.firstOrNull { it.id == ref.clipId } ?: return null
        if (track.frozen) {
            status = track.name + " is frozen. Open Track options to unfreeze it before editing clips."
            return null
        }
        val oldStretch = clip.safeStretch()
        val target = targetRaw.coerceIn(CLIP_STRETCH_MIN, CLIP_STRETCH_MAX)
        val newDuration = exactDurationMs
            ?: (clip.durationMs * target / oldStretch).roundToLong()
        val targetStart = (newStartMs ?: clip.startMs).coerceAtLeast(0L)
        if (targetStart != clip.startMs && clip.groupId != null) {
            status = "Linked clips: unlink them before aligning the clip start."
            return null
        }
        if (target == oldStretch && newDuration == clip.durationMs && targetStart == clip.startMs) {
            return null
        }
        val base = clip.copy(
            startMs = targetStart,
            stretch = target,
            durationMs = newDuration.coerceAtLeast(100L),
        )
        val maxFade = base.maxFadeMs()
        val updated = base.copy(
            fadeInMs = base.fadeInMs.coerceAtMost(maxFade),
            fadeOutMs = base.fadeOutMs.coerceAtMost(maxFade),
        )
        replaceTrackClips(
            ref.trackIndex,
            track.clips.map { if (it.id == clip.id) updated else it },
        )
        return target
    }

    fun setClipStretch(ref: ClipRef, delta: Float) {
        val current = project ?: return
        val track = current.tracks.getOrNull(ref.trackIndex) ?: return
        val clip = track.clips.firstOrNull { it.id == ref.clipId } ?: return
        val old = clip.safeStretch()
        val target = ((old + delta) * 100f).roundToInt() / 100f
        val applied = applyClipStretch(ref, target) ?: return
        status = "Clip stretch " + formatClipStretch(applied) + " — length changes, pitch kept."
    }

    fun resetClipStretch(ref: ClipRef) {
        if (applyClipStretch(ref, 1f) != null) {
            status = "Clip stretch reset to 100% — original length."
        }
    }

    fun fitClipToBars(ref: ClipRef, bars: Int) {
        if (recording) {
            status = "Stop recording before editing clips."
            return
        }
        val current = project ?: return
        val track = current.tracks.getOrNull(ref.trackIndex) ?: return
        val clip = track.clips.firstOrNull { it.id == ref.clipId } ?: return
        if (clip.durationMs <= 0L) return
        if (track.frozen) {
            status = track.name + " is frozen. Open Track options to unfreeze it before editing clips."
            return
        }
        val count = bars.coerceIn(1, 16)
        val unit = if (count == 1) "bar" else "bars"
        val num = current.timeSignatureNumerator
        val den = current.timeSignatureDenominator
        val map = current.tempoMap()
        val targetMs = map.beatPatternMs(count, num, den)
        if (targetMs <= 0L) return
        val targetStart = map.snapToGridMs(clip.startMs, QuantizeGrid.BAR, num, den)
        if (targetStart != clip.startMs && clip.groupId != null) {
            status = "Linked clips: unlink them before aligning the clip start."
            return
        }
        val oldStretch = clip.safeStretch()
        val desired = oldStretch * targetMs.toFloat() / clip.durationMs.toFloat()
        val target = desired.coerceIn(CLIP_STRETCH_MIN, CLIP_STRETCH_MAX)
        val limited = kotlin.math.abs(target - desired) > 0.001f
        if (!limited && kotlin.math.abs(clip.durationMs - targetMs) <= 1L &&
            targetStart == clip.startMs
        ) {
            status = "Clip already fits $count $unit and starts on a bar line."
            return
        }
        val applied = applyClipStretch(
            ref,
            target,
            if (limited) null else targetMs,
            targetStart,
        )
        val barPos = map.tempoBarBeat(targetStart, num, den)
        status = when {
            applied == null -> "Clip is at the stretch limit for $count $unit — change Speed first."
            limited -> "Stretch limited to 50–200% — " + formatClipStretch(target) +
                " is the closest fit for $count $unit and start is on bar $barPos. " +
                "Change Speed to fit further."
            else -> "Clip fitted to $count $unit and aligned to bar $barPos — pitch kept."
        }
    }

    fun snapClipStart(ref: ClipRef, grid: QuantizeGrid) {
        if (recording) {
            status = "Stop recording before editing clips."
            return
        }
        val current = project ?: return
        val track = current.tracks.getOrNull(ref.trackIndex) ?: return
        val clip = track.clips.firstOrNull { it.id == ref.clipId } ?: return
        if (track.frozen) {
            status = track.name + " is frozen. Open Track options to unfreeze it before editing clips."
            return
        }
        val num = current.timeSignatureNumerator
        val den = current.timeSignatureDenominator
        val map = current.tempoMap()
        val targetStart = map.snapToGridMs(clip.startMs, grid, num, den).coerceAtLeast(0L)
        if (targetStart == clip.startMs) {
            status = "Clip already starts on the " + grid.description + " grid."
            return
        }
        if (clip.groupId != null) {
            status = "Linked clips: unlink them before aligning the clip start."
            return
        }
        replaceTrackClips(
            ref.trackIndex,
            track.clips.map { if (it.id == clip.id) it.copy(startMs = targetStart) else it },
        )
        status = "Clip start quantized to the " + grid.description + " grid at " +
            map.tempoBarBeat(targetStart, num, den) + "."
    }

    fun editClip(ref: ClipRef, startMs: Long, durationMs: Long, sourceOffsetMs: Long) {
        val current = project ?: return
        val track = current.tracks.getOrNull(ref.trackIndex) ?: return
        val original = track.clips.firstOrNull { it.id == ref.clipId } ?: return
        if (track.frozen) {
            status = track.name + " is frozen. Open Track options to unfreeze it before editing clips."
            return
        }
        val isMove = durationMs == original.durationMs &&
            sourceOffsetMs == original.safeSourceOffsetMs()
        if (isMove && original.groupId != null && !recording) {
            val groupId = original.groupId
            if (current.tracks.any { t -> t.frozen && t.clips.any { it.groupId == groupId } }) {
                status = "A frozen track has linked clips here. Unfreeze it first."
                return
            }
            var delta = startMs.coerceAtLeast(0L) - original.startMs
            var minStart = Long.MAX_VALUE
            current.tracks.forEach { t ->
                t.clips.forEach { c ->
                    if (c.groupId == groupId) minStart = minOf(minStart, c.startMs)
                }
            }
            if (minStart != Long.MAX_VALUE) delta = delta.coerceAtLeast(-minStart)
            if (delta == 0L) return
            commit(
                current.copy(
                    tracks = current.tracks.map { t ->
                        if (t.clips.none { it.groupId == groupId }) {
                            t
                        } else {
                            t.copy(
                                clips = t.clips.map { c ->
                                    if (c.groupId == groupId) {
                                        c.copy(startMs = (c.startMs + delta).coerceAtLeast(0L))
                                    } else {
                                        c
                                    }
                                },
                            )
                        }
                    },
                ),
            )
            return
        }
        val clips = track.clips.map { clip ->
            if (clip.id != ref.clipId) {
                clip
            } else {
                val offset = sourceOffsetMs.coerceIn(0L, (clip.sourceLengthMs() - 1L).coerceAtLeast(0L))
                val sourceAvailable = (clip.sourceLengthMs() - offset).coerceAtLeast(1L)
                val maxDuration = (sourceAvailable * clip.safeStretch() /
                    clip.speed.coerceIn(0.5f, 2f))
                    .toLong()
                    .coerceAtLeast(1L)
                val newDuration = durationMs.coerceIn(1L, maxDuration)
                val maxFade = (newDuration / 2L).coerceIn(0L, 2000L)
                clip.copy(
                    startMs = startMs.coerceAtLeast(0L),
                    durationMs = newDuration,
                    sourceOffsetMs = offset,
                    sourceDurationMs = clip.sourceLengthMs(),
                    fadeInMs = clip.safeFadeInMs().coerceAtMost(maxFade),
                    fadeOutMs = clip.safeFadeOutMs().coerceAtMost(maxFade),
                )
            }
        }
        replaceTrackClips(ref.trackIndex, clips)
    }

    fun setClipFade(ref: ClipRef, fadeIn: Boolean, deltaMs: Long) {
        if (recording) {
            status = "Stop recording before editing clips."
            return
        }
        val current = project ?: return
        val track = current.tracks.getOrNull(ref.trackIndex) ?: return
        val clip = track.clips.firstOrNull { it.id == ref.clipId } ?: return
        val maxFade = clip.maxFadeMs()
        val updated = if (fadeIn) {
            clip.copy(fadeInMs = (clip.safeFadeInMs() + deltaMs).coerceIn(0L, maxFade))
        } else {
            clip.copy(fadeOutMs = (clip.safeFadeOutMs() + deltaMs).coerceIn(0L, maxFade))
        }
        if (updated.fadeInMs == clip.fadeInMs && updated.fadeOutMs == clip.fadeOutMs) return
        replaceTrackClips(ref.trackIndex, track.clips.map { if (it.id == clip.id) updated else it })
        status = when {
            fadeIn && updated.fadeInMs == 0L -> "Fade in off."
            fadeIn -> "Fade in " + updated.fadeInMs + " ms."
            updated.fadeOutMs == 0L -> "Fade out off."
            else -> "Fade out " + updated.fadeOutMs + " ms."
        }
    }

    fun setClipFadeShape(ref: ClipRef, shape: Int) {
        if (recording) {
            status = "Stop recording before editing clips."
            return
        }
        val current = project ?: return
        val track = current.tracks.getOrNull(ref.trackIndex) ?: return
        if (track.frozen) {
            status = track.name + " is frozen. Open Track options to unfreeze it before editing clips."
            return
        }
        val clip = track.clips.firstOrNull { it.id == ref.clipId } ?: return
        val next = shape.coerceIn(0, 1)
        if (clip.safeFadeShape() == next) return
        replaceTrackClips(
            ref.trackIndex,
            track.clips.map { if (it.id == clip.id) it.copy(fadeShape = next) else it },
        )
        status = if (next == CLIP_FADE_SMOOTH) "Fade curve: smooth." else "Fade curve: linear."
    }

    fun splitClip(ref: ClipRef) {
        if (recording) {
            status = "Stop recording before editing clips."
            return
        }
        val current = project ?: return
        val track = current.tracks.getOrNull(ref.trackIndex) ?: return
        val clip = track.clips.firstOrNull { it.id == ref.clipId } ?: return
        val cut = playheadMs
        if (cut <= clip.startMs + MIN_SPLIT_MS || cut >= clip.startMs + clip.durationMs - MIN_SPLIT_MS) {
            status = "Move the playhead inside the clip to split it."
            return
        }
        val leftDuration = cut - clip.startMs
        val offset = clip.safeSourceOffsetMs()
        val sourceLen = clip.sourceLengthMs()
        val rightDuration = clip.durationMs - leftDuration
        val left = clip.copy(
            durationMs = leftDuration,
            sourceOffsetMs = offset,
            sourceDurationMs = sourceLen,
            fadeInMs = clip.safeFadeInMs().coerceAtMost((leftDuration / 2L).coerceIn(0L, 2000L)),
            fadeOutMs = 0L,
        )
        val splitRate = clip.speed.coerceIn(0.5f, 2f) / clip.safeStretch()
        val right = clip.copy(
            id = UUID.randomUUID().toString(),
            startMs = cut,
            durationMs = rightDuration,
            sourceOffsetMs = (offset + (leftDuration * splitRate).roundToLong())
                .coerceAtMost((sourceLen - 1L).coerceAtLeast(0L)),
            sourceDurationMs = sourceLen,
            fadeInMs = 0L,
            fadeOutMs = clip.safeFadeOutMs().coerceAtMost((rightDuration / 2L).coerceIn(0L, 2000L)),
            groupId = null,
        )
        val clips = track.clips.map { if (it.id == clip.id) left else it } + right
        selectedClip = ClipRef(ref.trackIndex, right.id)
        replaceTrackClips(ref.trackIndex, clips)
        status = "Clip split at the playhead."
    }

    fun startTune(ref: ClipRef, key: Int, scaleId: Int, strength: Float) {
        if (tuning || reversingClip || normalizingClip) return
        if (recording || exporting) {
            status = "Stop recording before tuning clips."
            return
        }
        val current = project ?: return
        val track = current.tracks.getOrNull(ref.trackIndex) ?: return
        if (track.frozen) {
            status = track.name + " is frozen. Open Track options to unfreeze it before tuning clips."
            return
        }
        val clip = track.clips.firstOrNull { it.id == ref.clipId } ?: return
        val src = store.clipFile(current, clip)
        if (!src.isFile) {
            status = "The clip's audio file is missing."
            return
        }
        if (playing) {
            AudioEngine.pause()
            playing = false
        }
        val newId = UUID.randomUUID().toString()
        val out = store.newClipFile(current.id, newId)
        tuning = true
        status = "Tuning " + track.name + "…"
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                AudioEngine.tuneWav(src.absolutePath, out.absolutePath, strength, key, scaleId)
            }
            tuning = false
            if (result == null || result.isEmpty() || result[0] < 0.5f) {
                out.delete()
                status = "Could not tune that clip — try a clean monophonic vocal or solo take."
                return@launch
            }
            val frames = result[1].toLong()
            val voiced = result[2].toInt()
            val shifted = result[3].toInt()
            val cents = result[4]
            if (frames <= 0L) {
                out.delete()
                status = "Tune produced no audio."
                return@launch
            }
            val latest = project
            if (latest == null || latest.id != current.id) {
                out.delete()
                return@launch
            }
            val latestIdx = latest.tracks.indexOfFirst { it.id == track.id }
            if (latestIdx < 0) {
                out.delete()
                return@launch
            }
            val latestTrack = latest.tracks[latestIdx]
            val latestClip = latestTrack.clips.firstOrNull { it.id == clip.id }
            if (latestClip == null || latestClip.file != clip.file) {
                out.delete()
                status = "Clip changed while tuning — try again."
                return@launch
            }
            val newSourceMs = (frames * 1000.0 / 48000.0).roundToLong()
            val rel = "clips/" + newId + ".wav"
            pushHistory(latest)
            val updated = store.updateTrack(latest.id, latestTrack.id) { t ->
                t.copy(
                    clips = t.clips.map {
                        if (it.id == clip.id) {
                            it.copy(
                                file = rel,
                                sourceDurationMs = maxOf(it.sourceOffsetMs + it.durationMs, newSourceMs),
                            )
                        } else {
                            it
                        }
                    },
                )
            }
            if (updated == null) {
                out.delete()
                status = "Could not save the tuned clip."
                return@launch
            }
            project = updated
            if (tuneClipRef?.clipId == clip.id) tuneClipRef = null
            status = "Tuned · " + voiced + " voiced frames · avg " +
                String.format(Locale.US, "%.0f", cents) + " cents · " + shifted + " shifted."
        }
    }

    fun loopClip(ref: ClipRef) {
        if (recording) {
            status = "Stop recording before editing clips."
            return
        }
        val current = project ?: return
        val track = current.tracks.getOrNull(ref.trackIndex) ?: return
        val clip = track.clips.firstOrNull { it.id == ref.clipId } ?: return
        val copy = clip.copy(
            id = UUID.randomUUID().toString(),
            startMs = clip.startMs + clip.durationMs,
            groupId = null,
        )
        selectedClip = ClipRef(ref.trackIndex, copy.id)
        replaceTrackClips(ref.trackIndex, track.clips + copy)
    }

    fun deleteClip(ref: ClipRef) {
        if (recording) {
            status = "Stop recording before editing clips."
            return
        }
        val current = project ?: return
        val track = current.tracks.getOrNull(ref.trackIndex) ?: return
        if (track.frozen) {
            status = track.name + " is frozen. Open Track options to unfreeze it before editing clips."
            return
        }
        val clip = track.clips.firstOrNull { it.id == ref.clipId } ?: return
        if (selectedClip == ref) selectedClip = null
        val groupId = clip.groupId
        val remaining = if (groupId != null) {
            current.tracks.sumOf { t -> t.clips.count { it.groupId == groupId } } - 1
        } else {
            0
        }
        if (groupId != null && remaining == 1) {
            // Only one member left: dissolve the group so its badge disappears.
            commit(
                current.copy(
                    tracks = current.tracks.map { t ->
                        if (t.clips.none { it.groupId == groupId || it.id == clip.id }) {
                            t
                        } else {
                            t.copy(
                                clips = t.clips
                                    .filterNot { it.id == clip.id }
                                    .map { c -> if (c.groupId == groupId) c.copy(groupId = null) else c },
                            )
                        }
                    },
                ),
            )
        } else {
            replaceTrackClips(ref.trackIndex, track.clips.filterNot { it.id == ref.clipId })
        }
        status = "Clip removed — Undo brings it back."
    }

    // --- Transport / recording ---

    fun applyCompParts(index: Int, segments: List<CompSegment>) {
        val current = project ?: return
        if (recording) {
            status = "Stop recording before comping."
            return
        }
        val track = current.tracks.getOrNull(index) ?: return
        if (track.takes.isEmpty() || segments.isEmpty()) return
        val updatedTrack = applyComp(track, track.takes, segments)
        val updated = store.updateTrack(current.id, track.id) { updatedTrack }
        if (updated == null) {
            status = "Could not save the comp."
            return
        }
        pushHistory(current)
        project = updated
        selectedClip = null
        status = "Comp applied · " + segments.size.toString() + " parts · takes kept."
    }

    fun seekTo(ms: Long) {
        val target = ms.coerceAtLeast(0L)
        playheadMs = target
        AudioEngine.seek(target)
    }

    fun finishRecording() {
        val current = project
        val clipId = activeClipId
        val startMs = recordStartMs
        val wasCountingIn = countingIn
        AudioEngine.pause()
        val rawDurationMs = AudioEngine.stopRecording()
        activeClipId = null
        recording = false
        countingIn = false
        playing = false
        if (current == null) return
        AudioEngine.setLoop(loopEnabled, current.totalDurationMs())
        AudioEngine.seek(startMs)
        playheadMs = startMs
        if (clipId == null) return
        // Trim the head by measured round-trip latency + the user's manual
        // calibration so the audio lines up with the bar it was played to.
        val trimMs = (measuredLatencyMs + current.recordOffsetMs)
            .roundToLong()
            .coerceIn(0L, 400L)
            .coerceAtMost((rawDurationMs - 120L).coerceAtLeast(0L))
        val usableMs = rawDurationMs - trimMs
        if (usableMs < 120L) {
            store.clipFile(current, Clip(id = clipId, file = "clips/$clipId.wav", durationMs = 0L)).delete()
            status = if (wasCountingIn) {
                "Recording cancelled."
            } else {
                "Recording was too short — hold Record and play for longer."
            }
            return
        }
        val clip = Clip(
            id = UUID.randomUUID().toString(),
            file = "clips/$clipId.wav",
            startMs = startMs,
            durationMs = usableMs,
            sourceOffsetMs = trimMs,
            sourceDurationMs = rawDurationMs,
        )
        val trimNote = if (trimMs > 0L) " Latency trim " + trimMs + " ms." else ""
        val targetId = punchTrackId
        val punchIndex = if (targetId != null) {
            current.tracks.indexOfFirst { it.id == targetId }
        } else {
            -1
        }
        if (punchIndex >= 0) {
            val target = current.tracks[punchIndex]
            val punchedTrack = target.withPunchTake(clip)
            val madeTakes = punchedTrack.takes.size > target.takes.size
            val updated = store.updateTrack(current.id, target.id) { punchedTrack }
            if (updated == null) {
                status = "Could not save the recording."
                return
            }
            pushHistory(current)
            project = updated
            val idx = updated.tracks.indexOfFirst { it.id == target.id }
            selectedClip = if (idx >= 0) ClipRef(idx, clip.id) else null
            status = if (madeTakes) {
                "Punched " + formatTimer(usableMs) + " onto " + target.name + " · " +
                    punchedTrack.takes.size.toString() +
                    " takes saved. Track options → Comp takes." + trimNote
            } else {
                "Punched " + formatTimer(usableMs) + " onto " + target.name + "." + trimNote
            }
            return
        }
        if (targetId != null) punchTrackId = null
        if (current.tracks.size >= MAX_TRACKS) {
            store.clipFile(current, Clip(id = clipId, file = "clips/$clipId.wav", durationMs = 0L)).delete()
            status = "All $MAX_TRACKS tracks are in use — the take could not be added."
            return
        }
        val colorIndex = (0 until TrackColors.size).firstOrNull { c ->
            current.tracks.none { it.colorIndex == c }
        } ?: (current.tracks.size % TrackColors.size)
        val newTrack = Track(
            id = UUID.randomUUID().toString(),
            name = nextTrackName(current.tracks, "Recording"),
            colorIndex = colorIndex,
            clips = listOf(clip),
        )
        val updated = store.addTrack(current.id, newTrack) ?: run {
            status = "Could not save the recording."
            return
        }
        pushHistory(current)
        project = updated
        val newIndex = updated.tracks.indexOfFirst { it.id == newTrack.id }
        selectedClip = if (newIndex >= 0) ClipRef(newIndex, clip.id) else null
        status = "Recorded " + formatTimer(usableMs) + " on a new track." + trimNote
    }

    fun beginRecording() {
        val current = project ?: return
        if (recording || exporting) return
        if (!engineReady) {
            status = "Audio engine is not ready yet."
            return
        }
        val punchTarget = punchTrackId?.let { id -> current.tracks.firstOrNull { it.id == id } }
        if (punchTarget?.frozen == true) {
            status = punchTarget.name + " is frozen. Unfreeze it in Track options to record onto it."
            return
        }
        if (current.tracks.size >= MAX_TRACKS && punchTarget == null) {
            status = "All $MAX_TRACKS tracks are in use. Delete a track to record another."
            return
        }
        val clipId = UUID.randomUUID().toString()
        val file = store.newClipFile(current.id, clipId)
        val bars = current.countInBars.coerceIn(0, 2)
        val started = if (bars > 0) {
            AudioEngine.startRecordingDeferred(file.absolutePath)
        } else {
            AudioEngine.startRecording(file.absolutePath)
        }
        if (!started) {
            status = "Could not start the recorder. Check microphone permission."
            return
        }
        measuredLatencyMs = AudioEngine.getRecordLatencyMs().coerceAtLeast(0f)
        val startMs = playheadMs.coerceAtLeast(0L)
        activeClipId = clipId
        recordStartMs = startMs
        recording = true
        countingIn = false
        playheadMs = startMs
        selectedClip = null
        // Roll the existing tracks (and click) under the new recording.
        AudioEngine.setLoop(true, RECORDING_ROLL_MS)
        AudioEngine.seek(startMs)
        val targetHint = punchTarget?.let { " onto " + it.name } ?: ""
        val bluetooth = isBluetoothOutput(context)
        var countInActive = false
        if (bars > 0) {
            if (AudioEngine.startCountIn(
                    current.tempoMap().bpmAtMs(
                        startMs,
                        current.timeSignatureNumerator,
                        current.timeSignatureDenominator,
                    ),
                    current.timeSignatureNumerator,
                    bars,
                    current.timeSignatureDenominator,
                )
            ) {
                countInActive = true
                status = "Count-in — " + bars + " " + (if (bars == 1) "bar" else "bars") +
                    ", then recording" + targetHint + "."
            } else {
                // Count-in could not be queued: restart as an immediate take so
                // the mic is never left open without recording.
                AudioEngine.pause()
                AudioEngine.stopRecording()
                if (!AudioEngine.startRecording(file.absolutePath)) {
                    activeClipId = null
                    recording = false
                    status = "Could not start the recorder. Check microphone permission."
                    return
                }
                AudioEngine.setLoop(true, RECORDING_ROLL_MS)
                AudioEngine.seek(startMs)
                AudioEngine.play()
                status = "Recording" + targetHint + " — wear headphones so the mic doesn't pick up playback."
            }
        } else {
            AudioEngine.play()
            status = if (bluetooth) {
                "Bluetooth adds recording delay — wired or phone speaker is more accurate."
            } else {
                "Recording" + targetHint + " — wear headphones so the mic doesn't pick up playback."
            }
        }
        countingIn = countInActive
        playing = true
    }

    val recordingState = rememberUpdatedState(recording)
    val activeClipState = rememberUpdatedState(activeClipId != null)
    val durationState = rememberUpdatedState(project?.let { projectTransportMs(it) } ?: 0L)
    val playingState = rememberUpdatedState(playing)
    val countingInState = rememberUpdatedState(countingIn)
    val punchTrackState = rememberUpdatedState(punchTrackId)

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            beginRecording()
        } else {
            status = "Microphone permission is needed to record. You can still import WAV files."
        }
    }

    fun toggleRecord() {
        if (exporting) return
        if (!recording) section = 1
        if (recording) {
            finishRecording()
        } else if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            beginRecording()
        } else {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun togglePlay() {
        if (exporting || recording) return
        val current = project ?: return
        val duration = projectTransportMs(current)
        if (playing) {
            AudioEngine.pause()
            AudioEngine.setLoop(loopEnabled, duration)
            playheadMs = AudioEngine.getPositionMs().coerceAtLeast(0L)
            playing = false
            return
        }
        if (duration <= 0L && !current.metronomeEnabled) {
            status = "Record or import a clip first, turn on the Beat, or turn on Click to practise with the metronome."
            return
        }
        var start = playheadMs.coerceAtLeast(0L)
        if (duration > 0L && start >= duration) start = 0L
        AudioEngine.setLoop(loopEnabled, duration)
        if (start != playheadMs) {
            AudioEngine.seek(start)
            playheadMs = start
        }
        AudioEngine.play()
        playing = true
    }

    fun startExport(kind: ExportKind) {
        val current = project ?: return
        if (exporting) return
        if (recording) {
            status = "Stop recording before exporting."
            return
        }
        val melodyHasNotes = current.melody.enabled && current.melody.notes.isNotEmpty()
        if (kind == ExportKind.Midi) {
            val hasNotes = current.beat.steps.any { it > 0f } ||
                current.beat.altSteps.any { it > 0f } || melodyHasNotes
            if (!hasNotes) {
                status = "Add notes to the beat grid or melody first before exporting MIDI."
                return
            }
        } else if (projectTransportMs(current) <= 0L) {
            status = "Add a clip, turn on the Beat, or add melody notes before exporting."
            return
        }
        if (kind == ExportKind.Stems && current.tracks.none { it.clips.isNotEmpty() } &&
            !current.beat.enabled && !melodyHasNotes
        ) {
            status = "Add a clip, turn on the Beat, or add melody notes before exporting stems."
            return
        }
        if (playing) {
            AudioEngine.pause()
            playing = false
        }
        exporting = true
        status = when (kind) {
            ExportKind.Wav16 -> "Exporting 16-bit mixdown…"
            ExportKind.Wav24 -> "Exporting 24-bit mixdown…"
            ExportKind.M4a -> "Encoding M4A…"
            ExportKind.Mp3 -> "Encoding MP3…"
            ExportKind.Stems -> "Exporting stems…"
            ExportKind.Midi -> "Writing MIDI file…"
        }
        scope.launch {
            val (result, error) = withContext(Dispatchers.IO) {
                when (kind) {
                    ExportKind.Wav16 -> exportProject(context, store, current, 16)
                    ExportKind.Wav24 -> exportProject(context, store, current, 24)
                    ExportKind.M4a -> exportM4a(context, store, current)
                    ExportKind.Mp3 -> exportMp3(context, store, current)
                    ExportKind.Stems -> exportStems(context, store, current)
                    ExportKind.Midi -> exportBeatMidi(context, current)
                }
            }
            exporting = false
            if (result != null) {
                exportResult = result
                status = when (kind) {
                    ExportKind.Stems -> "Stems saved to exports/."
                    ExportKind.M4a -> "M4A saved to exports/."
                    ExportKind.Mp3 -> "MP3 saved to exports/."
                    ExportKind.Midi -> "MIDI saved to exports/."
                    else -> "Mixdown saved to exports/."
                }
            } else {
                status = error ?: "Export failed."
            }
        }
    }

    fun leaveEditor() {
        if (recording || activeClipId != null) finishRecording()
        AudioEngine.pause()
        playing = false
        onBack()
    }

    val midiImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val current = project
            when {
                recording || exporting -> status = "Stop recording or exporting before importing MIDI."
                current == null -> status = "Project is no longer available."
                else -> {
                    try {
                        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                            val out = java.io.ByteArrayOutputStream()
                            val chunk = ByteArray(16384)
                            var total = 0
                            while (total < 2 * 1024 * 1024) {
                                val n = input.read(chunk)
                                if (n <= 0) break
                                total += n
                                out.write(chunk, 0, n)
                            }
                            out.toByteArray()
                        }
                        if (bytes == null || bytes.isEmpty()) {
                            status = "Could not read the MIDI file."
                        } else if (midiImportTarget == 1) {
                            val imported = importMelodyMidi(
                                bytes,
                                current.timeSignatureNumerator,
                                current.timeSignatureDenominator,
                            )
                            commit(
                                current.copy(
                                    melody = current.melody.copy(
                                        enabled = true,
                                        bars = imported.bars,
                                        notes = imported.notes,
                                    ),
                                ),
                            )
                            val shiftText = when {
                                imported.pitchShift > 0 ->
                                    " · shifted up " + imported.pitchShift + " st"
                                imported.pitchShift < 0 ->
                                    " · shifted down " + (-imported.pitchShift) + " st"
                                else -> ""
                            }
                            val dropText = if (imported.droppedNotes > 0) {
                                " · " + imported.droppedNotes + " dropped"
                            } else {
                                ""
                            }
                            status = "Melody MIDI in: " + imported.noteCount + " notes · " +
                                imported.bars + "-bar" + shiftText + dropText + "."
                        } else {
                            val imported = importBeatMidi(bytes)
                            commit(
                                current.copy(
                                    bpm = imported.bpm ?: current.bpm,
                                    beat = imported.beat,
                                    tempoChanges = emptyList(),
                                ),
                            )
                            val tempoText = imported.bpm?.let { " · " + it + " BPM" } ?: ""
                            val truncText = if (imported.truncated) {
                                " · first " + (imported.beat.bars * 2) + " bars kept"
                            } else {
                                ""
                            }
                            status = "MIDI in: " + imported.noteCount + " notes · pattern " +
                                imported.beat.bars + "-bar A" +
                                (if (imported.beat.chain.size > 1) "/B" else "") +
                                tempoText + truncText + "."
                        }
                    } catch (e: MidiImportException) {
                        status = e.message ?: "Could not import the MIDI file."
                    } catch (e: Exception) {
                        status = "Could not import the MIDI file."
                    }
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val current = project
            when {
                recording -> status = "Stop recording before importing."
                current == null -> status = "Project is no longer available."
                current.tracks.size >= MAX_TRACKS -> status = "All $MAX_TRACKS tracks are in use. Delete a track to import another."
                else -> {
                    val clipId = UUID.randomUUID().toString()
                    val startMs = if (current.snapEnabled) {
                        current.tempoMap().snapToBeatMs(
                            playheadMs.coerceAtLeast(0L),
                            current.timeSignatureNumerator,
                            current.timeSignatureDenominator,
                        )
                    } else {
                        playheadMs.coerceAtLeast(0L)
                    }
                    scope.launch {
                        val (updated, error) = withContext(Dispatchers.IO) {
                            importWav(context, store, current.id, uri, clipId, startMs)
                        }
                        if (updated != null) {
                            val before = project
                            if (before != null && before.id == current.id) pushHistory(before)
                            project = updated
                            val newIndex = updated.tracks.indexOfFirst { t -> t.clips.any { it.id == clipId } }
                            selectedClip = if (newIndex >= 0) ClipRef(newIndex, clipId) else null
                            val length = updated.tracks.getOrNull(newIndex)?.clips?.firstOrNull { it.id == clipId }?.durationMs ?: 0L
                            status = "Imported ${formatTimer(length)} clip at the playhead."
                        } else {
                            status = error ?: "Could not import the file."
                        }
                    }
                }
            }
        }
    }

    // --- Undo / redo ---

    fun restoreEngine(target: Project) {
        if (!engineReady) return
        AudioEngine.setTimeline(buildTimelineDescriptor(target, store))
        AudioEngine.setMasterGain(target.masterVolume)
        target.tracks.forEachIndexed { index, track ->
            AudioEngine.setTrackGain(index, track.volume)
            AudioEngine.setTrackPan(index, track.pan)
            AudioEngine.setTrackMuted(index, track.muted)
            AudioEngine.setTrackSolo(index, track.solo)
            AudioEngine.setTrackEq(index, track.eqLowDb, track.eqMidDb, track.eqHighDb)
            AudioEngine.setTrackComp(
                index,
                track.compEnabled,
                track.compThresholdDb,
                track.compRatio,
            )
            AudioEngine.setTrackDeEss(index, track.deEssAmount)
        }
        AudioEngine.setMetronome(
            target.metronomeEnabled,
            target.bpm,
            target.timeSignatureNumerator,
            target.timeSignatureDenominator,
        )
        AudioEngine.setLoop(loopEnabled, projectTransportMs(target))
    }

    fun restoreProjectVersion(version: ProjectVersion) {
        val current = project ?: return
        if (recording || exporting) {
            status = "Stop recording before restoring a version."
            return
        }
        if (playing) {
            AudioEngine.pause()
            playing = false
        }
        pushHistory(current)
        val restored = store.restoreVersion(current.id, version.file)
        if (restored == null) {
            status = "Could not restore that version."
            return
        }
        project = restored
        selectedClip = null
        punchTrackId = null
        playheadMs = 0L
        AudioEngine.seek(0L)
        restoreEngine(restored)
        historyVersions = store.listVersions(restored.id)
        status = "Version restored — the previous state is kept in history."
    }

    fun freezeTrack(index: Int) {
        val current = project ?: return
        if (recording || exporting || freezingTrackId != null) {
            status = "Wait for the current render to finish before freezing."
            return
        }
        val track = current.tracks.getOrNull(index) ?: return
        if (track.frozen) return
        if (track.clips.isEmpty()) {
            status = "Add or record audio on this track before freezing."
            return
        }
        if (playing) {
            AudioEngine.pause()
            playing = false
        }
        val (rel, file) = store.prepareFrozenFile(current.id, track.id)
        freezingTrackId = track.id
        trackSheetIndex = null
        status = "Freezing " + track.name + "…"
        scope.launch {
            val durationMs = withContext(Dispatchers.IO) {
                val descriptor = buildFreezeDescriptor(current, store, track)
                val minMs = current.totalDurationMs().coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                AudioEngine.exportWavMinDuration(descriptor, file.absolutePath, 24, minMs)
            }
            freezingTrackId = null
            if (durationMs <= 0L) {
                file.delete()
                status = "Could not freeze " + track.name + "."
                return@launch
            }
            val latest = project ?: return@launch
            val idx = latest.tracks.indexOfFirst { it.id == track.id }
            if (idx < 0 || latest.id != current.id) {
                file.delete()
                return@launch
            }
            // Only mark frozen if the track was unchanged while rendering.
            if (latest.tracks[idx].clips != track.clips) {
                file.delete()
                status = "Track changed while freezing — try again."
                return@launch
            }
            pushHistory(latest)
            val updated = store.updateTrack(latest.id, track.id) {
                it.copy(frozen = true, frozenFile = rel)
            } ?: return@launch
            project = updated
            status = track.name + " frozen — playing the rendered audio to save CPU."
        }
    }

    fun unfreezeTrack(index: Int) {
        val current = project ?: return
        if (recording || freezingTrackId != null) {
            status = "Wait for the current render to finish."
            return
        }
        val track = current.tracks.getOrNull(index) ?: return
        if (!track.frozen) return
        pushHistory(current)
        val file = store.frozenFile(current, track)
        val updated = store.updateTrack(current.id, track.id) {
            it.copy(frozen = false, frozenFile = null)
        } ?: return
        project = updated
        file.delete()
        status = track.name + " unfrozen — live processing is back."
    }

    fun undo() {
        val prev = project ?: return
        if (undoStack.isEmpty() || recording) return
        val target = undoStack.removeAt(undoStack.lastIndex)
        redoStack.add(prev)
        project = store.saveProject(target)
        selectedClip = selectedClip?.let { ref ->
            val track = target.tracks.getOrNull(ref.trackIndex)
            if (track?.clips?.any { it.id == ref.clipId } == true) ref else null
        }
        AudioEngine.pause()
        playing = false
        restoreEngine(target)
    }

    fun redo() {
        val prev = project ?: return
        if (redoStack.isEmpty() || recording) return
        val target = redoStack.removeAt(redoStack.lastIndex)
        undoStack.add(prev)
        while (undoStack.size > MAX_UNDO) undoStack.removeAt(0)
        project = store.saveProject(target)
        selectedClip = selectedClip?.let { ref ->
            val track = target.tracks.getOrNull(ref.trackIndex)
            if (track?.clips?.any { it.id == ref.clipId } == true) ref else null
        }
        AudioEngine.pause()
        playing = false
        restoreEngine(target)
    }

    DisposableEffect(projectId) {
        engineReady = AudioEngine.start()
        if (!engineReady) {
            status = "Audio could not start on this device. Editing still works; playback is unavailable."
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                if (recordingState.value || activeClipState.value) finishRecording()
                AudioEngine.pause()
                playing = false
                status = "Paused when the app went to the background."
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (recordingState.value || activeClipState.value) finishRecording()
            AudioEngine.stop()
        }
    }

    val current = project
    if (current == null) {
        StudioTheme {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(StudioSurface)
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            ) {
                StudioIconButton(
                    kind = StudioIconKind.Back,
                    contentDescription = "Back to projects",
                    onClick = onBack,
                    modifier = Modifier.padding(8.dp),
                )
                Text(
                    text = "Project not found.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = StudioTextSecondary,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
        return
    }

    val selectedRef = selectedClip
    val selectedInfo = selectedRef?.let { ref ->
        current.tracks.getOrNull(ref.trackIndex)
            ?.clips
            ?.firstOrNull { it.id == ref.clipId }
            ?.let { ref to it }
    }
    val structureKey = projectStructureKey(current)
    val bpmNow = current.bpm
    val timeSigNumNow = current.timeSignatureNumerator
    val timeSigDenNow = current.timeSignatureDenominator
    val metronomeNow = current.metronomeEnabled
    val limiterNow = current.limiterEnabled
    val loopEndMs = current.totalDurationMs()
    val transportMs = projectTransportMs(current)

    LaunchedEffect(engineReady) {
        if (engineReady) AudioEngine.seek(playheadMs)
    }

    LaunchedEffect(engineReady) {
        if (!engineReady) return@LaunchedEffect
        while (true) {
            masterPeak = AudioEngine.getMasterPeak()
            trackPeaks = List(MAX_TRACKS) { i -> AudioEngine.getTrackPeak(i) }
            delay(50L)
        }
    }

    LaunchedEffect(structureKey, engineReady) {
        if (engineReady) AudioEngine.setTimeline(buildTimelineDescriptor(current, store))
    }

    LaunchedEffect(engineReady, bpmNow, metronomeNow, timeSigNumNow, timeSigDenNow) {
        if (engineReady) {
            AudioEngine.setMetronome(metronomeNow, bpmNow, timeSigNumNow, timeSigDenNow)
        }
    }

    LaunchedEffect(engineReady, limiterNow) {
        if (engineReady) AudioEngine.setLimiterEnabled(limiterNow)
    }

    LaunchedEffect(loopEnabled, transportMs, engineReady, recording) {
        if (engineReady && !recording) AudioEngine.setLoop(loopEnabled, transportMs)
    }

    LaunchedEffect(current.id, recording, engineReady) {
        if (!engineReady) return@LaunchedEffect
        while (true) {
            if (recording) {
                if (countingInState.value) {
                    playheadMs = recordStartMs
                    if (!AudioEngine.isCountingIn()) {
                        // Pre-roll finished inside the engine: take is rolling.
                        countingIn = false
                        val onto = punchTrackState.value?.let { id ->
                            project?.tracks?.firstOrNull { it.id == id }
                        }
                        status = if (onto != null) {
                            "Recording — punching onto " + onto.name + "."
                        } else {
                            "Recording — take is rolling."
                        }
                        playheadMs = AudioEngine.getPositionMs().coerceAtLeast(recordStartMs)
                    }
                } else {
                    val pos = AudioEngine.getPositionMs()
                    playheadMs = pos.coerceAtLeast(recordStartMs)
                }
            } else if (playingState.value) {
                val pos = AudioEngine.getPositionMs()
                playheadMs = pos.coerceAtLeast(0L)
                val duration = durationState.value
                if (!AudioEngine.isPlaying() && pos >= duration - 400L) {
                    AudioEngine.pause()
                    playing = false
                    playheadMs = duration.coerceAtLeast(0L)
                    status = "Reached the end of the project."
                }
            } else {
                val pos = AudioEngine.getPositionMs()
                if (pos != playheadMs) playheadMs = pos
            }
            delay(50L)
        }
    }

    LaunchedEffect(status) {
        val message = status ?: return@LaunchedEffect
        delay(4500L)
        if (status == message) status = null
    }

    StudioTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(StudioSurface)
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // --- Top bar: back, project name, undo/redo, overflow menu ---
                EditorTopBar(
                    projectName = current.name,
                    countingIn = countingIn,
                    recording = recording,
                    exporting = exporting,
                    canUndo = undoStack.isNotEmpty(),
                    canRedo = redoStack.isNotEmpty(),
                    canAddTrack = current.tracks.size < MAX_TRACKS,
                    menuOpen = menuOpen,
                    onBack = { leaveEditor() },
                    onRename = { renameProjectOpen = true },
                    onUndo = { undo() },
                    onRedo = { redo() },
                    onMenuOpen = { menuOpen = true },
                    onMenuDismiss = { menuOpen = false },
                    onExport = { exportOptionsOpen = true },
                    onHistory = {
                        historyVersions = store.listVersions(current.id)
                        historyOpen = true
                    },
                    onAddTrack = { newTrackOpen = true },
                    onSettings = { settingsOpen = true },
                    onHelp = { helpOpen = true },
                    onClose = { leaveEditor() },
                )
                Hairline()

                // --- Deck readout: position, bar/beat, tempo ---
                EditorDeckReadout(
                    positionMs = playheadMs,
                    isRecording = recording,
                    bpm = bpmNow,
                    timeSigNum = timeSigNumNow,
                    timeSigDen = timeSigDenNow,
                    tempoChanges = current.tempoChanges,
                    onOpenSettings = { settingsOpen = true },
                )
                Hairline()

                // --- Section tabs (Record / Mix) + Simple / Pro mode key ---
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(StudioSurface)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StudioTabs(
                        labels = listOf("Beat", "Record", "Mix"),
                        selected = section,
                        onSelect = { index ->
                            if (!recording && !exporting) section = index
                        },
                        enabled = !recording && !exporting,
                        height = 40.dp,
                        modifier = Modifier.weight(1f),
                    )
                    BarButton(
                        text = if (proMode) "Pro" else "Simple",
                        onClick = { proMode = !proMode },
                        active = proMode,
                        height = 40.dp,
                        modifier = Modifier.width(82.dp),
                        contentDescription = if (proMode) {
                            "Pro mode on. Switch to Simple mode"
                        } else {
                            "Simple mode on. Switch to Pro mode"
                        },
                    )
                }

                // --- Pro tool sections (Record view only) ---
                if (proMode && section == 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(start = 10.dp, end = 10.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Column {
                            Text(
                                text = "GRID",
                                style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                                color = StudioTextSecondary,
                                maxLines = 1,
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                BarButton(
                                    text = "Snap",
                                    onClick = { setSnap(!current.snapEnabled) },
                                    active = current.snapEnabled,
                                    height = 34.dp,
                                    contentDescription = if (current.snapEnabled) "Snap to beat on" else "Snap to beat off",
                                )
                                BarButton(
                                    text = "−",
                                    onClick = { dpPerSecond = (dpPerSecond * 0.8f).coerceIn(12f, 240f) },
                                    height = 34.dp,
                                    modifier = Modifier.width(36.dp),
                                    accent = false,
                                    contentDescription = "Zoom out",
                                )
                                BarButton(
                                    text = "+",
                                    onClick = { dpPerSecond = (dpPerSecond * 1.25f).coerceIn(12f, 240f) },
                                    height = 34.dp,
                                    modifier = Modifier.width(36.dp),
                                    accent = false,
                                    contentDescription = "Zoom in",
                                )
                                BarButton(
                                    text = "Fit",
                                    onClick = {
                                        if (timelineWidthPx > 0) {
                                            val headerPx = with(density) { HeaderWidth.toPx() }
                                            val usable = (timelineWidthPx - headerPx).coerceAtLeast(1f)
                                            val seconds = maxOf(20f, loopEndMs / 1000f + 4f)
                                            val fitDp = usable / density.density / seconds
                                            dpPerSecond = fitDp.coerceIn(12f, 240f)
                                        }
                                    },
                                    height = 34.dp,
                                    accent = false,
                                    contentDescription = "Fit project to width",
                                )
                            }
                        }
                        Column {
                            Text(
                                text = "RECORD",
                                style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                                color = StudioTextSecondary,
                                maxLines = 1,
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                BarButton(
                                    text = when (current.countInBars) {
                                        0 -> "Count-in"
                                        1 -> "Count-in 1"
                                        else -> "Count-in 2"
                                    },
                                    onClick = {
                                        val next = (current.countInBars + 1) % 3
                                        setCountInBars(next)
                                        status = when (next) {
                                            0 -> "Count-in off."
                                            1 -> "Count-in: 1 bar before recording."
                                            else -> "Count-in: 2 bars before recording."
                                        }
                                    },
                                    active = current.countInBars > 0,
                                    enabled = !recording && !exporting,
                                    height = 34.dp,
                                    contentDescription = when (current.countInBars) {
                                        0 -> "Count-in off. Tap for 1 bar"
                                        1 -> "Count-in 1 bar. Tap for 2 bars"
                                        else -> "Count-in 2 bars. Tap to turn off"
                                    },
                                )
                                BarButton(
                                    text = "Punch",
                                    onClick = {
                                        val target = selectedInfo?.let { (ref, _) ->
                                            current.tracks.getOrNull(ref.trackIndex)
                                        }
                                        when {
                                            punchTrackId != null -> {
                                                punchTrackId = null
                                                status = "Punch off — next take goes on a new track."
                                            }
                                            target == null -> {
                                                status = "Select a clip on the track you want to punch into first."
                                            }
                                            else -> {
                                                punchTrackId = target.id
                                                status = "Punch on — next take records onto " + target.name + "."
                                            }
                                        }
                                    },
                                    active = punchTrackId != null && current.tracks.any { it.id == punchTrackId },
                                    enabled = !recording && !exporting,
                                    height = 34.dp,
                                    contentDescription = if (punchTrackId != null) {
                                        "Punch in on. Tap to record to a new track"
                                    } else {
                                        "Punch in off. Tap to record onto the selected track"
                                    },
                                )
                            }
                        }
                        Column {
                            Text(
                                text = "LATENCY",
                                style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                                color = StudioTextSecondary,
                                maxLines = 1,
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = if (measuredLatencyMs > 0f) {
                                    (measuredLatencyMs + current.recordOffsetMs).roundToInt()
                                        .coerceAtLeast(0).toString() + " ms"
                                } else {
                                    "Not measured"
                                },
                                style = StudioReadoutSmall,
                                color = if (measuredLatencyMs > 0f) StudioTextPrimary else StudioTextMuted,
                                maxLines = 1,
                            )
                        }
                        Column {
                            Text(
                                text = "PROJECT",
                                style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                                color = StudioTextSecondary,
                                maxLines = 1,
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                BarButton(
                                    text = "Settings",
                                    onClick = { settingsOpen = true },
                                    height = 34.dp,
                                    accent = false,
                                    contentDescription = "Project settings: tempo, snap, click",
                                )
                                BarButton(
                                    text = "Help",
                                    onClick = { helpOpen = true },
                                    height = 34.dp,
                                    accent = false,
                                    contentDescription = "Help and tips",
                                )
                            }
                        }
                    }
                }

                status?.let { message ->
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Hairline()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(StudioPanelRaised)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            LedDot(color = StudioMeterMid, size = 4.dp)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = message,
                                style = MaterialTheme.typography.labelMedium,
                                color = StudioTextPrimary,
                            )
                        }
                    }
                }

                if (section == 2) {
                    MixerPanel(
                        tracks = current.tracks,
                        beat = current.beat,
                        onBeatGainChange = { value ->
                            changeBeatMix { it.copy(gain = value.coerceIn(0f, 1.2f)) }
                        },
                        onBeatPanChange = { value ->
                            changeBeatMix { it.copy(pan = value.coerceIn(-1f, 1f)) }
                        },
                        onBeatEqChange = { low, mid, high ->
                            changeBeatMix { it.copy(eqLowDb = low, eqMidDb = mid, eqHighDb = high) }
                        },
                        onBeatSendsChange = { reverb, delay ->
                            changeBeatMix {
                                it.copy(
                                    reverbSend = reverb.coerceIn(0f, 1f),
                                    delaySend = delay.coerceIn(0f, 1f),
                                )
                            }
                        },
                        masterVolume = current.masterVolume,
                        masterEqLowDb = current.masterEqLowDb,
                        masterEqMidDb = current.masterEqMidDb,
                        masterEqHighDb = current.masterEqHighDb,
                        onMasterEqChange = { low, mid, high -> changeMasterEq(low, mid, high) },
                        masterAutoActive = current.masterAutomation.isNotEmpty(),
                        onOpenMasterAutomation = { masterAutoOpen = true },
                        onOpenMastering = { masteringOpen = true },
                        onMasterVolumeChange = { value -> changeMasterVolume(value) },
                        onMasterVolumeFinished = {},
                        onVolumeChange = { index, value -> changeVolume(index, value) },
                        onVolumeChangeFinished = {},
                        onPanChange = { index, value -> changePan(index, value) },
                        onPanChangeFinished = {},
                        onToggleMute = { index -> toggleMute(index) },
                        onToggleSolo = { index -> toggleSolo(index) },
                        onEqChange = { index, low, mid, high -> changeEq(index, low, mid, high) },
                        onEqFinished = {},
                        onGateEnabledChange = { index, enabled -> changeGateEnabled(index, enabled) },
                        onGateThresholdChange = { index, value -> changeGateThreshold(index, value) },
                        onGateRangeChange = { index, value -> changeGateRange(index, value) },
                        onGateAttackChange = { index, value -> changeGateAttack(index, value) },
                        onGateHoldChange = { index, value -> changeGateHold(index, value) },
                        onGateReleaseChange = { index, value -> changeGateRelease(index, value) },
                        onCompEnabledChange = { index, enabled -> changeCompEnabled(index, enabled) },
                        onCompThresholdChange = { index, value -> changeCompThreshold(index, value) },
                        onCompRatioChange = { index, value -> changeCompRatio(index, value) },
                        onCompAttackChange = { index, value -> changeCompAttack(index, value) },
                        onCompReleaseChange = { index, value -> changeCompRelease(index, value) },
                        onCompKneeChange = { index, value -> changeCompKnee(index, value) },
                        onCompMakeupChange = { index, value -> changeCompMakeup(index, value) },
                        limiterEnabled = current.limiterEnabled,
                        limiterCeilingDb = current.limiterCeilingDb,
                        limiterReleaseMs = current.limiterReleaseMs,
                        limiterTruePeak = current.limiterTruePeak,
                        limiterLookaheadMs = current.limiterLookaheadMs,
                        onOpenLimiter = { limiterOpen = true },
                        onReverbSendChange = { index, value -> changeReverbSend(index, value) },
                        onDelaySendChange = { index, value -> changeDelaySend(index, value) },
                        onDeEssChange = { index, value -> changeDeEss(index, value) },
                        onPresetApply = { index, preset -> applyTrackPreset(index, preset) },
                        userPresets = userPresets,
                        onSaveUserPreset = { index, name -> saveUserPreset(index, name) },
                        onDeleteUserPreset = { name -> deleteUserPreset(name) },
                        buses = current.buses,
                        beatBusId = current.beat.busId,
                        onAddBus = { addBus() },
                        onAssignBeatBus = { busId -> assignBeatBus(busId) },
                        onBusVolumeChange = { index, value -> changeBusVolume(index, value) },
                        onBusPanChange = { index, value -> changeBusPan(index, value) },
                        onBusToggleMute = { index -> toggleBusMute(index) },
                        onBusToggleSolo = { index -> toggleBusSolo(index) },
                        onBusEqChange = { index, low, mid, high -> changeBusEq(index, low, mid, high) },
                        onBusFxChange = { index, updated -> updateBusFx(index, updated) },
                        onBusAutomationChange = { index, lane, points -> setBusAutomation(index, lane, points) },
                        playheadMs = playheadMs,
                        projectDurationMs = projectTransportMs(current),
                        onBusRename = { index, name -> renameBus(index, name) },
                        onBusDelete = { index -> deleteBus(index) },
                        locked = recording || exporting,
                        simpleMode = !proMode,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                } else if (section == 1) {
                    // --- Arrangement timeline ---
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        MarkerStrip(
                            markers = current.markers,
                            playheadMs = playheadMs,
                            locked = recording || exporting,
                            onAdd = { addMarkerAtPlayhead() },
                            onSeek = { marker -> seekTo(marker.positionMs) },
                            onEdit = { marker -> markerEditId = marker.id },
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .onSizeChanged { timelineWidthPx = it.width },
                        ) {
                        TimelineView(
                            tracks = current.tracks,
                            bpm = bpmNow,
                            timeSigNum = timeSigNumNow,
                            timeSigDen = timeSigDenNow,
                            tempoChanges = current.tempoChanges,
                            durationMs = loopEndMs,
                            playheadMs = playheadMs,
                            dpPerSecond = dpPerSecond,
                            selectedClip = selectedInfo?.first,
                            recording = recording,
                            recordStartMs = recordStartMs,
                            snapEnabled = current.snapEnabled,
                            following = playing || recording,
                            trackPeaks = trackPeaks,
                            clipFile = { clip -> store.clipFile(current, clip) },
                            onZoom = { dpPerSecond = it.coerceIn(12f, 240f) },
                            onSeek = { ms -> seekTo(ms) },
                            onSelectClip = { ref -> selectedClip = ref },
                            onToggleMute = { index -> toggleMute(index) },
                            onToggleSolo = { index -> toggleSolo(index) },
                            onOpenTrack = { index -> trackSheetIndex = index },
                            onAddTrack = { newTrackOpen = true },
                            onClipEdited = { ref, startMs, durationMs, sourceOffsetMs ->
                                editClip(ref, startMs, durationMs, sourceOffsetMs)
                            },
                            onEmptyRecord = { toggleRecord() },
                            onEmptyImport = { importLauncher.launch(arrayOf("audio/*")) },
                            markers = current.markers,
                            onMarkerClick = { marker -> markerEditId = marker.id },
                            simpleMode = !proMode,
                            modifier = Modifier.fillMaxSize(),
                        )
                        }
                    }

                    // --- Selected clip action section ---
                    if (selectedInfo != null) {
                        val clip = selectedInfo.second
                        val canSplit = !recording && playheadMs > clip.startMs + MIN_SPLIT_MS &&
                            playheadMs < clip.startMs + clip.durationMs - MIN_SPLIT_MS
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Hairline()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(StudioPanel)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "CLIP",
                                        style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                                        color = StudioTextSecondary,
                                        maxLines = 1,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "${formatTimer(clip.startMs)} → ${formatTimer(clip.startMs + clip.durationMs)}",
                                        style = StudioReadoutSmall,
                                        color = StudioTextPrimary,
                                        maxLines = 1,
                                    )
                                    Spacer(Modifier.weight(1f))
                                    BarButton(
                                        text = if (reversingClip) "REV…" else "REV",
                                        onClick = { reverseClip(selectedInfo.first) },
                                        enabled = !recording && !reversingClip && !tuning &&
                                            !normalizingClip && clip.groupId == null,
                                        accent = false,
                                        height = 26.dp,
                                        contentDescription = if (clip.groupId != null) {
                                            "Unlink linked clips before reversing"
                                        } else {
                                            "Reverse selected clip audio"
                                        },
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    BarButton(
                                        text = if (clip.muted) "Unmute" else "Mute",
                                        onClick = { toggleClipMuted(selectedInfo.first) },
                                        enabled = !recording && !reversingClip,
                                        accent = false,
                                        active = clip.muted,
                                        height = 26.dp,
                                        contentDescription = if (clip.muted) {
                                            "Unmute selected clip"
                                        } else {
                                            "Mute selected clip"
                                        },
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    BarButton(
                                        text = "Split",
                                        icon = StudioIconKind.Scissors,
                                        enabled = canSplit,
                                        onClick = { splitClip(selectedInfo.first) },
                                        accent = false,
                                    )
                                    BarButton(
                                        text = "Loop",
                                        icon = StudioIconKind.Copy,
                                        enabled = !recording,
                                        onClick = { loopClip(selectedInfo.first) },
                                        accent = false,
                                    )
                                    BarButton(
                                        text = "Delete",
                                        icon = StudioIconKind.Trash,
                                        enabled = !recording,
                                        danger = true,
                                        onClick = { deleteClip(selectedInfo.first) },
                                    )
                                    Spacer(Modifier.weight(1f))
                                    BarButton(
                                        text = "Done",
                                        icon = StudioIconKind.Check,
                                        accent = false,
                                        onClick = { selectedClip = null },
                                    )
                                }
                                if (proMode) {
                                    Spacer(Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            text = "FADE",
                                            style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                                            color = StudioTextSecondary,
                                            maxLines = 1,
                                        )
                                        Spacer(Modifier.width(2.dp))
                                        Text(
                                            text = "IN",
                                            style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                                            color = StudioTextMuted,
                                            maxLines = 1,
                                        )
                                        BarButton(
                                            text = "−",
                                            onClick = { setClipFade(selectedInfo.first, fadeIn = true, deltaMs = -FADE_STEP_MS) },
                                            enabled = !recording && clip.safeFadeInMs() > 0L,
                                            accent = false,
                                            height = 30.dp,
                                            contentDescription = "Shorten fade in",
                                        )
                                        Text(
                                            text = formatFade(clip.safeFadeInMs()),
                                            style = StudioReadoutSmall,
                                            color = if (clip.safeFadeInMs() > 0L) StudioTextPrimary else StudioTextMuted,
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                            modifier = Modifier.width(42.dp),
                                        )
                                        BarButton(
                                            text = "+",
                                            onClick = { setClipFade(selectedInfo.first, fadeIn = true, deltaMs = FADE_STEP_MS) },
                                            enabled = !recording && clip.safeFadeInMs() < clip.maxFadeMs(),
                                            accent = false,
                                            height = 30.dp,
                                            contentDescription = "Lengthen fade in",
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = "OUT",
                                            style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                                            color = StudioTextMuted,
                                            maxLines = 1,
                                        )
                                        BarButton(
                                            text = "−",
                                            onClick = { setClipFade(selectedInfo.first, fadeIn = false, deltaMs = -FADE_STEP_MS) },
                                            enabled = !recording && clip.safeFadeOutMs() > 0L,
                                            accent = false,
                                            height = 30.dp,
                                            contentDescription = "Shorten fade out",
                                        )
                                        Text(
                                            text = formatFade(clip.safeFadeOutMs()),
                                            style = StudioReadoutSmall,
                                            color = if (clip.safeFadeOutMs() > 0L) StudioTextPrimary else StudioTextMuted,
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                            modifier = Modifier.width(42.dp),
                                        )
                                        BarButton(
                                            text = "+",
                                            onClick = { setClipFade(selectedInfo.first, fadeIn = false, deltaMs = FADE_STEP_MS) },
                                            enabled = !recording && clip.safeFadeOutMs() < clip.maxFadeMs(),
                                            accent = false,
                                            height = 30.dp,
                                            contentDescription = "Lengthen fade out",
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            text = "CURVE",
                                            style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                                            color = StudioTextSecondary,
                                            maxLines = 1,
                                        )
                                        StudioTabs(
                                            labels = listOf("LINEAR", "SMOOTH"),
                                            selected = if (clip.safeFadeShape() == CLIP_FADE_SMOOTH) 1 else 0,
                                            onSelect = { setClipFadeShape(selectedInfo.first, it) },
                                            enabled = !recording && !reversingClip,
                                            height = 30.dp,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    ClipDspControls(
                                        clip = clip,
                                        locked = recording,
                                        tuning = tuning,
                                        normalizing = normalizingClip,
                                        onGain = { setClipGain(selectedInfo.first, it) },
                                        onSpeed = { setClipSpeed(selectedInfo.first, it) },
                                        onPitch = { setClipPitch(selectedInfo.first, it) },
                                        onOpenStretch = { stretchClipRef = selectedInfo.first },
                                        onAutoTune = { tuneClipRef = selectedInfo.first },
                                        onNormalize = { normalizeClip(selectedInfo.first) },
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            text = "LINK",
                                            style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                                            color = StudioTextSecondary,
                                            maxLines = 1,
                                        )
                                        BarButton(
                                            text = "Next clip",
                                            onClick = { linkNextClip(selectedInfo.first) },
                                            enabled = !recording,
                                            accent = false,
                                            height = 30.dp,
                                            contentDescription = "Link selected clip with the next clip so they move together",
                                        )
                                        BarButton(
                                            text = "Unlink",
                                            onClick = { unlinkClip(selectedInfo.first) },
                                            enabled = !recording && clip.groupId != null,
                                            accent = false,
                                            height = 30.dp,
                                            contentDescription = "Unlink clips in this group",
                                        )
                                        Spacer(Modifier.weight(1f))
                                        if (clip.groupId != null) {
                                            Text(
                                                text = "LINKED",
                                                style = StudioReadoutSmall,
                                                color = StudioTextPrimary,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    BeatWorkspace(
                        beat = current.beat, melody = current.melody, bpm = bpmNow,
                        timeSigNum = timeSigNumNow, timeSigDen = timeSigDenNow,
                        tempoChanges = current.tempoChanges, playing = playing,
                        playheadMs = playheadMs, locked = recording || exporting,
                        page = beatPage, onPageChange = { beatPage = it },
                        onBeatChange = { b, m -> setBeat(b, m) },
                        onMelodyChange = { m, s -> setMelody(m, s) },
                        onPreviewDrum = { s, v -> if (engineReady) AudioEngine.previewHit(s, v) },
                        onPreviewMelody = { p, v, s ->
                            if (engineReady) AudioEngine.previewMelody(p, v, s)
                        },
                        onImportMidi = {
                            midiImportTarget = beatPage
                            midiImportLauncher.launch(arrayOf("audio/midi", "audio/x-midi", "*/*"))
                        },
                        onOpenDrumMixer = { drumMixerOpen = true },
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                }

                // --- Bottom transport dock ---
                TransportBar(
                    playing = playing,
                    recording = recording,
                    loopEnabled = loopEnabled,
                    metronomeEnabled = metronomeNow,
                    exporting = exporting,
                    masterPeak = masterPeak,
                    onRewind = { seekTo(0L) },
                    onPlayPause = { togglePlay() },
                    onRecord = {
                        if (!exporting) {
                            if (!recording) section = 1
                            toggleRecord()
                        }
                    },
                    onLoop = {
                        loopEnabled = !loopEnabled
                        status = if (loopEnabled) "Loop on — playback repeats the project." else "Loop off."
                    },
                    onMetronome = { setMetronomeEnabled(!metronomeNow) },
                )
            }

            // --- Sheets and dialogs ---
            if (newTrackOpen) {
                NewTrackSheet(
                    trackCount = current.tracks.size,
                    onRecord = {
                        newTrackOpen = false
                        toggleRecord()
                    },
                    onImport = {
                        newTrackOpen = false
                        importLauncher.launch(arrayOf("audio/*"))
                    },
                    onDismiss = { newTrackOpen = false },
                )
            }

            val sheetIndex = trackSheetIndex
            if (sheetIndex != null) {
                val track = current.tracks.getOrNull(sheetIndex)
                if (track != null) {
                    TrackOptionsSheet(
                        index = sheetIndex,
                        track = track,
                        trackCount = current.tracks.size,
                        onRename = { name ->
                            renameTrack(sheetIndex, name)
                            trackSheetIndex = null
                        },
                        onColor = { colorIndex ->
                            recolorTrack(sheetIndex, colorIndex)
                            trackSheetIndex = null
                        },
                        onDuplicate = { duplicateTrack(sheetIndex) },
                        onComp = {
                            compTrackIndex = sheetIndex
                            trackSheetIndex = null
                        },
                        onAutomation = {
                            automationTrackIndex = sheetIndex
                            trackSheetIndex = null
                        },
                        onMoveUp = { moveTrack(sheetIndex, -1) },
                        onMoveDown = { moveTrack(sheetIndex, 1) },
                        freezing = freezingTrackId == track.id,
                        onFreeze = { freezeTrack(sheetIndex) },
                        onUnfreeze = {
                            unfreezeTrack(sheetIndex)
                            trackSheetIndex = null
                        },
                        onDelete = { deleteTrack(sheetIndex) },
                        buses = current.buses,
                        onAssignBus = { busId -> assignTrackBus(sheetIndex, busId) },
                        onNewBus = { newBusForTrack(sheetIndex) },
                        onDismiss = { trackSheetIndex = null },
                    )
                }
            }

            if (drumMixerOpen) {
                DrumMixerDialog(
                    beat = current.beat,
                    locked = recording || exporting,
                    onLevel = { sound, value -> changeDrumLevel(sound, value) },
                    onPan = { sound, value -> changeDrumPan(sound, value) },
                    onReverb = { sound, value -> changeDrumReverb(sound, value) },
                    onDelay = { sound, value -> changeDrumDelay(sound, value) },
                    buses = current.buses,
                    beatBusId = current.beat.busId,
                    onMute = { sound -> toggleDrumMute(sound) },
                    onRoute = { sound, route -> assignDrumBus(sound, route) },
                    onDismiss = { drumMixerOpen = false },
                )
            }

            val compIndex = compTrackIndex
            if (compIndex != null) {
                val compTrack = current.tracks.getOrNull(compIndex)
                if (compTrack == null || compTrack.takes.isEmpty()) {
                    compTrackIndex = null
                } else {
                    CompDialog(
                        trackName = compTrack.name.ifBlank { "Track " + (compIndex + 1) },
                        track = compTrack,
                        locked = recording || exporting,
                        onApply = { segments ->
                            applyCompParts(compIndex, segments)
                            compTrackIndex = null
                        },
                        onDismiss = { compTrackIndex = null },
                    )
                }
            }

            val autoIndex = automationTrackIndex
            if (autoIndex != null) {
                val autoTrack = current.tracks.getOrNull(autoIndex)
                if (autoTrack == null) {
                    automationTrackIndex = null
                } else {
                    val autoDuration = maxOf(
                        projectTransportMs(current),
                        autoTrack.automation.maxOfOrNull { it.timeMs } ?: 0L,
                        autoTrack.panAutomation.maxOfOrNull { it.timeMs } ?: 0L,
                        autoTrack.reverbAutomation.maxOfOrNull { it.timeMs } ?: 0L,
                        autoTrack.delayAutomation.maxOfOrNull { it.timeMs } ?: 0L,
                        4000L,
                    )
                    AutomationDialog(
                        name = autoTrack.name.ifBlank { "Track " + (autoIndex + 1) },
                        color = TrackColors[autoTrack.colorIndex.coerceIn(0, TrackColors.lastIndex)],
                        lanes = AutoLane.values().toList(),
                        pointsFor = { lane ->
                            when (lane) {
                                AutoLane.Volume -> autoTrack.automation
                                AutoLane.Pan -> autoTrack.panAutomation
                                AutoLane.Reverb -> autoTrack.reverbAutomation
                                AutoLane.Delay -> autoTrack.delayAutomation
                            }
                        },
                        emptyValueFor = { lane ->
                            when (lane) {
                                AutoLane.Volume -> 1f
                                AutoLane.Pan -> autoTrack.pan
                                AutoLane.Reverb -> autoTrack.reverbSend
                                AutoLane.Delay -> autoTrack.delaySend
                            }.coerceIn(
                                if (lane == AutoLane.Pan) -1f else 0f,
                                if (lane == AutoLane.Volume) 1.5f else 1f,
                            )
                        },
                        durationMs = autoDuration,
                        playheadMs = playheadMs,
                        locked = recording || exporting,
                        onChange = { lane, points -> setAutomation(autoIndex, lane, points) },
                        onDismiss = { automationTrackIndex = null },
                    )
                }
            }

            if (masterAutoOpen) {
                val masterDuration = maxOf(
                    projectTransportMs(current),
                    current.masterAutomation.maxOfOrNull { it.timeMs } ?: 0L,
                    4000L,
                )
                AutomationDialog(
                    name = "Master",
                    color = StudioTextPrimary,
                    lanes = listOf(AutoLane.Volume),
                    pointsFor = { current.masterAutomation },
                    emptyValueFor = { current.masterVolume.coerceIn(0f, 1f) },
                    volumeHint = "Rides the master fader before the limiter. Holds the first and last point; empty lane = the master fader.",
                    durationMs = masterDuration,
                    playheadMs = playheadMs,
                    locked = recording || exporting,
                    onChange = { _, points -> setMasterAutomation(points) },
                    onDismiss = { masterAutoOpen = false },
                )
            }

            val editingMarker = markerEditId?.let { id -> current.markerById(id) }
            if (editingMarker != null) {
                MarkerDialog(
                    marker = editingMarker,
                    playheadMs = playheadMs,
                    locked = recording || exporting,
                    onRename = { name -> renameMarkerTo(editingMarker.id, name) },
                    onMoveHere = { name -> moveMarkerToPlayhead(editingMarker.id, name) },
                    onDelete = { deleteMarkerById(editingMarker.id) },
                    onDismiss = { markerEditId = null },
                )
            }

            if (limiterOpen) {
                LimiterDialog(
                    enabled = current.limiterEnabled,
                    ceilingDb = current.limiterCeilingDb,
                    releaseMs = current.limiterReleaseMs,
                    lookaheadMs = current.limiterLookaheadMs,
                    truePeak = current.limiterTruePeak,
                    locked = recording || exporting,
                    onEnabledChange = { toggleLimiter() },
                    onCeilingChange = { value -> changeLimiterCeiling(value) },
                    onReleaseChange = { value -> changeLimiterRelease(value) },
                    onLookaheadChange = { value -> changeLimiterLookahead(value) },
                    onTruePeakChange = { enabled -> changeLimiterTruePeak(enabled) },
                    onReset = { resetLimiterSettings() },
                    onDismiss = { limiterOpen = false },
                )
            }

            if (masteringOpen) {
                MasteringDialog(
                    project = current,
                    masterVolume = current.masterVolume,
                    currentTrimDb = current.masteringGainDb,
                    limiterEnabled = current.limiterEnabled,
                    descriptor = buildTimelineDescriptor(current, store),
                    locked = recording || exporting,
                    onApply = { trimDb, targetLufs ->
                        applyMastering(trimDb, targetLufs)
                        masteringOpen = false
                    },
                    onClearTrim = {
                        clearMasteringTrim()
                        masteringOpen = false
                    },
                    onDismiss = { masteringOpen = false },
                )
            }

            val tunableRef = tuneClipRef
            if (tunableRef != null) {
                val tunableTrack = current.tracks.getOrNull(tunableRef.trackIndex)
                val tunableClip = tunableTrack?.clips?.firstOrNull { it.id == tunableRef.clipId }
                if (tunableTrack == null || tunableClip == null) {
                    tuneClipRef = null
                } else {
                    TuneDialog(
                        trackName = tunableTrack.name.ifBlank { "Track " + (tunableRef.trackIndex + 1) },
                        busy = tuning,
                        onApply = { key, scaleId, strength ->
                            startTune(tunableRef, key, scaleId, strength)
                        },
                        onDismiss = {
                            if (!tuning) tuneClipRef = null
                        },
                    )
                }
            }

            val stretchRef = stretchClipRef
            if (stretchRef != null) {
                val stretchTrack = current.tracks.getOrNull(stretchRef.trackIndex)
                val stretchClip = stretchTrack?.clips?.firstOrNull { it.id == stretchRef.clipId }
                if (stretchTrack == null || stretchClip == null) {
                    stretchClipRef = null
                } else {
                    ClipStretchDialog(
                        clip = stretchClip,
                        bpm = current.bpm,
                        timeSigNum = timeSigNumNow,
                        timeSigDen = timeSigDenNow,
                        locked = recording || exporting,
                        onStretch = { delta -> setClipStretch(stretchRef, delta) },
                        onReset = { resetClipStretch(stretchRef) },
                        onAlignStart = { grid -> snapClipStart(stretchRef, grid) },
                        onFitBars = { bars -> fitClipToBars(stretchRef, bars) },
                        onDismiss = { stretchClipRef = null },
                    )
                }
            }

            if (settingsOpen) {
                ProjectSettingsSheet(
                    bpm = bpmNow,
                    timeSigNum = timeSigNumNow,
                    timeSigDen = timeSigDenNow,
                    tempoChangeCount = current.tempoChanges.size,
                    snapEnabled = current.snapEnabled,
                    metronomeEnabled = metronomeNow,
                    countInBars = current.countInBars,
                    recordOffsetMs = current.recordOffsetMs,
                    onBpmChange = { value -> setBpm(value) },
                    onTimeSigChange = { num, den -> setTimeSignature(num, den) },
                    onOpenTempoMap = {
                        settingsOpen = false
                        tempoMapOpen = true
                    },
                    onSnapChange = { enabled -> setSnap(enabled) },
                    onMetronomeChange = { enabled -> setMetronomeEnabled(enabled) },
                    onCountInChange = { bars -> setCountInBars(bars) },
                    onRecordOffsetChange = { ms -> setRecordOffsetMs(ms) },
                    onDismiss = { settingsOpen = false },
                )
            }

            if (tempoMapOpen) {
                TempoMapDialog(
                    baseBpm = bpmNow,
                    changes = current.tempoChanges,
                    timeSigNum = timeSigNumNow,
                    timeSigDen = timeSigDenNow,
                    playheadMs = playheadMs,
                    locked = recording || exporting,
                    onChange = { changes -> setTempoMap(changes) },
                    onDismiss = { tempoMapOpen = false },
                )
            }

            if (helpOpen) {
                HelpSheet(onDismiss = { helpOpen = false })
            }

            if (renameProjectOpen) {
                RenameDialog(
                    title = "Rename project",
                    initial = current.name,
                    label = "Project name",
                    onConfirm = { name ->
                        renameProject(name)
                        renameProjectOpen = false
                    },
                    onDismiss = { renameProjectOpen = false },
                )
            }

            if (exportOptionsOpen) {
                ExportOptionsDialog(
                    trackCount = current.tracks.count { it.clips.isNotEmpty() } +
                        if (current.beat.enabled) 1 else 0,
                    onWav16 = { exportOptionsOpen = false; startExport(ExportKind.Wav16) },
                    onWav24 = { exportOptionsOpen = false; startExport(ExportKind.Wav24) },
                    onM4a = { exportOptionsOpen = false; startExport(ExportKind.M4a) },
                    onMp3 = { exportOptionsOpen = false; startExport(ExportKind.Mp3) },
                    onStems = { exportOptionsOpen = false; startExport(ExportKind.Stems) },
                    midiEnabled = current.beat.steps.any { it > 0f } || current.beat.altSteps.any { it > 0f },
                    onMidi = { exportOptionsOpen = false; startExport(ExportKind.Midi) },
                    onDismiss = { exportOptionsOpen = false },
                )
            }

            if (historyOpen) {
                ProjectHistorySheet(
                    versions = historyVersions,
                    onRestore = { version ->
                        historyOpen = false
                        restoreVersion = version
                    },
                    onDismiss = { historyOpen = false },
                )
            }

            restoreVersion?.let { version ->
                val stamp = SimpleDateFormat("d MMM · HH:mm", Locale.getDefault()).format(Date(version.timestamp))
                AlertDialog(
                    onDismissRequest = { restoreVersion = null },
                    containerColor = StudioPanelRaised,
                    titleContentColor = StudioTextPrimary,
                    textContentColor = StudioTextPrimary,
                    title = { Text("Restore version?") },
                    text = {
                        Text(
                            text = "Replace the project with the snapshot from " + stamp +
                                " (" + version.trackCount + " tracks, " + version.clipCount +
                                " clips). The current state is saved to history first.",
                            color = StudioTextPrimary,
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            restoreVersion = null
                            restoreProjectVersion(version)
                        }) {
                            Text("Restore", color = Accent)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { restoreVersion = null }) {
                            Text("Cancel", color = StudioTextPrimary)
                        }
                    },
                )
            }

            exportResult?.let { result ->
                AlertDialog(
                    onDismissRequest = { exportResult = null },
                    containerColor = StudioSurfaceElevated,
                    titleContentColor = StudioTextPrimary,
                    textContentColor = StudioTextPrimary,
                    title = { Text("Export ready") },
                    text = {
                        Column {
                            Text(
                                text = result.file.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = StudioTextPrimary,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "${formatDuration(result.durationMs)} · ${formatFileSize(result.file.length())} · ${result.format}",
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextSecondary,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Saved in the exports/ folder.",
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextSecondary,
                            )
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { shareFile(context, result.file, result.mime, "Share export") }) {
                            Text("Share", color = Accent)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { exportResult = null }) {
                            Text("Done", color = StudioTextPrimary)
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun ExportOptionsDialog(
    trackCount: Int,
    onWav16: () -> Unit,
    onWav24: () -> Unit,
    onM4a: () -> Unit,
    onMp3: () -> Unit,
    onStems: () -> Unit,
    midiEnabled: Boolean,
    onMidi: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanelRaised,
        titleContentColor = StudioTextPrimary,
        textContentColor = StudioTextPrimary,
        title = {
            Column {
                Text(
                    text = "EXPORT",
                    style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.3.sp),
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(2.dp))
                Text("Choose a format", style = MaterialTheme.typography.titleMedium)
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ExportOptionRow(
                    title = "WAV · 16-bit",
                    subtitle = "48 kHz stereo — small file, works everywhere",
                    onClick = onWav16,
                )
                ExportOptionRow(
                    title = "WAV · 24-bit",
                    subtitle = "48 kHz stereo — mastering quality with headroom",
                    onClick = onWav24,
                )
                ExportOptionRow(
                    title = "M4A · AAC 192 kbps",
                    subtitle = "48 kHz stereo — small file for sharing and social apps",
                    onClick = onM4a,
                )
                ExportOptionRow(
                    title = "MP3 · 192 kbps",
                    subtitle = "48 kHz stereo — plays in every phone, car and player",
                    onClick = onMp3,
                )
                ExportOptionRow(
                    title = "Stems · WAV zip",
                    subtitle = "Track stems (" + trackCount + ") + separate drums & melody, 24-bit WAV",
                    onClick = onStems,
                )
                ExportOptionRow(
                    title = "MIDI · Beat pattern (.mid)",
                    subtitle = if (midiEnabled) {
                        "Drum pattern, tempo and swing for any DAW (channel 10)"
                    } else {
                        "Add notes to the beat grid to enable MIDI export"
                    },
                    enabled = midiEnabled,
                    onClick = onMidi,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Files are saved in the exports/ folder and can be shared straight from the result dialog.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "CANCEL",
                    style = StudioSectionLabel.copy(fontSize = 10.sp, letterSpacing = 1.1.sp),
                    color = StudioTextPrimary,
                )
            }
        },
    )
}

@Composable
private fun ExportOptionRow(title: String, subtitle: String, enabled: Boolean = true, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(StudioSurface)
            .border(1.dp, StudioBorder, RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .semantics { role = Role.Button },
    ) {
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) StudioTextPrimary else StudioTextMuted,
        )
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = StudioTextSecondary)
    }
}

// --- Transport dock ---

@Composable
private fun TransportBar(
    playing: Boolean,
    recording: Boolean,
    loopEnabled: Boolean,
    metronomeEnabled: Boolean,
    exporting: Boolean,
    masterPeak: Float,
    onRewind: () -> Unit,
    onPlayPause: () -> Unit,
    onRecord: () -> Unit,
    onLoop: () -> Unit,
    onMetronome: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(StudioPanel),
    ) {
        Hairline()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(70.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DeckButton(
                label = "Start",
                icon = StudioIconKind.Rewind,
                onClick = onRewind,
                modifier = Modifier.weight(1f),
                accent = false,
            )
            Spacer(Modifier.width(5.dp))
            DeckButton(
                label = if (playing) "Pause" else "Play",
                icon = if (playing) StudioIconKind.Pause else StudioIconKind.Play,
                onClick = onPlayPause,
                modifier = Modifier.weight(1f),
                filled = true,
                enabled = !exporting,
            )
            Spacer(Modifier.width(5.dp))
            DeckButton(
                label = if (recording) "Stop" else "Rec",
                icon = if (recording) StudioIconKind.Stop else StudioIconKind.Record,
                onClick = onRecord,
                modifier = Modifier.weight(1f),
                active = recording,
                danger = true,
                enabled = !exporting,
            )
            Spacer(Modifier.width(5.dp))
            DeckButton(
                label = "Loop",
                icon = StudioIconKind.Loop,
                onClick = onLoop,
                modifier = Modifier.weight(1f),
                active = loopEnabled,
            )
            Spacer(Modifier.width(5.dp))
            DeckButton(
                label = "Click",
                icon = StudioIconKind.Click,
                onClick = onMetronome,
                modifier = Modifier.weight(1f),
                active = metronomeEnabled,
            )
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    modifier = Modifier.height(46.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    VerticalMeter(
                        peak = masterPeak,
                        modifier = Modifier.width(4.dp).fillMaxHeight(),
                    )
                    VerticalMeter(
                        peak = masterPeak,
                        modifier = Modifier.width(4.dp).fillMaxHeight(),
                    )
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "OUT",
                    style = StudioSectionLabel.copy(fontSize = 8.sp, letterSpacing = 0.8.sp),
                    color = StudioTextSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun DeckDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(30.dp)
            .background(StudioHairline),
    )
}

// --- Helpers ---

internal fun formatClipGainDb(db: Float): String {
    val rounded = (db * 10f).roundToInt() / 10f
    return if (rounded == 0f) "0.0" else String.format(Locale.US, "%+.1f", rounded)
}

internal fun formatClipSpeed(speed: Float): String = (speed.coerceIn(0.5f, 2f) * 100f).roundToInt().toString() + "%"

internal fun formatClipStretch(stretch: Float): String =
    (stretch.coerceIn(CLIP_STRETCH_MIN, CLIP_STRETCH_MAX) * 100f).roundToInt().toString() + "%"

internal fun formatClipPitch(semitones: Float): String {
    val rounded = semitones.roundToInt()
    return if (rounded == 0) "0 st" else String.format(Locale.US, "%+d st", rounded)
}

private fun formatFade(ms: Long): String =
    if (ms <= 0L) "OFF" else String.format(Locale.US, "%.2f s", ms / 1000.0)

private fun formatPosition(ms: Long, bpm: Int, numerator: Int = 4, denominator: Int = 4): String {
    val safeMs = ms.coerceAtLeast(0L)
    val (num, den) = normalizeTimeSignature(numerator, denominator)
    val msPerBeat = (60_000.0 / bpm.coerceIn(40, 240)) * (if (den == 8) 0.5 else 1.0)
    val totalBeats = (safeMs / msPerBeat).toLong()
    val bar = totalBeats / num + 1L
    val beat = totalBeats % num + 1L
    return "${formatTimer(safeMs)} · $bar.$beat"
}

private fun nextTrackName(tracks: List<Track>, base: String): String {
    val used = tracks.map { it.name.trim().lowercase() }.toSet()
    var n = 1
    while ("$base $n".lowercase() in used) n++
    return "$base $n"
}

private fun projectStructureKey(project: Project): String = buildString {
    append(project.tracks.size)
    project.tracks.forEach { track ->
        append('|').append(track.id).append(':').append(if (track.frozen) '1' else '0')
            .append(track.frozenFile ?: "").append(',').append(track.deEssAmount)
            .append(",bus,").append(project.busIndexFor(track))
        track.clips.forEach { clip ->
            append(';').append(clip.id).append(',').append(clip.startMs).append(',')
            append(clip.durationMs).append(',').append(clip.safeSourceOffsetMs())
            append(',').append(clip.file)
            append(',').append(clip.safeFadeInMs()).append(',').append(clip.safeFadeOutMs())
            append(',').append(clip.gainDb).append(',').append(clip.speed)
            append(',').append(clip.pitchSemitones)
            append(',').append(clip.safeStretch())
        }
        append("|auto")
        track.automation.forEach { point ->
            append(',').append(point.timeMs).append(':').append(point.gain)
        }
        append("|pan")
        track.panAutomation.forEach { point ->
            append(',').append(point.timeMs).append(':').append(point.gain)
        }
        append("|rev")
        track.reverbAutomation.forEach { point ->
            append(',').append(point.timeMs).append(':').append(point.gain)
        }
        append("|dly")
        track.delayAutomation.forEach { point ->
            append(',').append(point.timeMs).append(':').append(point.gain)
        }
    }
    append("|busids:")
    project.buses.take(MAX_BUSES).forEach { bus ->
        append(bus.id).append(',')
        listOf(
            bus.automation,
            bus.panAutomation,
            bus.reverbAutomation,
            bus.delayAutomation,
        ).forEachIndexed { laneIndex, lane ->
            append('|').append(laneIndex).append(':')
            lane.forEach { point ->
                append(point.timeMs).append(':').append(point.gain).append(';')
            }
        }
    }
    append("|mtrim:").append(project.masteringGainDb)
    append("|mauto")
    project.masterAutomation.forEach { point ->
        append(',').append(point.timeMs).append(':').append(point.gain)
    }
    append("|tempo:").append(project.bpm)
    project.tempoChanges.forEach { change ->
        append(',').append(change.bar).append(':').append(change.bpm)
    }
    append("|beat:").append(if (project.beat.enabled) '1' else '0')
        .append(',').append(project.bpm).append(',').append(project.beat.kit)
        .append(',').append(project.beat.bars).append(',').append(project.beat.swing)
        .append(',').append(project.timeSignatureNumerator)
        .append(',').append(project.timeSignatureDenominator)
        .append(',').append(project.beat.duckAmount)
        .append(',').append(project.beat.duckReleaseMs)
        .append(',').append(project.busIndexForBeat())
    for (snd in 0 until BEAT_SOUNDS) {
        append(',').append(project.busIndexForBeatSound(snd))
    }
    for (pat in 0..1) {
        for (snd in 0 until BEAT_SOUNDS) {
            for (step in 0 until beatStepsFor(
                project.beat.bars,
                project.timeSignatureNumerator,
                project.timeSignatureDenominator,
            )) {
                append(',').append(project.beat.velocityAt(snd, step, pat))
            }
        }
    }
    append("|chain:")
    for (slot in 0 until project.beat.chain.size.coerceIn(1, 8)) {
        append(project.beat.chainSlot(slot))
    }
    val melody = project.melody
    val melodyBars = if (melody.bars >= 2) 2 else 1
    val melodySteps = beatStepsFor(
        melodyBars,
        project.timeSignatureNumerator,
        project.timeSignatureDenominator,
    )
    append("|melody:").append(if (melody.enabled) '1' else '0')
        .append(',').append(melody.synth).append(',').append(melodyBars)
        .append(',').append(melody.gain)
    melody.orderedNotes(melodySteps).forEach { note ->
        append(';').append(note.step).append(',').append(note.length)
            .append(',').append(note.pitch).append(',').append(note.velocity)
    }
}

private enum class ExportKind { Wav16, Wav24, M4a, Mp3, Stems, Midi }

private data class ExportResult(val file: File, val durationMs: Long, val format: String, val mime: String)

private fun safeExportName(project: Project): String = project.name.trim().lowercase()
    .replace(Regex("[^a-z0-9_-]+"), "_")
    .trim('_')
    .ifEmpty { "studio" }
    .take(32)

private fun appendBusLines(sb: StringBuilder, project: Project) {
    project.buses.take(MAX_BUSES).forEachIndexed { index, bus ->
        sb.append("BUS\t").append(bus.volume.coerceIn(0f, 1f)).append('\t')
        sb.append(bus.pan.coerceIn(-1f, 1f)).append('\t')
        sb.append(if (bus.muted) '1' else '0').append('\t')
        sb.append(if (bus.solo) '1' else '0').append('\t')
        sb.append(bus.eqLowDb.coerceIn(-12f, 12f)).append('\t')
        sb.append(bus.eqMidDb.coerceIn(-12f, 12f)).append('\t')
        sb.append(bus.eqHighDb.coerceIn(-12f, 12f)).append('\t')
        sb.append(bus.reverbSend.coerceIn(0f, 1f)).append('\t')
        sb.append(bus.delaySend.coerceIn(0f, 1f)).append('\t')
        sb.append(if (bus.compEnabled) '1' else '0').append('\t')
        sb.append(bus.compThresholdDb.coerceIn(-60f, 0f)).append('\t')
        sb.append(bus.compRatio.coerceIn(1f, 20f)).append('\t')
        sb.append(bus.compAttackMs.coerceIn(COMP_ATTACK_MIN_MS, COMP_ATTACK_MAX_MS)).append('\t')
        sb.append(bus.compReleaseMs.coerceIn(COMP_RELEASE_MIN_MS, COMP_RELEASE_MAX_MS)).append('\t')
        sb.append(bus.compKneeDb.coerceIn(0f, COMP_KNEE_MAX_DB)).append('\t')
        sb.append(bus.compMakeupDb.coerceIn(0f, COMP_MAKEUP_MAX_DB)).append('\n')
        bus.automation.normalizedAutomation(0f, 1.5f).forEach { point ->
            sb.append("BUS_AUTO\t").append(index).append('\t')
                .append(point.timeMs).append('\t').append(point.gain).append('\n')
        }
        bus.panAutomation.normalizedAutomation(-1f, 1f).forEach { point ->
            sb.append("BUS_PAN\t").append(index).append('\t')
                .append(point.timeMs).append('\t').append(point.gain).append('\n')
        }
        bus.reverbAutomation.normalizedAutomation(0f, 1f).forEach { point ->
            sb.append("BUS_REV\t").append(index).append('\t')
                .append(point.timeMs).append('\t').append(point.gain).append('\n')
        }
        bus.delayAutomation.normalizedAutomation(0f, 1f).forEach { point ->
            sb.append("BUS_DLY\t").append(index).append('\t')
                .append(point.timeMs).append('\t').append(point.gain).append('\n')
        }
    }
}

private fun appendTrackLine(sb: StringBuilder, track: Track, busIndex: Int = 0) {
    sb.append("TRACK\t").append(track.volume).append('\t').append(track.pan).append('\t')
    sb.append(if (track.muted) '1' else '0').append('\t')
    sb.append(if (track.solo) '1' else '0').append('\t')
    sb.append(track.eqLowDb).append('\t').append(track.eqMidDb).append('\t')
    sb.append(track.eqHighDb).append('\t')
    sb.append(track.reverbSend).append('\t').append(track.delaySend).append('\t')
    sb.append(if (track.compEnabled) '1' else '0').append('\t')
    sb.append(track.compThresholdDb).append('\t').append(track.compRatio).append('\t')
    sb.append(track.deEssAmount.coerceIn(0f, 1f)).append('\t')
    sb.append(busIndex.coerceIn(0, MAX_BUSES)).append('\t')
    sb.append(if (track.gateEnabled) '1' else '0').append('\t')
    sb.append(track.gateThresholdDb.coerceIn(GATE_MIN_DB, GATE_MAX_DB)).append('\t')
    sb.append(track.gateRangeDb.coerceIn(GATE_MIN_DB, GATE_MAX_DB)).append('\t')
    sb.append(track.gateAttackMs.coerceIn(GATE_ATTACK_MIN_MS, GATE_ATTACK_MAX_MS)).append('\t')
    sb.append(track.gateHoldMs.coerceIn(GATE_HOLD_MIN_MS, GATE_HOLD_MAX_MS)).append('\t')
    sb.append(track.gateReleaseMs.coerceIn(GATE_RELEASE_MIN_MS, GATE_RELEASE_MAX_MS)).append('\t')
    sb.append(track.compAttackMs.coerceIn(COMP_ATTACK_MIN_MS, COMP_ATTACK_MAX_MS)).append('\t')
    sb.append(track.compReleaseMs.coerceIn(COMP_RELEASE_MIN_MS, COMP_RELEASE_MAX_MS)).append('\t')
    sb.append(track.compKneeDb.coerceIn(0f, COMP_KNEE_MAX_DB)).append('\t')
    sb.append(track.compMakeupDb.coerceIn(0f, COMP_MAKEUP_MAX_DB)).append('\n')
}

private fun appendTrackClips(
    sb: StringBuilder,
    project: Project,
    store: ProjectStore,
    index: Int,
    track: Track,
) {
    track.clips.forEach { clip ->
        sb.append("CLIP\t").append(index).append('\t').append(clip.startMs).append('\t')
        sb.append(clip.durationMs).append('\t').append(clip.safeSourceOffsetMs()).append('\t')
        sb.append(store.clipFile(project, clip).absolutePath).append('\t')
        sb.append(clip.safeFadeInMs()).append('\t').append(clip.safeFadeOutMs()).append('\t')
        sb.append(clip.gainDb.coerceIn(-24f, 12f)).append('\t')
        sb.append(clip.speed.coerceIn(0.5f, 2f)).append('\t')
        sb.append(clip.pitchSemitones.coerceIn(-12f, 12f)).append('\t')
        sb.append(clip.safeStretch()).append('\t')
        sb.append(if (clip.muted) '1' else '0').append('\t')
        sb.append(clip.safeFadeShape()).append('\n')
    }
}

/** BEAT + STEP lines for the native step sequencer, when the beat is on. */
private fun appendBeatLines(sb: StringBuilder, project: Project) {
    val beat = project.beat
    val bars = if (beat.bars >= 2) 2 else 1
    sb.append("BEAT\t").append(project.bpm.coerceIn(40, 240)).append('\t')
    sb.append(beat.kit.coerceIn(0, 2)).append('\t').append(bars).append('\t')
    sb.append(beat.swing.coerceIn(0f, 0.5f)).append('\t')
    val chainLen = beat.chain.size.coerceIn(1, 8)
    sb.append(beat.gain.coerceIn(0f, 1.2f)).append('\t')
    sb.append(if (beat.enabled) '1' else '0').append('\t').append(chainLen)
    sb.append('\t').append(beat.duckAmount.coerceIn(0f, 1f))
    sb.append('\t').append(beat.duckReleaseMs.coerceIn(40, 400))
    sb.append('\t').append(beat.pan.coerceIn(-1f, 1f))
    sb.append('\t').append(beat.eqLowDb.coerceIn(-12f, 12f))
    sb.append('\t').append(beat.eqMidDb.coerceIn(-12f, 12f))
    sb.append('\t').append(beat.eqHighDb.coerceIn(-12f, 12f))
    sb.append('\t').append(beat.reverbSend.coerceIn(0f, 1f))
    sb.append('\t').append(beat.delaySend.coerceIn(0f, 1f))
    sb.append('\t').append((project.busIndexForBeat() + 1).coerceIn(0, MAX_BUSES))
    sb.append('\t').append(project.timeSignatureNumerator)
    sb.append('\t').append(project.timeSignatureDenominator).append('\n')
    project.tempoMap().drop(1).forEach { change ->
        sb.append("TEMPO\t").append(change.bar).append('\t').append(change.bpm).append('\n')
    }
    for (slot in 0 until chainLen) {
        sb.append("CHAIN\t").append(slot).append('\t').append(beat.chainSlot(slot)).append('\n')
    }
    // Always describe the kit/grid, even with the beat off, so the engine can
    // audition pads instantly; enabled=0 keeps it silent in the mix.
    for (snd in 0 until BEAT_SOUNDS) {
        sb.append("DRUM\t").append(snd).append('\t')
        sb.append(beat.soundLevel(snd)).append('\t')
        sb.append(if (beat.soundMutedAt(snd)) '1' else '0').append('\t')
        sb.append(beat.soundPan(snd)).append('\t')
        sb.append(beat.soundReverbSend(snd)).append('\t')
        sb.append(beat.soundDelaySend(snd)).append('\t')
        sb.append(project.busIndexForBeatSound(snd)).append('\n')
    }
    for (pat in 0..1) {
        for (snd in 0 until BEAT_SOUNDS) {
            for (step in 0 until beatStepsFor(
                bars,
                project.timeSignatureNumerator,
                project.timeSignatureDenominator,
            )) {
                val velocity = beat.velocityAt(snd, step, pat)
                if (velocity > 0f) {
                    sb.append("STEP\t").append(pat).append('\t').append(snd).append('\t')
                    sb.append(step).append('\t').append(velocity).append('\n')
                }
            }
        }
    }
    // Melody piano roll: always described so the engine replaces its pattern
    // on every timeline rebuild; enabled=0 keeps it silent but auditionable.
    val melody = project.melody
    val melodyBars = if (melody.bars >= 2) 2 else 1
    val melodySteps = beatStepsFor(
        melodyBars,
        project.timeSignatureNumerator,
        project.timeSignatureDenominator,
    )
    sb.append("MELODY\t").append(if (melody.enabled) '1' else '0').append('\t')
    sb.append(melody.synth.coerceIn(0, 2)).append('\t').append(melodyBars).append('\t')
    sb.append(melody.gain.coerceIn(0f, 1.2f)).append('\t')
    sb.append(project.timeSignatureNumerator).append('\t')
    sb.append(project.timeSignatureDenominator).append('\t')
    sb.append(melody.swingValue()).append('\n')
    melody.orderedNotes(melodySteps).forEach { note ->
        sb.append("MNOTE\t").append(note.step).append('\t').append(note.length)
            .append('\t').append(note.pitch).append('\t').append(note.velocity)
            .append('\t').append(note.nudgeValue()).append('\n')
    }
}

/** Drums-only stem: Beat strip without the melody, no tracks and no limiter. */
private fun buildDrumStemDescriptor(project: Project): String = buildString {
    appendBeatLines(this, project.copy(melody = project.melody.copy(enabled = false)))
    append("MASTER\t1.0\t0\n")
}

/** Melody-only stem: melody synth without drums, no tracks and no limiter. */
private fun buildMelodyStemDescriptor(project: Project): String = buildString {
    appendBeatLines(this, project.copy(beat = project.beat.copy(enabled = false)))
    append("MASTER\t1.0\t0\n")
}

/** Duration of the transported project: clips plus beat/melody loop pads. */
private fun projectTransportMs(project: Project): Long {
    val clipsMs = project.totalDurationMs()
    val autoMs = project.automationEndMs()
    val base = maxOf(clipsMs, autoMs)
    val tempoMap = project.tempoMap()
    val num = project.timeSignatureNumerator
    val den = project.timeSignatureDenominator
    var loopMs = 0L
    if (project.beat.enabled) {
        val chainLen = project.beat.chain.size.coerceIn(1, 8)
        val patternMs = tempoMap.beatPatternMs(project.beat.bars, num, den)
        val cycleMs = tempoMap.beatPatternMs(project.beat.bars * chainLen, num, den)
        val minMs = if (clipsMs > 0L) patternMs else
            tempoMap.beatPatternMs(project.beat.bars * 4, num, den)
        loopMs = maxOf(loopMs, minMs, cycleMs)
    }
    val melody = project.melody
    if (melody.enabled && melody.notes.isNotEmpty()) {
        val melodyBars = if (melody.bars >= 2) 2 else 1
        val patternMs = tempoMap.beatPatternMs(melodyBars, num, den)
        val minMs = if (clipsMs > 0L) patternMs else
            tempoMap.beatPatternMs(melodyBars * 4, num, den)
        loopMs = maxOf(loopMs, minMs)
    }
    return maxOf(base, loopMs)
}

private fun appendAutomationLines(sb: StringBuilder, trackIndex: Int, track: Track) {
    for (point in track.automation.normalizedAutomation()) {
        sb.append("AUTO\t").append(trackIndex).append('\t').append(point.timeMs).append('\t')
        sb.append(point.gain).append('\n')
    }
    for (point in track.panAutomation.normalizedAutomation(-1f, 1f)) {
        sb.append("PAN\t").append(trackIndex).append('\t').append(point.timeMs).append('\t')
        sb.append(point.gain).append('\n')
    }
    for (point in track.reverbAutomation.normalizedAutomation(0f, 1f)) {
        sb.append("REV\t").append(trackIndex).append('\t').append(point.timeMs).append('\t')
        sb.append(point.gain).append('\n')
    }
    for (point in track.delayAutomation.normalizedAutomation(0f, 1f)) {
        sb.append("DLY\t").append(trackIndex).append('\t').append(point.timeMs).append('\t')
        sb.append(point.gain).append('\n')
    }
}

private fun buildTimelineDescriptor(project: Project, store: ProjectStore): String = buildString {
    appendBusLines(this, project)
    project.tracks.forEachIndexed { index, track ->
        appendTrackLine(this, track, project.busIndexFor(track) + 1)
        appendAutomationLines(this, index, track)
    }
    append("MASTER\t").append(project.masterVolume).append('\t')
    append(if (project.limiterEnabled) '1' else '0').append('\t')
    append(project.masteringGainDb.coerceIn(MASTERING_MIN_DB, MASTERING_MAX_DB))
    append('\t').append(project.masterEqLowDb.coerceIn(-12f, 12f))
    append('\t').append(project.masterEqMidDb.coerceIn(-12f, 12f))
    append('\t').append(project.masterEqHighDb.coerceIn(-12f, 12f))
    append('\t').append(
        project.limiterCeilingDb.coerceIn(
            MASTER_LIMITER_CEILING_MIN_DB,
            MASTER_LIMITER_CEILING_MAX_DB,
        ),
    )
    append('\t').append(
        project.limiterReleaseMs.coerceIn(
            MASTER_LIMITER_RELEASE_MIN_MS,
            MASTER_LIMITER_RELEASE_MAX_MS,
        ),
    )
    append('\t').append(
        project.limiterLookaheadMs.coerceIn(
            MASTER_LIMITER_LOOKAHEAD_MIN_MS,
            MASTER_LIMITER_LOOKAHEAD_MAX_MS,
        ),
    )
    append('\t').append(if (project.limiterTruePeak) '1' else '0')
    append('\n')
    for (point in project.masterAutomation.normalizedAutomation(0f, 1f)) {
        append("MASTER_AUTO\t").append(point.timeMs).append('\t').append(point.gain).append('\n')
    }
    appendBeatLines(this, project)
    project.tracks.forEachIndexed { index, track ->
        appendTrackClips(this, project, store, index, track)
    }
    // Frozen tracks swap their clips + live chain for the rendered mixdown.
    project.tracks.forEachIndexed { index, track ->
        if (track.frozen) {
            val file = store.frozenFile(project, track)
            if (file.isFile) {
                append("FREEZE	").append(index).append('\t').append(file.absolutePath).append('\n')
            }
        }
    }
}

/** Isolated dry render of one clip with its speed/pitch/stretch baked in, start shifted to 0. */
private fun buildClipRenderDescriptor(
    project: Project,
    store: ProjectStore,
    track: Track,
    clip: Clip,
): String = buildString {
    val dry = clip.copy(
        startMs = 0L,
        gainDb = 0f,
        fadeInMs = 0L,
        fadeOutMs = 0L,
        muted = false,
        groupId = null,
    )
    val isolated = track.copy(
        volume = 1f,
        pan = 0f,
        muted = false,
        solo = false,
        eqLowDb = 0f,
        eqMidDb = 0f,
        eqHighDb = 0f,
        reverbSend = 0f,
        delaySend = 0f,
        compEnabled = false,
        frozen = false,
        frozenFile = null,
        clips = listOf(dry),
        takes = emptyList(),
        automation = emptyList(),
        deEssAmount = 0f,
        gateEnabled = false,
        busId = null,
        panAutomation = emptyList(),
        reverbAutomation = emptyList(),
        delayAutomation = emptyList(),
    )
    appendTrackLine(this, isolated, 0)
    append("MASTER\t1.0\t0\n")
    appendTrackClips(this, project, store, 0, isolated)
}

/** One track rendered pre-master with its full chain (EQ, compressor, fader, pan, FX sends). */
private fun buildFreezeDescriptor(project: Project, store: ProjectStore, track: Track): String = buildString {
    appendTrackLine(this, track.copy(muted = false, solo = false, frozen = false, frozenFile = null))
    append("MASTER\t1.0\t0\n")
    appendTrackClips(this, project, store, 0, track)
}

/** Pre-master stem: one track's chain (gain, pan, EQ, sends) without mute/solo or limiter. */
private fun buildStemDescriptor(project: Project, store: ProjectStore, track: Track): String = buildString {
    appendTrackLine(this, track.copy(muted = false, solo = false))
    appendAutomationLines(this, 0, track)
    append("MASTER\t").append(project.masterVolume).append("\t0\n")
    appendTrackClips(this, project, store, 0, track)
}

private fun exportProject(
    context: Context,
    store: ProjectStore,
    project: Project,
    bitDepth: Int,
): Pair<ExportResult?, String?> {
    val base = context.getExternalFilesDir(null) ?: context.filesDir
    val dir = File(base, "exports")
    if (!dir.exists() && !dir.mkdirs()) {
        return null to "Could not create the export folder."
    }
    val safeName = safeExportName(project)
    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val tag = if (bitDepth == 24) "_24bit" else ""
    val file = File(dir, safeName + "_" + stamp + tag + ".wav")
    val descriptor = buildTimelineDescriptor(project, store)
    val durationMs = AudioEngine.exportWav(descriptor, file.absolutePath, bitDepth)
    if (durationMs <= 0L) {
        file.delete()
        return null to "Export failed. Check that the clips still exist."
    }
    return ExportResult(
        file = file,
        durationMs = durationMs,
        format = "48 kHz stereo WAV · " + bitDepth + "-bit",
        mime = "audio/wav",
    ) to null
}

private fun exportM4a(
    context: Context,
    store: ProjectStore,
    project: Project,
): Pair<ExportResult?, String?> {
    val base = context.getExternalFilesDir(null) ?: context.filesDir
    val dir = File(base, "exports")
    if (!dir.exists() && !dir.mkdirs()) {
        return null to "Could not create the export folder."
    }
    val safeName = safeExportName(project)
    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val tempWav = File(context.cacheDir, "studio_m4a_" + stamp + ".wav")
    val out = File(dir, safeName + "_" + stamp + ".m4a")
    try {
        val descriptor = buildTimelineDescriptor(project, store)
        val durationMs = AudioEngine.exportWav(descriptor, tempWav.absolutePath, 16)
        if (durationMs <= 0L) {
            return null to "Export failed. Check that the clips still exist."
        }
        if (!transcodeWavToM4a(tempWav, out)) {
            out.delete()
            return null to "M4A encoding is not available on this device. Export WAV instead."
        }
        return ExportResult(
            file = out,
            durationMs = durationMs,
            format = "AAC 192 kbps · 48 kHz stereo M4A",
            mime = "audio/mp4",
        ) to null
    } finally {
        tempWav.delete()
    }
}

private fun exportMp3(
    context: Context,
    store: ProjectStore,
    project: Project,
): Pair<ExportResult?, String?> {
    val base = context.getExternalFilesDir(null) ?: context.filesDir
    val dir = File(base, "exports")
    if (!dir.exists() && !dir.mkdirs()) {
        return null to "Could not create the export folder."
    }
    val safeName = safeExportName(project)
    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val tempWav = File(context.cacheDir, "studio_mp3_" + stamp + ".wav")
    val out = File(dir, safeName + "_" + stamp + ".mp3")
    try {
        val descriptor = buildTimelineDescriptor(project, store)
        val durationMs = AudioEngine.exportWav(descriptor, tempWav.absolutePath, 16)
        if (durationMs <= 0L) {
            return null to "Export failed. Check that the clips still exist."
        }
        if (!Mp3Encoder.encodeWavToMp3(tempWav, out, 192)) {
            out.delete()
            return null to "MP3 encoding failed. Export WAV or M4A instead."
        }
        return ExportResult(
            file = out,
            durationMs = durationMs,
            format = "MP3 192 kbps · 48 kHz stereo",
            mime = "audio/mpeg",
        ) to null
    } finally {
        tempWav.delete()
    }
}

private fun exportBeatMidi(
    context: Context,
    project: Project,
): Pair<ExportResult?, String?> {
    val base = context.getExternalFilesDir(null) ?: context.filesDir
    val dir = File(base, "exports")
    if (!dir.exists() && !dir.mkdirs()) {
        return null to "Could not create the export folder."
    }
    val safeName = safeExportName(project)
    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val out = File(dir, safeName + "_" + stamp + ".mid")
    return try {
        out.writeBytes(
            beatToMidi(
                project.beat,
                project.bpm,
                project.timeSignatureNumerator,
                project.timeSignatureDenominator,
                project.tempoChanges,
                project.melody,
            ),
        )
        val tempoMap = project.tempoMap()
        var durationMs = tempoMap.beatPatternMs(
            project.beat.bars * project.beat.chain.size.coerceIn(1, 8),
            project.timeSignatureNumerator,
            project.timeSignatureDenominator,
        )
        if (project.melody.enabled && project.melody.notes.isNotEmpty()) {
            val melodyBars = if (project.melody.bars >= 2) 2 else 1
            durationMs = maxOf(
                durationMs,
                tempoMap.beatPatternMs(
                    melodyBars,
                    project.timeSignatureNumerator,
                    project.timeSignatureDenominator,
                ),
            )
        }
        ExportResult(
            file = out,
            durationMs = durationMs,
            format = "Standard MIDI File · drums ch 10 · melody ch 1",
            mime = "audio/midi",
        ) to null
    } catch (e: Exception) {
        out.delete()
        null to (e.message ?: "Could not write the MIDI file.")
    }
}

private fun exportStems(
    context: Context,
    store: ProjectStore,
    project: Project,
): Pair<ExportResult?, String?> {
    val base = context.getExternalFilesDir(null) ?: context.filesDir
    val dir = File(base, "exports")
    if (!dir.exists() && !dir.mkdirs()) {
        return null to "Could not create the export folder."
    }
    val safeName = safeExportName(project)
    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val folder = File(dir, safeName + "_stems_" + stamp)
    if (!folder.exists() && !folder.mkdirs()) {
        return null to "Could not create the stems folder."
    }
    var maxDurationMs = 0L
    var exported = 0
    for ((index, track) in project.tracks.withIndex()) {
        if (track.clips.isEmpty()) continue
        val trackName = track.name.trim().lowercase()
            .replace(Regex("[^a-z0-9_-]+"), "_")
            .trim('_')
            .ifEmpty { "track" }
            .take(24)
        val file = File(folder, (index + 1).toString().padStart(2, '0') + "_" + trackName + ".wav")
        val descriptor = buildStemDescriptor(project, store, track)
        val durationMs = AudioEngine.exportWav(descriptor, file.absolutePath, 24)
        if (durationMs <= 0L) {
            file.delete()
            folder.deleteRecursively()
            return null to "Stem export failed for " + track.name + "."
        }
        maxDurationMs = maxOf(maxDurationMs, durationMs)
        exported++
    }
    val melodyHasNotes = project.melody.enabled && project.melody.notes.isNotEmpty()
    val minMs = project.totalDurationMs().coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    var stemSlot = project.tracks.size + 1
    if (project.beat.enabled) {
        val file = File(folder, stemSlot.toString().padStart(2, '0') + "_drums.wav")
        val durationMs = AudioEngine.exportWavMinDuration(
            buildDrumStemDescriptor(project),
            file.absolutePath,
            24,
            minMs,
        )
        if (durationMs <= 0L) {
            file.delete()
            folder.deleteRecursively()
            return null to "Stem export failed for the drums."
        }
        maxDurationMs = maxOf(maxDurationMs, durationMs)
        exported++
        stemSlot++
    }
    if (melodyHasNotes) {
        val file = File(folder, stemSlot.toString().padStart(2, '0') + "_melody.wav")
        val durationMs = AudioEngine.exportWavMinDuration(
            buildMelodyStemDescriptor(project),
            file.absolutePath,
            24,
            minMs,
        )
        if (durationMs <= 0L) {
            file.delete()
            folder.deleteRecursively()
            return null to "Stem export failed for the melody."
        }
        maxDurationMs = maxOf(maxDurationMs, durationMs)
        exported++
        stemSlot++
    }
    if (exported == 0) {
        folder.deleteRecursively()
        return null to "Add a clip, a Beat or melody notes before exporting stems."
    }
    val zip = File(dir, safeName + "_stems_" + stamp + ".zip")
    try {
        ZipOutputStream(BufferedOutputStream(FileOutputStream(zip))).use { zos ->
            folder.listFiles()?.sortedBy { it.name }?.forEach { entry ->
                if (entry.isFile) {
                    zos.putNextEntry(ZipEntry(entry.name))
                    entry.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }
            }
        }
    } catch (e: Exception) {
        zip.delete()
        return null to "Could not pack the stems zip."
    }
    return ExportResult(
        file = zip,
        durationMs = maxDurationMs,
        format = "Stems zip · " + exported + " stems · 24-bit WAV",
        mime = "application/zip",
    ) to null
}

private fun shareFile(context: Context, file: File, mime: String, title: String) {
    try {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, title))
    } catch (e: Exception) {
        // Share sheet unavailable: the file still exists in exports/.
    }
}

private fun formatFileSize(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
    bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024f)
    else -> "$bytes B"
}

internal fun importWav(
    context: Context,
    store: ProjectStore,
    projectId: String,
    uri: Uri,
    clipId: String,
    startMs: Long,
): Pair<Project?, String?> {
    val before = store.loadProject(projectId) ?: return null to "Project not found."
    if (before.tracks.size >= MAX_TRACKS) {
        return null to "This project already has $MAX_TRACKS tracks."
    }
    val file = store.newClipFile(projectId, clipId)
    val copied = try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
            true
        } ?: false
    } catch (e: Exception) {
        false
    }
    if (!copied) {
        file.delete()
        return null to "Could not copy the selected file. Check free storage and try again."
    }
    val info = WavFiles.readInfo(file)
    if (info == null) {
        file.delete()
        return null to "Only WAV files (PCM or float) can be imported right now. Pick a .wav file."
    }
    val existing = store.loadProject(projectId)
    if (existing == null) {
        file.delete()
        return null to "Project not found."
    }
    val updated = store.addTrack(
        projectId,
        Track(
            id = UUID.randomUUID().toString(),
            name = nextTrackName(existing.tracks, "Imported"),
            colorIndex = nextTrackColor(existing.tracks),
            clips = listOf(
                Clip(
                    id = clipId,
                    file = "clips/$clipId.wav",
                    startMs = startMs,
                    durationMs = info.durationMs,
                    sourceOffsetMs = 0L,
                    sourceDurationMs = info.durationMs,
                ),
            ),
        ),
    )
    if (updated == null) {
        file.delete()
        return null to "Could not add the track."
    }
    return updated to null
}

private fun nextTrackColor(tracks: List<Track>): Int =
    (0 until TrackColors.size).firstOrNull { c -> tracks.none { it.colorIndex == c } }
        ?: (tracks.size % TrackColors.size)

@Composable
private fun EditorTopBar(
    projectName: String,
    countingIn: Boolean,
    recording: Boolean,
    exporting: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    canAddTrack: Boolean,
    menuOpen: Boolean,
    onBack: () -> Unit,
    onRename: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onMenuOpen: () -> Unit,
    onMenuDismiss: () -> Unit,
    onExport: () -> Unit,
    onHistory: () -> Unit,
    onAddTrack: () -> Unit,
    onSettings: () -> Unit,
    onHelp: () -> Unit,
    onClose: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .background(StudioSurface)
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StudioIconButton(
            kind = StudioIconKind.Back,
            contentDescription = "Back to projects",
            onClick = onBack,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(4.dp))
                .clickable(enabled = !recording) { onRename() }
                .padding(horizontal = 4.dp, vertical = 4.dp),
        ) {
            Text(
                text = projectName,
                style = MaterialTheme.typography.titleSmall,
                color = StudioTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                LedDot(
                    color = when {
                        countingIn -> StudioMeterMid
                        recording -> Accent
                        else -> StudioMeterLow
                    },
                    size = 4.dp,
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = when {
                        countingIn -> "COUNT-IN"
                        recording -> "RECORDING"
                        else -> "SAVED"
                    },
                    style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.2.sp),
                    color = when {
                        countingIn -> StudioMeterMid
                        recording -> Accent
                        else -> StudioTextSecondary
                    },
                    maxLines = 1,
                )
            }
        }
        StudioIconButton(
            kind = StudioIconKind.Undo,
            contentDescription = "Undo",
            onClick = onUndo,
            enabled = canUndo && !recording,
        )
        StudioIconButton(
            kind = StudioIconKind.Redo,
            contentDescription = "Redo",
            onClick = onRedo,
            enabled = canRedo && !recording,
        )
        Box {
            StudioIconButton(
                kind = StudioIconKind.More,
                contentDescription = "Project menu",
                onClick = onMenuOpen,
            )
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = onMenuDismiss,
                containerColor = StudioPanelRaised,
            ) {
                DropdownMenuItem(
                    text = { Text("Export audio…", color = StudioTextPrimary) },
                    onClick = { onMenuDismiss(); onExport() },
                    enabled = !recording && !exporting,
                )
                DropdownMenuItem(
                    text = { Text("Version history", color = StudioTextPrimary) },
                    enabled = !recording && !exporting,
                    onClick = { onMenuDismiss(); onHistory() },
                )
                DropdownMenuItem(
                    text = { Text("Add track", color = StudioTextPrimary) },
                    enabled = canAddTrack && !recording,
                    onClick = { onMenuDismiss(); onAddTrack() },
                )
                DropdownMenuItem(
                    text = { Text("Project settings", color = StudioTextPrimary) },
                    onClick = { onMenuDismiss(); onSettings() },
                )
                DropdownMenuItem(
                    text = { Text("Rename project", color = StudioTextPrimary) },
                    enabled = !recording,
                    onClick = { onMenuDismiss(); onRename() },
                )
                DropdownMenuItem(
                    text = { Text("Help & tips", color = StudioTextPrimary) },
                    onClick = { onMenuDismiss(); onHelp() },
                )
                DropdownMenuItem(
                    text = { Text("Close project", color = StudioTextPrimary) },
                    onClick = { onMenuDismiss(); onClose() },
                )
            }
        }
    }

}

@Composable
private fun EditorDeckReadout(
    positionMs: Long,
    isRecording: Boolean,
    bpm: Int,
    timeSigNum: Int,
    timeSigDen: Int,
    tempoChanges: List<TempoChange> = emptyList(),
    onOpenSettings: () -> Unit,
) {
    val tempoMap = remember(bpm, tempoChanges) { buildTempoMap(bpm, tempoChanges) }
    val activeBpm = tempoMap.bpmAtMs(positionMs, timeSigNum, timeSigDen)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .background(StudioPanelSunken),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        ) {
            Text(
                text = "POSITION",
                style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                color = StudioTextSecondary,
                maxLines = 1,
            )
            Text(
                text = formatTimer(positionMs),
                style = StudioReadoutLarge.copy(fontSize = 21.sp, lineHeight = 24.sp),
                color = if (isRecording) Accent else StudioTextPrimary,
                maxLines = 1,
            )
        }
        DeckDivider()
        Column(modifier = Modifier.width(58.dp).padding(horizontal = 8.dp)) {
            Text(
                text = "BAR",
                style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                color = StudioTextSecondary,
                maxLines = 1,
            )
            Text(
                text = tempoMap.tempoBarBeat(positionMs, timeSigNum, timeSigDen),
                style = StudioReadoutMedium.copy(fontSize = 14.sp),
                color = StudioTextPrimary,
                maxLines = 1,
            )
        }
        DeckDivider()
        Column(
            modifier = Modifier
                .width(66.dp)
                .fillMaxHeight()
                .clickable { onOpenSettings() }
                .semantics {
                    role = Role.Button
                    contentDescription = "Tempo $activeBpm BPM at the playhead. Open project settings"
                }
                .padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = "TEMPO",
                style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                color = StudioTextSecondary,
                maxLines = 1,
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "$activeBpm",
                    style = StudioReadoutMedium.copy(fontSize = 14.sp),
                    color = StudioTextPrimary,
                    maxLines = 1,
                )
                Spacer(Modifier.width(3.dp))
                Text(
                    text = "BPM",
                    style = StudioReadoutSmall.copy(fontSize = 8.sp),
                    color = StudioTextMuted,
                    maxLines = 1,
                    modifier = Modifier.padding(bottom = 2.dp),
                )
            }
        }
    }

}
