package com.studio.daw

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studio.audio.AudioEngine
import com.studio.data.model.BeatPattern
import com.studio.data.model.AutomationPoint
import com.studio.data.model.Bus
import com.studio.data.model.COMP_ATTACK_DEFAULT_MS
import com.studio.data.model.COMP_ATTACK_MAX_MS
import com.studio.data.model.COMP_ATTACK_MIN_MS
import com.studio.data.model.COMP_KNEE_DEFAULT_DB
import com.studio.data.model.COMP_KNEE_MAX_DB
import com.studio.data.model.COMP_MAKEUP_DEFAULT_DB
import com.studio.data.model.COMP_MAKEUP_MAX_DB
import com.studio.data.model.COMP_RELEASE_DEFAULT_MS
import com.studio.data.model.COMP_RELEASE_MAX_MS
import com.studio.data.model.COMP_RELEASE_MIN_MS
import com.studio.data.model.MAX_BUSES
import com.studio.data.model.MAX_TRACKS
import com.studio.data.model.Track
import com.studio.data.model.MAX_PRESET_NAME
import com.studio.data.model.MAX_USER_PRESETS
import com.studio.data.model.TrackPreset
import com.studio.data.model.cleanPresetName
import com.studio.data.model.toPreset
import com.studio.data.model.trackPresets
import com.studio.design.Accent
import com.studio.design.StudioBorder
import com.studio.design.StudioHairline
import com.studio.design.StudioPanel
import com.studio.design.StudioPanelRaised
import com.studio.design.StudioPanelSunken
import com.studio.design.StudioReadoutSmall
import com.studio.design.StudioSectionLabel
import com.studio.design.StudioSurface
import com.studio.design.TrackColors
import com.studio.design.StudioTextMuted
import com.studio.design.StudioTextPrimary
import com.studio.design.StudioTextSecondary
import java.util.Locale
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Studio Mix view: master strip + one strip per track, sized to the available
 * height. Simple mode keeps volume, LED meter and mute/solo; Pro adds the pan
 * knob and the 3-band EQ button. All meters are driven by live engine peaks.
 */
@Composable
fun MixerPanel(
    tracks: List<Track>,
    masterVolume: Float,
    masterEqLowDb: Float = 0f,
    masterEqMidDb: Float = 0f,
    masterEqHighDb: Float = 0f,
    onMasterEqChange: (Float, Float, Float) -> Unit = { _, _, _ -> },
    masterAutoActive: Boolean = false,
    onOpenMasterAutomation: () -> Unit = {},
    onOpenMastering: () -> Unit = {},
    onMasterVolumeChange: (Float) -> Unit,
    onMasterVolumeFinished: () -> Unit,
    onVolumeChange: (Int, Float) -> Unit,
    onVolumeChangeFinished: (Int) -> Unit,
    onPanChange: (Int, Float) -> Unit,
    onPanChangeFinished: (Int) -> Unit,
    onToggleMute: (Int) -> Unit,
    onToggleSolo: (Int) -> Unit,
    onEqChange: (Int, Float, Float, Float) -> Unit,
    onEqFinished: (Int) -> Unit,
    onCompEnabledChange: (Int, Boolean) -> Unit,
    onCompThresholdChange: (Int, Float) -> Unit,
    onCompRatioChange: (Int, Float) -> Unit,
    onCompAttackChange: (Int, Float) -> Unit = { _, _ -> },
    onCompReleaseChange: (Int, Float) -> Unit = { _, _ -> },
    onCompKneeChange: (Int, Float) -> Unit = { _, _ -> },
    onCompMakeupChange: (Int, Float) -> Unit = { _, _ -> },
    onGateEnabledChange: (Int, Boolean) -> Unit = { _, _ -> },
    onGateThresholdChange: (Int, Float) -> Unit = { _, _ -> },
    onGateRangeChange: (Int, Float) -> Unit = { _, _ -> },
    onGateAttackChange: (Int, Float) -> Unit = { _, _ -> },
    onGateHoldChange: (Int, Float) -> Unit = { _, _ -> },
    onGateReleaseChange: (Int, Float) -> Unit = { _, _ -> },
    limiterEnabled: Boolean,
    limiterCeilingDb: Float = -0.5f,
    limiterReleaseMs: Float = 70f,
    limiterTruePeak: Boolean = true,
    limiterLookaheadMs: Float = 2f,
    onOpenLimiter: () -> Unit = {},
    onReverbSendChange: (Int, Float) -> Unit,
    onDelaySendChange: (Int, Float) -> Unit,
    onDeEssChange: (Int, Float) -> Unit = { _, _ -> },
    onPresetApply: (Int, TrackPreset) -> Unit = { _, _ -> },
    userPresets: List<TrackPreset> = emptyList(),
    onSaveUserPreset: (Int, String) -> Boolean = { _, _ -> false },
    onDeleteUserPreset: (String) -> Unit = {},
    buses: List<Bus> = emptyList(),
    beatBusId: String? = null,
    onAddBus: () -> Unit = {},
    onAssignBeatBus: (String?) -> Unit = {},
    onBusVolumeChange: (Int, Float) -> Unit = { _, _ -> },
    onBusPanChange: (Int, Float) -> Unit = { _, _ -> },
    onBusToggleMute: (Int) -> Unit = {},
    onBusToggleSolo: (Int) -> Unit = {},
    onBusEqChange: (Int, Float, Float, Float) -> Unit = { _, _, _, _ -> },
    onBusFxChange: (Int, Bus) -> Unit = { _, _ -> },
    onBusAutomationChange: (Int, AutoLane, List<AutomationPoint>) -> Unit = { _, _, _ -> },
    playheadMs: Long = 0L,
    projectDurationMs: Long = 60000L,
    onBusRename: (Int, String) -> Unit = { _, _ -> },
    onBusDelete: (Int) -> Unit = {},
    locked: Boolean = false,
    beat: BeatPattern = BeatPattern(),
    onBeatGainChange: (Float) -> Unit = {},
    onBeatPanChange: (Float) -> Unit = {},
    onBeatEqChange: (Float, Float, Float) -> Unit = { _, _, _ -> },
    onBeatSendsChange: (Float, Float) -> Unit = { _, _ -> },
    simpleMode: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var eqIndex by remember { mutableStateOf<Int?>(null) }
    var sendIndex by remember { mutableStateOf<Int?>(null) }
    var compIndex by remember { mutableStateOf<Int?>(null) }
    var presetIndex by remember { mutableStateOf<Int?>(null) }
    var busEqIndex by remember { mutableStateOf<Int?>(null) }
    var busFxIndex by remember { mutableStateOf<Int?>(null) }
    var busAutoIndex by remember { mutableStateOf<Int?>(null) }
    var busOptionsIndex by remember { mutableStateOf<Int?>(null) }
    var beatRouteOpen by remember { mutableStateOf(false) }
    var masterEqOpen by remember { mutableStateOf(false) }
    var analyzerOpen by remember { mutableStateOf(false) }
    var masterPeak by remember { mutableFloatStateOf(0f) }
    var beatPeak by remember { mutableFloatStateOf(0f) }
    var trackPeaks by remember { mutableStateOf(List(MAX_TRACKS) { 0f }) }
    var busPeaks by remember { mutableStateOf(List(MAX_BUSES) { 0f }) }
    var cpuLoad by remember { mutableFloatStateOf(0f) }
    var grDb by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        while (true) {
            masterPeak = AudioEngine.getMasterPeak()
            beatPeak = AudioEngine.getBeatPeak()
            trackPeaks = List(MAX_TRACKS) { i -> AudioEngine.getTrackPeak(i) }
            busPeaks = List(MAX_BUSES) { i -> AudioEngine.getBusPeak(i) }
            cpuLoad = AudioEngine.getCpuLoad()
            grDb = AudioEngine.getMasterGainReductionDb()
            delay(50L)
        }
    }

    Column(modifier = modifier.fillMaxWidth().background(StudioSurface)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .background(StudioPanelSunken)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "MIXER",
                style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.3.sp),
                color = StudioTextSecondary,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "CPU " + (cpuLoad * 100f).roundToInt().coerceIn(0, 999) + "%",
                style = StudioReadoutSmall.copy(fontSize = 9.sp),
                color = if (cpuLoad > 0.8f) StudioTextPrimary else StudioTextSecondary,
                maxLines = 1,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "${tracks.size} TRACKS · ${if (simpleMode) "SIMPLE" else "PRO"}",
                style = StudioReadoutSmall.copy(fontSize = 9.sp),
                color = StudioTextSecondary,
                maxLines = 1,
            )
        }
        Hairline()

        if (tracks.isEmpty() && !beat.enabled) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(16.dp),
                contentAlignment = Alignment.TopStart,
            ) {
                StudioPanel(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "No channels yet",
                            style = MaterialTheme.typography.titleSmall,
                            color = StudioTextPrimary,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Add a track in the Record view first. Each track gets its own fader, meter, mute and solo here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextSecondary,
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MasterStrip(
                    volume = masterVolume,
                    eqActive = abs(masterEqLowDb) >= 0.05f || abs(masterEqMidDb) >= 0.05f ||
                        abs(masterEqHighDb) >= 0.05f,
                    onOpenEq = { masterEqOpen = true },
                    autoActive = masterAutoActive,
                    onOpenAutomation = onOpenMasterAutomation,
                    onOpenMastering = onOpenMastering,
                    peak = masterPeak,
                    limiterEnabled = limiterEnabled,
                    grDb = grDb,
                    onChange = onMasterVolumeChange,
                    onFinished = onMasterVolumeFinished,
                    limiterCeilingDb = limiterCeilingDb,
                    limiterReleaseMs = limiterReleaseMs,
                    limiterTruePeak = limiterTruePeak,
                    limiterLookaheadMs = limiterLookaheadMs,
                    onOpenLimiter = onOpenLimiter,
                    onOpenAnalyzer = { analyzerOpen = true },
                )
                if (beat.enabled) {
                    BeatStrip(
                        beat = beat,
                        buses = buses,
                        beatBusId = beatBusId,
                        peak = beatPeak,
                        simpleMode = simpleMode,
                        locked = locked,
                        onOpenRoute = { beatRouteOpen = true },
                        onVolumeChange = onBeatGainChange,
                        onPanChange = onBeatPanChange,
                        onEqChange = onBeatEqChange,
                        onSendsChange = onBeatSendsChange,
                    )
                }
                buses.forEachIndexed { index, bus ->
                    BusStrip(
                        index = index,
                        bus = bus,
                        routedCount = tracks.count { it.busId == bus.id },
                        peak = busPeaks.getOrElse(index) { 0f },
                        simpleMode = simpleMode,
                        onVolumeChange = { onBusVolumeChange(index, it) },
                        onPanChange = { onBusPanChange(index, it) },
                        onToggleMute = { onBusToggleMute(index) },
                        onToggleSolo = { onBusToggleSolo(index) },
                        onOpenEq = { busEqIndex = index },
                        onOpenFx = { busFxIndex = index },
                        onOpenOptions = { busOptionsIndex = index },
                    )
                }
                if (buses.size < MAX_BUSES) {
                    AddBusTile(onClick = onAddBus)
                }
                tracks.forEachIndexed { index, track ->
                    ChannelStrip(
                        index = index,
                        track = track,
                        peak = trackPeaks.getOrElse(index) { 0f },
                        simpleMode = simpleMode,
                        onVolumeChange = { onVolumeChange(index, it) },
                        onVolumeChangeFinished = { onVolumeChangeFinished(index) },
                        onPanChange = { onPanChange(index, it) },
                        onPanChangeFinished = { onPanChangeFinished(index) },
                        onToggleMute = { onToggleMute(index) },
                        onToggleSolo = { onToggleSolo(index) },
                        onOpenEq = { eqIndex = index },
                        onOpenComp = { compIndex = index },
                        onOpenSend = { sendIndex = index },
                        onOpenPreset = { presetIndex = index },
                    )
                }
            }
            if (simpleMode) {
                Hairline()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LedDot(color = StudioTextMuted, size = 4.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "SIMPLE SHOWS VOLUME, MUTE AND SOLO · SWITCH TO PRO FOR PAN, EQ, SENDS AND LIMITER",
                        style = StudioSectionLabel.copy(fontSize = 8.5.sp, letterSpacing = 0.9.sp),
                        color = StudioTextSecondary,
                    )
                }
            }
        }
    }

    val editingIndex = eqIndex
    val editingTrack = editingIndex?.let { tracks.getOrNull(it) }
    if (editingIndex != null && editingTrack != null) {
        EqDialog(
            index = editingIndex,
            track = editingTrack,
            onChange = { low, mid, high -> onEqChange(editingIndex, low, mid, high) },
            onFinished = { onEqFinished(editingIndex) },
            onReset = {
                onEqChange(editingIndex, 0f, 0f, 0f)
                onEqFinished(editingIndex)
            },
            onDismiss = { eqIndex = null },
        )
    }
    val sendingIndex = sendIndex
    val sendingTrack = sendingIndex?.let { tracks.getOrNull(it) }
    if (sendingIndex != null && sendingTrack != null) {
        SendDialog(
            index = sendingIndex,
            track = sendingTrack,
            onReverbChange = { value -> onReverbSendChange(sendingIndex, value) },
            onDelayChange = { value -> onDelaySendChange(sendingIndex, value) },
            onDismiss = { sendIndex = null },
        )
    }
    val compingIndex = compIndex
    val compingTrack = compingIndex?.let { tracks.getOrNull(it) }
    if (compingIndex != null && compingTrack != null) {
        CompDialog(
            index = compingIndex,
            track = compingTrack,
            onEnabledChange = { enabled -> onCompEnabledChange(compingIndex, enabled) },
            onThresholdChange = { value -> onCompThresholdChange(compingIndex, value) },
            onRatioChange = { value -> onCompRatioChange(compingIndex, value) },
            onAttackChange = { value -> onCompAttackChange(compingIndex, value) },
            onReleaseChange = { value -> onCompReleaseChange(compingIndex, value) },
            onKneeChange = { value -> onCompKneeChange(compingIndex, value) },
            onMakeupChange = { value -> onCompMakeupChange(compingIndex, value) },
            onDeEssChange = { value -> onDeEssChange(compingIndex, value) },
            onGateEnabledChange = { enabled -> onGateEnabledChange(compingIndex, enabled) },
            onGateThresholdChange = { value -> onGateThresholdChange(compingIndex, value) },
            onGateRangeChange = { value -> onGateRangeChange(compingIndex, value) },
            onGateAttackChange = { value -> onGateAttackChange(compingIndex, value) },
            onGateHoldChange = { value -> onGateHoldChange(compingIndex, value) },
            onGateReleaseChange = { value -> onGateReleaseChange(compingIndex, value) },
            onDismiss = { compIndex = null },
        )
    }
    val busEqAt = busEqIndex
    val busEqBus = busEqAt?.let { buses.getOrNull(it) }
    if (busEqAt != null && busEqBus != null) {
        val synthetic = Track(
            id = busEqBus.id,
            name = busEqBus.name,
            colorIndex = (3 + busEqAt) % TrackColors.size,
            eqLowDb = busEqBus.eqLowDb,
            eqMidDb = busEqBus.eqMidDb,
            eqHighDb = busEqBus.eqHighDb,
        )
        EqDialog(
            index = busEqAt,
            track = synthetic,
            numberLabel = "BUS",
            onChange = { low, mid, high -> onBusEqChange(busEqAt, low, mid, high) },
            onFinished = {},
            onReset = { onBusEqChange(busEqAt, 0f, 0f, 0f) },
            onDismiss = { busEqIndex = null },
        )
    }
    val busFxAt = busFxIndex
    val busFxBus = busFxAt?.let { buses.getOrNull(it) }
    if (busFxAt != null && busFxBus != null) {
        BusFxDialog(
            index = busFxAt,
            bus = busFxBus,
            locked = locked,
            onChange = { updated -> onBusFxChange(busFxAt, updated) },
            onOpenAutomation = {
                busFxIndex = null
                busAutoIndex = busFxAt
            },
            onDismiss = { busFxIndex = null },
        )
    }
    val busAutoAt = busAutoIndex
    val busAutoBus = busAutoAt?.let { buses.getOrNull(it) }
    if (busAutoAt != null && busAutoBus != null) {
        AutomationDialog(
            name = busAutoBus.name.ifBlank { "Bus " + (busAutoAt + 1) },
            color = trackColor((3 + busAutoAt) % TrackColors.size),
            lanes = listOf(AutoLane.Volume, AutoLane.Pan, AutoLane.Reverb, AutoLane.Delay),
            pointsFor = { lane ->
                when (lane) {
                    AutoLane.Volume -> busAutoBus.automation
                    AutoLane.Pan -> busAutoBus.panAutomation
                    AutoLane.Reverb -> busAutoBus.reverbAutomation
                    AutoLane.Delay -> busAutoBus.delayAutomation
                }
            },
            emptyValueFor = { lane ->
                when (lane) {
                    AutoLane.Volume -> busAutoBus.volume.coerceIn(0f, 1f)
                    AutoLane.Pan -> busAutoBus.pan.coerceIn(-1f, 1f)
                    AutoLane.Reverb -> busAutoBus.reverbSend.coerceIn(0f, 1f)
                    AutoLane.Delay -> busAutoBus.delaySend.coerceIn(0f, 1f)
                }
            },
            volumeHint = "Rides the bus fader after EQ, compressor and pan, including its sends. Holds the first and last point; empty lane = the bus fader.",
            durationMs = maxOf(
                projectDurationMs,
                listOf(
                    busAutoBus.automation,
                    busAutoBus.panAutomation,
                    busAutoBus.reverbAutomation,
                    busAutoBus.delayAutomation,
                ).maxOfOrNull { lane -> lane.maxOfOrNull { it.timeMs } ?: 0L } ?: 0L,
                4000L,
            ),
            playheadMs = playheadMs,
            locked = locked,
            onChange = { lane, points -> onBusAutomationChange(busAutoAt, lane, points) },
            onDismiss = { busAutoIndex = null },
        )
    }
    val busOptionsAt = busOptionsIndex
    val busOptionsBus = busOptionsAt?.let { buses.getOrNull(it) }
    if (busOptionsAt != null && busOptionsBus != null) {
        BusOptionsDialog(
            index = busOptionsAt,
            bus = busOptionsBus,
            routedNames = buildList {
                if (beat.enabled && beat.busId == busOptionsBus.id) add("Beat")
                tracks.forEachIndexed { i, t ->
                    if (t.busId == busOptionsBus.id) add(t.name.ifBlank { "Track " + (i + 1) })
                }
            },
            locked = locked,
            onRename = { name -> onBusRename(busOptionsAt, name) },
            onDelete = {
                onBusDelete(busOptionsAt)
                busOptionsIndex = null
            },
            onDismiss = { busOptionsIndex = null },
        )
    }
    if (analyzerOpen) {
        AnalyzerDialog(onDismiss = { analyzerOpen = false })
    }
    if (masterEqOpen) {
        EqDialog(
            index = 0,
            track = Track(
                id = "master-bus",
                name = "Master",
                colorIndex = 0,
                eqLowDb = masterEqLowDb,
                eqMidDb = masterEqMidDb,
                eqHighDb = masterEqHighDb,
            ),
            numberLabel = "MASTER",
            onChange = { low, mid, high -> onMasterEqChange(low, mid, high) },
            onFinished = {},
            onReset = { onMasterEqChange(0f, 0f, 0f) },
            onDismiss = { masterEqOpen = false },
        )
    }
    if (beatRouteOpen) {
        BeatRouteDialog(
            beatBusId = beatBusId,
            buses = buses,
            locked = locked,
            onAssign = { busId ->
                onAssignBeatBus(busId)
                beatRouteOpen = false
            },
            onDismiss = { beatRouteOpen = false },
        )
    }
    val presettingIndex = presetIndex
    val presettingTrack = presettingIndex?.let { tracks.getOrNull(it) }
    if (presettingIndex != null && presettingTrack != null) {
        PresetDialog(
            index = presettingIndex,
            track = presettingTrack,
            userPresets = userPresets,
            onApply = { preset ->
                onPresetApply(presettingIndex, preset)
                presetIndex = null
            },
            onSaveUserPreset = { name -> onSaveUserPreset(presettingIndex, name) },
            onDeleteUserPreset = onDeleteUserPreset,
            onDismiss = { presetIndex = null },
        )
    }
}

private val StripShape = RoundedCornerShape(5.dp)

@Composable
private fun AddBusTile(onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(88.dp)
            .fillMaxHeight()
            .clip(StripShape)
            .background(StudioSurface)
            .border(1.dp, StudioHairline, StripShape)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        BarButton(
            text = "+ BUS",
            onClick = onClick,
            accent = false,
            height = 32.dp,
            modifier = Modifier.fillMaxWidth(),
            contentDescription = "Add a bus, up to " + MAX_BUSES,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Group tracks\ninto a submix",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp, lineHeight = 13.sp),
            color = StudioTextMuted,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 3,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "up to " + MAX_BUSES,
            style = StudioReadoutSmall.copy(fontSize = 8.sp),
            color = StudioTextMuted,
            maxLines = 1,
        )
    }
}

@Composable
private fun BusStrip(
    index: Int,
    bus: Bus,
    routedCount: Int,
    peak: Float,
    simpleMode: Boolean,
    onVolumeChange: (Float) -> Unit,
    onPanChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onToggleSolo: () -> Unit,
    onOpenEq: () -> Unit,
    onOpenFx: () -> Unit,
    onOpenOptions: () -> Unit,
) {
    val color = trackColor((3 + index) % TrackColors.size)
    val eqActive = abs(bus.eqLowDb) >= 0.05f || abs(bus.eqMidDb) >= 0.05f ||
        abs(bus.eqHighDb) >= 0.05f
    val name = bus.name.ifBlank { "Bus " + (index + 1) }
    Column(
        modifier = Modifier
            .width(88.dp)
            .fillMaxHeight()
            .clip(StripShape)
            .background(StudioPanel)
            .border(1.dp, StudioBorder, StripShape)
            .padding(horizontal = 5.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(color.copy(alpha = if (bus.muted) 0.35f else 1f)),
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(3.dp))
                .clickable(onClick = onOpenOptions)
                .semantics {
                    role = Role.Button
                    contentDescription = "Bus options for $name"
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "B" + (index + 1),
                style = StudioReadoutSmall.copy(fontSize = 9.sp),
                color = StudioTextMuted,
                maxLines = 1,
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = name,
                style = MaterialTheme.typography.labelMedium,
                color = if (bus.muted) StudioTextSecondary else StudioTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = routedCount.toString() + if (routedCount == 1) " TRK" else " TRKS",
            style = StudioReadoutSmall.copy(fontSize = 8.sp),
            color = StudioTextMuted,
            maxLines = 1,
        )
        if (!simpleMode) {
            Spacer(Modifier.height(4.dp))
            LabeledKnob(
                label = "Pan",
                valueText = panText(bus.pan),
                value = ((bus.pan.coerceIn(-1f, 1f) + 1f) / 2f),
                onChange = { onPanChange(it * 2f - 1f) },
                contentDescription = "Pan " + panText(bus.pan) + " for bus " + name,
                color = color,
                bipolar = true,
                size = 42.dp,
                onFinished = {},
            )
            Spacer(Modifier.height(4.dp))
            val fxActive = bus.compEnabled || bus.reverbSend > 0.005f || bus.delaySend > 0.005f
            BarButton(
                text = "FX",
                onClick = onOpenFx,
                active = fxActive,
                accent = fxActive,
                height = 24.dp,
                modifier = Modifier.fillMaxWidth(),
                contentDescription = "Bus FX for " + name + if (fxActive) ", active" else "",
            )
        } else {
            Spacer(Modifier.height(70.dp))
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
        ) {
            StudioFader(
                value = bus.volume,
                color = color,
                onChange = onVolumeChange,
                onFinished = {},
                contentDescription = "Volume " + (bus.volume * 100f).roundToInt() +
                    " percent for bus " + name,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
            Spacer(Modifier.width(4.dp))
            VerticalMeter(
                peak = peak,
                modifier = Modifier
                    .width(8.dp)
                    .fillMaxHeight(),
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = (bus.volume * 100f).roundToInt().toString() + "%",
            style = StudioReadoutSmall.copy(fontSize = 10.sp),
            color = StudioTextPrimary,
            maxLines = 1,
        )
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            TrackToggle(
                label = "M",
                active = bus.muted,
                activeColor = color,
                onClick = onToggleMute,
                height = 32.dp,
                modifier = Modifier.weight(1f),
            )
            TrackToggle(
                label = "S",
                active = bus.solo,
                activeColor = color,
                onClick = onToggleSolo,
                height = 32.dp,
                modifier = Modifier.weight(1f),
            )
        }
        if (!simpleMode) {
            Spacer(Modifier.height(4.dp))
            BarButton(
                text = "EQ",
                onClick = onOpenEq,
                active = eqActive,
                height = 28.dp,
                modifier = Modifier.fillMaxWidth(),
                contentDescription = "Equalizer for bus $name" + if (eqActive) ", active" else "",
            )
        }
        Spacer(Modifier.height(4.dp))
        BarButton(
            text = "OPTIONS",
            onClick = onOpenOptions,
            accent = false,
            height = 28.dp,
            modifier = Modifier.fillMaxWidth(),
            contentDescription = "Rename or delete bus $name",
        )
    }
}

@Composable
private fun MasterStrip(
    volume: Float,
    eqActive: Boolean,
    onOpenEq: () -> Unit,
    autoActive: Boolean,
    onOpenAutomation: () -> Unit,
    onOpenMastering: () -> Unit,
    peak: Float,
    limiterEnabled: Boolean,
    limiterCeilingDb: Float,
    limiterReleaseMs: Float,
    limiterTruePeak: Boolean,
    limiterLookaheadMs: Float,
    grDb: Float,
    onChange: (Float) -> Unit,
    onFinished: () -> Unit,
    onOpenLimiter: () -> Unit,
    onOpenAnalyzer: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(88.dp)
            .fillMaxHeight()
            .clip(StripShape)
            .background(StudioPanel)
            .border(1.dp, StudioBorder, StripShape)
            .padding(horizontal = 5.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(StudioTextPrimary),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "MASTER",
            style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.2.sp),
            color = StudioTextPrimary,
            maxLines = 1,
        )
        Box(
            modifier = Modifier.height(64.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "STEREO",
                    style = StudioSectionLabel.copy(fontSize = 8.5.sp, letterSpacing = 1.sp),
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "BUS",
                    style = StudioReadoutSmall.copy(fontSize = 9.sp),
                    color = StudioTextMuted,
                )
            }
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
        ) {
            StudioFader(
                value = volume,
                color = StudioTextPrimary,
                onChange = onChange,
                onFinished = onFinished,
                contentDescription = "Master volume ${(volume * 100f).roundToInt()} percent",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
            Spacer(Modifier.width(4.dp))
            VerticalMeter(
                peak = peak,
                modifier = Modifier
                    .width(8.dp)
                    .fillMaxHeight(),
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "${(volume * 100f).roundToInt()}%",
            style = StudioReadoutSmall.copy(fontSize = 10.sp),
            color = StudioTextPrimary,
            maxLines = 1,
        )
        Spacer(Modifier.height(4.dp))
        BarButton(
            text = "MASTER",
            onClick = onOpenMastering,
            active = false,
            height = 32.dp,
            modifier = Modifier.fillMaxWidth(),
            contentDescription = "Open mastering and loudness",
        )
        Spacer(Modifier.height(4.dp))
        BarButton(
            text = "EQ",
            onClick = onOpenEq,
            active = eqActive,
            height = 26.dp,
            modifier = Modifier.fillMaxWidth(),
            contentDescription = "Master 3-band EQ" + if (eqActive) ", active" else ", flat",
        )
        Spacer(Modifier.height(3.dp))
        BarButton(
            text = "LIMIT",
            onClick = onOpenLimiter,
            active = limiterEnabled,
            height = 26.dp,
            modifier = Modifier.fillMaxWidth(),
            contentDescription = if (limiterEnabled) {
                "Master limiter on at " + String.format(Locale.US, "%.1f dB", limiterCeilingDb) +
                    ", release " + limiterReleaseMs.roundToInt() +
                    " ms, " + String.format(Locale.US, "%.1f", limiterLookaheadMs) +
                    " ms lookahead, true peak " + (if (limiterTruePeak) "on" else "off") +
                    ". Open limiter settings"
            } else {
                "Master limiter off. Open limiter settings"
            },
        )
        Spacer(Modifier.height(3.dp))
        BarButton(
            text = "AUTO",
            onClick = onOpenAutomation,
            active = autoActive,
            accent = autoActive,
            height = 26.dp,
            modifier = Modifier.fillMaxWidth(),
            contentDescription = if (autoActive) {
                "Master automation on. Open master automation editor"
            } else {
                "Open master automation editor"
            },
        )
        Spacer(Modifier.height(3.dp))
        BarButton(
            text = "METER",
            onClick = onOpenAnalyzer,
            active = false,
            height = 24.dp,
            modifier = Modifier.fillMaxWidth(),
            contentDescription = "Open master spectrum and stereo correlation analyzer",
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = if (grDb > 0.05f) String.format(Locale.US, "-%.1f dB", grDb) else "GR 0.0",
            style = StudioReadoutSmall.copy(fontSize = 8.5.sp),
            color = if (grDb > 0.05f) StudioTextPrimary else StudioTextMuted,
            maxLines = 1,
        )
    }
}

@Composable
private fun BeatStrip(
    beat: BeatPattern,
    buses: List<Bus>,
    beatBusId: String?,
    peak: Float,
    simpleMode: Boolean,
    locked: Boolean,
    onOpenRoute: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onPanChange: (Float) -> Unit,
    onEqChange: (Float, Float, Float) -> Unit,
    onSendsChange: (Float, Float) -> Unit,
) {
    var eqOpen by remember { mutableStateOf(false) }
    var sendOpen by remember { mutableStateOf(false) }
    val color = Accent
    val eqActive = abs(beat.eqLowDb) >= 0.05f || abs(beat.eqMidDb) >= 0.05f ||
        abs(beat.eqHighDb) >= 0.05f
    val sendsActive = beat.reverbSend >= 0.01f || beat.delaySend >= 0.01f
    val stripTrack = Track(
        id = "beat-bus",
        name = "Beat",
        colorIndex = 0,
        eqLowDb = beat.eqLowDb,
        eqMidDb = beat.eqMidDb,
        eqHighDb = beat.eqHighDb,
        reverbSend = beat.reverbSend,
        delaySend = beat.delaySend,
    )
    val gain = beat.gain.coerceIn(0f, 1.2f)
    Column(
        modifier = Modifier
            .width(88.dp)
            .fillMaxHeight()
            .clip(StripShape)
            .background(StudioPanel)
            .border(1.dp, StudioBorder, StripShape)
            .padding(horizontal = 5.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(color),
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "BEAT",
            style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.sp),
            color = StudioTextPrimary,
            maxLines = 1,
        )
        val routedBus = buses.firstOrNull { it.id == beatBusId }
        val routeLabel = routedBus?.name?.uppercase()?.take(9) ?: "MASTER"
        Spacer(Modifier.height(4.dp))
        BarButton(
            text = routeLabel,
            onClick = onOpenRoute,
            enabled = !locked,
            active = routedBus != null,
            height = 26.dp,
            modifier = Modifier.fillMaxWidth(),
            contentDescription = "Beat output routing: " + (routedBus?.name ?: "Master") +
                ". Tap to change",
        )
        if (!simpleMode) {
            Spacer(Modifier.height(4.dp))
            LabeledKnob(
                label = "Pan",
                valueText = panText(beat.pan),
                value = ((beat.pan.coerceIn(-1f, 1f) + 1f) / 2f),
                onChange = { onPanChange(it * 2f - 1f) },
                contentDescription = "Pan " + panText(beat.pan) + " for beat bus",
                color = color,
                bipolar = true,
                size = 42.dp,
                onFinished = {},
            )
        } else {
            Spacer(Modifier.height(64.dp))
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
        ) {
            StudioFader(
                value = gain / 1.2f,
                color = color,
                onChange = { onVolumeChange(it * 1.2f) },
                onFinished = {},
                contentDescription = "Volume " + (gain * 100f).roundToInt() + " percent for beat bus",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
            Spacer(Modifier.width(4.dp))
            VerticalMeter(
                peak = peak,
                modifier = Modifier
                    .width(8.dp)
                    .fillMaxHeight(),
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = (gain * 100f).roundToInt().toString() + "%",
            style = StudioReadoutSmall.copy(fontSize = 10.sp),
            color = StudioTextPrimary,
            maxLines = 1,
        )
        if (!simpleMode) {
            Spacer(Modifier.height(4.dp))
            BarButton(
                text = "EQ",
                onClick = { eqOpen = true },
                active = eqActive,
                height = 28.dp,
                modifier = Modifier.fillMaxWidth(),
                contentDescription = "Equalizer for beat bus" + if (eqActive) ", active" else "",
            )
            Spacer(Modifier.height(4.dp))
            BarButton(
                text = "SEND",
                onClick = { sendOpen = true },
                active = sendsActive,
                height = 28.dp,
                modifier = Modifier.fillMaxWidth(),
                contentDescription = "Reverb and delay sends for beat bus" +
                    if (sendsActive) ", active" else "",
            )
        }
    }
    if (eqOpen) {
        EqDialog(
            index = 0,
            track = stripTrack,
            numberLabel = "BEAT",
            onChange = onEqChange,
            onFinished = {},
            onReset = { onEqChange(0f, 0f, 0f) },
            onDismiss = { eqOpen = false },
        )
    }
    if (sendOpen) {
        SendDialog(
            index = 0,
            track = stripTrack,
            numberLabel = "BEAT",
            onReverbChange = { value -> onSendsChange(value, beat.delaySend) },
            onDelayChange = { value -> onSendsChange(beat.reverbSend, value) },
            onDismiss = { sendOpen = false },
        )
    }
}

@Composable
private fun ChannelStrip(
    index: Int,
    track: Track,
    peak: Float,
    simpleMode: Boolean,
    onVolumeChange: (Float) -> Unit,
    onVolumeChangeFinished: () -> Unit,
    onPanChange: (Float) -> Unit,
    onPanChangeFinished: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleSolo: () -> Unit,
    onOpenEq: () -> Unit,
    onOpenComp: () -> Unit,
    onOpenSend: () -> Unit,
    onOpenPreset: () -> Unit,
) {
    val color = trackColor(track.colorIndex)
    val deEssActive = track.deEssAmount >= 0.01f
    val eqActive = abs(track.eqLowDb) >= 0.05f || abs(track.eqMidDb) >= 0.05f ||
        abs(track.eqHighDb) >= 0.05f
    val sendsActive = track.reverbSend >= 0.01f || track.delaySend >= 0.01f
    val name = track.name.ifBlank { "Track ${index + 1}" }
    Column(
        modifier = Modifier
            .width(88.dp)
            .fillMaxHeight()
            .clip(StripShape)
            .background(StudioPanel)
            .border(1.dp, StudioBorder, StripShape)
            .padding(horizontal = 5.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(color.copy(alpha = if (track.muted) 0.35f else 1f)),
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = (index + 1).toString().padStart(2, '0'),
                style = StudioReadoutSmall.copy(fontSize = 9.sp),
                color = StudioTextMuted,
                maxLines = 1,
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = name,
                style = MaterialTheme.typography.labelMedium,
                color = if (track.muted) StudioTextSecondary else StudioTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!simpleMode) {
            Spacer(Modifier.height(4.dp))
            LabeledKnob(
                label = "Pan",
                valueText = panText(track.pan),
                value = ((track.pan.coerceIn(-1f, 1f) + 1f) / 2f),
                onChange = { onPanChange(it * 2f - 1f) },
                contentDescription = "Pan ${panText(track.pan)} for $name",
                color = color,
                bipolar = true,
                size = 42.dp,
                onFinished = onPanChangeFinished,
            )
        } else {
            Spacer(Modifier.height(64.dp))
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
        ) {
            StudioFader(
                value = track.volume,
                color = color,
                onChange = onVolumeChange,
                onFinished = onVolumeChangeFinished,
                contentDescription = "Volume ${(track.volume * 100f).roundToInt()} percent for $name",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
            Spacer(Modifier.width(4.dp))
            VerticalMeter(
                peak = peak,
                modifier = Modifier
                    .width(8.dp)
                    .fillMaxHeight(),
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "${(track.volume * 100f).roundToInt()}%",
            style = StudioReadoutSmall.copy(fontSize = 10.sp),
            color = StudioTextPrimary,
            maxLines = 1,
        )
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            TrackToggle(
                label = "M",
                active = track.muted,
                activeColor = color,
                onClick = onToggleMute,
                height = 32.dp,
                modifier = Modifier.weight(1f),
            )
            TrackToggle(
                label = "S",
                active = track.solo,
                activeColor = color,
                onClick = onToggleSolo,
                height = 32.dp,
                modifier = Modifier.weight(1f),
            )
        }
        if (!simpleMode) {
            Spacer(Modifier.height(4.dp))
            BarButton(
                text = "EQ",
                onClick = onOpenEq,
                active = eqActive,
                height = 28.dp,
                modifier = Modifier.fillMaxWidth(),
                contentDescription = "Equalizer for $name" + if (eqActive) ", active" else "",
            )
            Spacer(Modifier.height(4.dp))
            BarButton(
                text = "COMP",
                onClick = onOpenComp,
                active = track.compEnabled || deEssActive,
                height = 28.dp,
                modifier = Modifier.fillMaxWidth(),
                contentDescription = "Compressor and de-esser for $name" +
                    if (track.compEnabled || deEssActive) ", active" else ", off",
            )
            Spacer(Modifier.height(4.dp))
            BarButton(
                text = "SEND",
                onClick = onOpenSend,
                active = sendsActive,
                height = 28.dp,
                modifier = Modifier.fillMaxWidth(),
                contentDescription = "Reverb and delay sends for $name" + if (sendsActive) ", active" else "",
            )
            Spacer(Modifier.height(4.dp))
            BarButton(
                text = "PRESET",
                onClick = onOpenPreset,
                active = eqActive || track.compEnabled || sendsActive || deEssActive,
                height = 28.dp,
                modifier = Modifier.fillMaxWidth(),
                contentDescription = "Channel presets for $name",
            )
        }
    }
}

@Composable
private fun SendDialog(
    index: Int,
    track: Track,
    numberLabel: String = (index + 1).toString().padStart(2, '0'),
    onReverbChange: (Float) -> Unit,
    onDelayChange: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val color = trackColor(track.colorIndex)
    val name = track.name.ifBlank { "Track ${index + 1}" }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanelRaised,
        titleContentColor = StudioTextPrimary,
        textContentColor = StudioTextPrimary,
        title = {
            Column {
                Text(
                    text = "SENDS",
                    style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.3.sp),
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "$numberLabel · $name",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Post-fader sends into the shared master effects. The dry signal stays at full level.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(12.dp))
                SendSlider(
                    label = "Reverb · room",
                    value = track.reverbSend,
                    color = color,
                    onChange = onReverbChange,
                    desc = "Reverb send ${(track.reverbSend * 100f).roundToInt()} percent",
                )
                Spacer(Modifier.height(8.dp))
                SendSlider(
                    label = "Delay · 350 ms ping-pong",
                    value = track.delaySend,
                    color = color,
                    onChange = onDelayChange,
                    desc = "Delay send ${(track.delaySend * 100f).roundToInt()} percent",
                )
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = {
                    onReverbChange(0f)
                    onDelayChange(0f)
                }) {
                    Text(
                        text = "CLEAR",
                        style = StudioSectionLabel.copy(fontSize = 10.sp, letterSpacing = 1.1.sp),
                        color = StudioTextSecondary,
                    )
                }
                TextButton(onClick = onDismiss) {
                    Text(
                        text = "DONE",
                        style = StudioSectionLabel.copy(fontSize = 10.sp, letterSpacing = 1.1.sp),
                        color = Accent,
                    )
                }
            }
        },
    )
}

@Composable
private fun CompDialog(
    index: Int,
    track: Track,
    numberLabel: String = (index + 1).toString().padStart(2, '0'),
    onEnabledChange: (Boolean) -> Unit,
    onThresholdChange: (Float) -> Unit,
    onRatioChange: (Float) -> Unit,
    onAttackChange: (Float) -> Unit,
    onReleaseChange: (Float) -> Unit,
    onKneeChange: (Float) -> Unit,
    onMakeupChange: (Float) -> Unit,
    onDeEssChange: (Float) -> Unit,
    onGateEnabledChange: (Boolean) -> Unit,
    onGateThresholdChange: (Float) -> Unit,
    onGateRangeChange: (Float) -> Unit,
    onGateAttackChange: (Float) -> Unit,
    onGateHoldChange: (Float) -> Unit,
    onGateReleaseChange: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val color = trackColor(track.colorIndex)
    val name = track.name.ifBlank { "Track ${index + 1}" }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanelRaised,
        titleContentColor = StudioTextPrimary,
        textContentColor = StudioTextPrimary,
        title = {
            Column {
                Text(
                    text = "INSERT",
                    style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.3.sp),
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "$numberLabel · $name",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Noise gate",
                            style = MaterialTheme.typography.bodyLarge,
                            color = StudioTextPrimary,
                        )
                        Text(
                            text = "Silences room noise and bleed between phrases.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextSecondary,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = track.gateEnabled,
                        onCheckedChange = onGateEnabledChange,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = StudioSurface,
                            checkedTrackColor = color,
                            uncheckedThumbColor = StudioTextSecondary,
                            uncheckedTrackColor = StudioBorder,
                            uncheckedBorderColor = StudioBorder,
                        ),
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = if (track.gateEnabled) {
                        "Closes the channel when the signal falls below Threshold and reopens after it rises again. Attack sets how fast it opens, Hold keeps it open briefly after the signal drops, and Release sets how fast it closes. Range sets how far it drops while closed (0 dB = no drop, -80 dB = silence). Opens before the de-esser and compressor."
                    } else {
                        "Switch on to remove noise between phrases. Threshold and range are remembered while off."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(10.dp))
                CompSlider(
                    label = "Gate threshold",
                    valueText = track.gateThresholdDb.roundToInt().toString() + " dB",
                    value = track.gateThresholdDb.coerceIn(-80f, 0f),
                    range = -80f..0f,
                    steps = 79,
                    color = color,
                    enabled = track.gateEnabled,
                    desc = "Gate threshold " + track.gateThresholdDb.roundToInt() + " decibels",
                    onChange = onGateThresholdChange,
                )
                Spacer(Modifier.height(8.dp))
                CompSlider(
                    label = "Gate range",
                    valueText = track.gateRangeDb.roundToInt().toString() + " dB",
                    value = track.gateRangeDb.coerceIn(-80f, 0f),
                    range = -80f..0f,
                    steps = 79,
                    color = color,
                    enabled = track.gateEnabled,
                    desc = "Gate range " + track.gateRangeDb.roundToInt() + " decibels",
                    onChange = onGateRangeChange,
                )
                Spacer(Modifier.height(8.dp))
                CompSlider(
                    label = "Gate attack",
                    valueText = String.format(Locale.US, "%.1f ms", track.gateAttackMs),
                    value = track.gateAttackMs.coerceIn(0.5f, 50f),
                    range = 0.5f..50f,
                    steps = 98,
                    color = color,
                    enabled = track.gateEnabled,
                    desc = "Gate attack " + String.format(Locale.US, "%.1f", track.gateAttackMs) + " milliseconds",
                    onChange = onGateAttackChange,
                )
                Spacer(Modifier.height(8.dp))
                CompSlider(
                    label = "Gate hold",
                    valueText = track.gateHoldMs.roundToInt().toString() + " ms",
                    value = track.gateHoldMs.coerceIn(0f, 500f),
                    range = 0f..500f,
                    steps = 99,
                    color = color,
                    enabled = track.gateEnabled,
                    desc = "Gate hold " + track.gateHoldMs.roundToInt() + " milliseconds",
                    onChange = onGateHoldChange,
                )
                Spacer(Modifier.height(8.dp))
                CompSlider(
                    label = "Gate release",
                    valueText = track.gateReleaseMs.roundToInt().toString() + " ms",
                    value = track.gateReleaseMs.coerceIn(20f, 1000f),
                    range = 20f..1000f,
                    steps = 97,
                    color = color,
                    enabled = track.gateEnabled,
                    desc = "Gate release " + track.gateReleaseMs.roundToInt() + " milliseconds",
                    onChange = onGateReleaseChange,
                )
                Spacer(Modifier.height(12.dp))
                Hairline()
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Compressor",

                            style = MaterialTheme.typography.bodyLarge,
                            color = StudioTextPrimary,
                        )
                        Text(
                            text = "Evens out loud parts before the fader.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextSecondary,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = track.compEnabled,
                        onCheckedChange = onEnabledChange,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = StudioSurface,
                            checkedTrackColor = color,
                            uncheckedThumbColor = StudioTextSecondary,
                            uncheckedTrackColor = StudioBorder,
                            uncheckedBorderColor = StudioBorder,
                        ),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = if (track.compEnabled) {
                        "Threshold sets where compression starts and ratio how far loud peaks turn down. Attack and release set how fast it clamps and lets go, knee softens the onset, makeup restores level after compression."
                    } else {
                        "Switch on to shape the level. Threshold and ratio are remembered while off."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(12.dp))
                CompSlider(
                    label = "Threshold",
                    valueText = track.compThresholdDb.roundToInt().toString() + " dB",
                    value = track.compThresholdDb.coerceIn(-60f, 0f),
                    range = -60f..0f,
                    steps = 59,
                    color = color,
                    enabled = track.compEnabled,
                    desc = "Compressor threshold ${track.compThresholdDb.roundToInt()} decibels",
                    onChange = onThresholdChange,
                )
                Spacer(Modifier.height(8.dp))
                CompSlider(
                    label = "Ratio",
                    valueText = String.format(Locale.US, "%.1f:1", track.compRatio),
                    value = track.compRatio.coerceIn(1f, 20f),
                    range = 1f..20f,
                    steps = 18,
                    color = color,
                    enabled = track.compEnabled,
                    desc = "Compressor ratio ${String.format(Locale.US, "%.1f", track.compRatio)} to one",
                    onChange = onRatioChange,
                )
                Spacer(Modifier.height(8.dp))
                CompSlider(
                    label = "Attack",
                    valueText = if (track.compAttackMs < 10f) String.format(Locale.US, "%.1f ms", track.compAttackMs) else track.compAttackMs.roundToInt().toString() + " ms",
                    value = track.compAttackMs.coerceIn(COMP_ATTACK_MIN_MS, COMP_ATTACK_MAX_MS),
                    range = COMP_ATTACK_MIN_MS..COMP_ATTACK_MAX_MS,
                    steps = 198,
                    color = color,
                    enabled = track.compEnabled,
                    desc = "Compressor attack ${track.compAttackMs.roundToInt()} milliseconds",
                    onChange = onAttackChange,
                )
                Spacer(Modifier.height(8.dp))
                CompSlider(
                    label = "Release",
                    valueText = track.compReleaseMs.roundToInt().toString() + " ms",
                    value = track.compReleaseMs.coerceIn(COMP_RELEASE_MIN_MS, COMP_RELEASE_MAX_MS),
                    range = COMP_RELEASE_MIN_MS..COMP_RELEASE_MAX_MS,
                    steps = 97,
                    color = color,
                    enabled = track.compEnabled,
                    desc = "Compressor release ${track.compReleaseMs.roundToInt()} milliseconds",
                    onChange = onReleaseChange,
                )
                Spacer(Modifier.height(8.dp))
                CompSlider(
                    label = "Knee",
                    valueText = track.compKneeDb.roundToInt().toString() + " dB",
                    value = track.compKneeDb.coerceIn(0f, COMP_KNEE_MAX_DB),
                    range = 0f..COMP_KNEE_MAX_DB,
                    steps = 23,
                    color = color,
                    enabled = track.compEnabled,
                    desc = "Compressor knee ${track.compKneeDb.roundToInt()} decibels",
                    onChange = onKneeChange,
                )
                Spacer(Modifier.height(8.dp))
                CompSlider(
                    label = "Makeup",
                    valueText = String.format(Locale.US, "%.1f dB", track.compMakeupDb),
                    value = track.compMakeupDb.coerceIn(0f, COMP_MAKEUP_MAX_DB),
                    range = 0f..COMP_MAKEUP_MAX_DB,
                    steps = 47,
                    color = color,
                    enabled = track.compEnabled,
                    desc = "Compressor makeup ${String.format(Locale.US, "%.1f", track.compMakeupDb)} decibels",
                    onChange = onMakeupChange,
                )
                Spacer(Modifier.height(12.dp))
                CompSlider(
                    label = "De-ess",
                    valueText = (track.deEssAmount.coerceIn(0f, 1f) * 100f).roundToInt().toString() + "%",
                    value = track.deEssAmount.coerceIn(0f, 1f),
                    range = 0f..1f,
                    steps = 19,
                    color = color,
                    enabled = true,
                    desc = "De-esser level percent",
                    onChange = onDeEssChange,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (track.deEssAmount >= 0.01f) {
                        "De-esser tames harsh S and SH sounds above 4 kHz before compression."
                    } else {
                        "De-esser is off. Raise it if vocal S sounds are piercing."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = {
                    onThresholdChange(-18f)
                    onRatioChange(4f)
                    onAttackChange(COMP_ATTACK_DEFAULT_MS)
                    onReleaseChange(COMP_RELEASE_DEFAULT_MS)
                    onKneeChange(COMP_KNEE_DEFAULT_DB)
                    onMakeupChange(COMP_MAKEUP_DEFAULT_DB)
                    onDeEssChange(0f)
                }) {
                    Text(
                        text = "RESET",
                        style = StudioSectionLabel.copy(fontSize = 10.sp, letterSpacing = 1.1.sp),
                        color = StudioTextSecondary,
                    )
                }
                TextButton(onClick = onDismiss) {
                    Text(
                        text = "DONE",
                        style = StudioSectionLabel.copy(fontSize = 10.sp, letterSpacing = 1.1.sp),
                        color = Accent,
                    )
                }
            }
        },
    )
}

@Composable
internal fun CompSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    color: Color,
    enabled: Boolean,
    desc: String,
    onChange: (Float) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) StudioTextPrimary else StudioTextSecondary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valueText,
                style = StudioReadoutSmall,
                color = if (enabled) StudioTextPrimary else StudioTextSecondary,
            )
        }
        Slider(
            value = value,
            onValueChange = { onChange(it.coerceIn(range.start, range.endInclusive)) },
            valueRange = range,
            steps = steps,
            enabled = enabled,
            colors = SliderDefaults.colors(
                thumbColor = color,
                activeTrackColor = color,
                inactiveTrackColor = StudioBorder,
                disabledThumbColor = StudioTextMuted,
                disabledActiveTrackColor = StudioBorder,
                disabledInactiveTrackColor = StudioHairline,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { this.contentDescription = desc },
        )
    }
}

@Composable
private fun SendSlider(
    label: String,
    value: Float,
    color: Color,
    onChange: (Float) -> Unit,
    desc: String,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = StudioTextPrimary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${(value.coerceIn(0f, 1f) * 100f).roundToInt()}%",
                style = StudioReadoutSmall,
                color = StudioTextPrimary,
            )
        }
        Slider(
            value = value.coerceIn(0f, 1f),
            onValueChange = { onChange(it.coerceIn(0f, 1f)) },
            valueRange = 0f..1f,
            colors = SliderDefaults.colors(
                thumbColor = color,
                activeTrackColor = color,
                inactiveTrackColor = StudioBorder,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { this.contentDescription = desc },
        )
    }
}

private fun panText(pan: Float): String {
    val p = pan.coerceIn(-1f, 1f)
    val amount = (abs(p) * 100f).roundToInt()
    return when {
        amount < 5 -> "C"
        p < 0f -> "L$amount"
        else -> "R$amount"
    }
}

// Per-track Studio EQ: response curve + three band gains. The curve is
// computed from the same RBJ biquad formulas the native engine uses, so the
// picture matches what is heard (and what export renders).
@Composable
private fun EqDialog(
    index: Int,
    track: Track,
    numberLabel: String = (index + 1).toString().padStart(2, '0'),
    onChange: (Float, Float, Float) -> Unit,
    onFinished: () -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val color = trackColor(track.colorIndex)
    val name = track.name.ifBlank { "Track ${index + 1}" }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanelRaised,
        titleContentColor = StudioTextPrimary,
        textContentColor = StudioTextPrimary,
        title = {
            Column {
                Text(
                    text = "EQUALIZER",
                    style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.3.sp),
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${(index + 1).toString().padStart(2, '0')} · $name",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                EqCurve(
                    lowDb = track.eqLowDb,
                    midDb = track.eqMidDb,
                    highDb = track.eqHighDb,
                    color = color,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(96.dp),
                )
                Spacer(Modifier.height(10.dp))
                EqBand(
                    label = "Low · 250 Hz",
                    valueDb = track.eqLowDb,
                    color = color,
                    onChange = { onChange(it, track.eqMidDb, track.eqHighDb) },
                    onFinished = onFinished,
                )
                EqBand(
                    label = "Mid · 1 kHz",
                    valueDb = track.eqMidDb,
                    color = color,
                    onChange = { onChange(track.eqLowDb, it, track.eqHighDb) },
                    onFinished = onFinished,
                )
                EqBand(
                    label = "High · 4 kHz",
                    valueDb = track.eqHighDb,
                    color = color,
                    onChange = { onChange(track.eqLowDb, track.eqMidDb, it) },
                    onFinished = onFinished,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onFinished()
                    onDismiss()
                },
            ) {
                Text("Done", color = Accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onReset) {
                Text("Reset", color = StudioTextSecondary)
            }
        },
    )
}

@Composable
private fun EqBand(
    label: String,
    valueDb: Float,
    color: Color,
    onChange: (Float) -> Unit,
    onFinished: () -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = StudioTextSecondary,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = String.format(Locale.US, "%+.1f dB", valueDb),
                style = StudioReadoutSmall,
                color = StudioTextPrimary,
            )
        }
        Slider(
            value = valueDb,
            onValueChange = onChange,
            onValueChangeFinished = onFinished,
            valueRange = -12f..12f,
            colors = SliderDefaults.colors(
                thumbColor = color,
                activeTrackColor = color,
                inactiveTrackColor = StudioBorder,
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent,
            ),
        )
    }
}

@Composable
private fun EqCurve(
    lowDb: Float,
    midDb: Float,
    highDb: Float,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(StudioPanelSunken)
            .border(1.dp, StudioBorder, RoundedCornerShape(4.dp)),
    ) {
        val pad = 8.dp.toPx()
        val left = pad
        val right = size.width - pad
        val top = pad
        val bottom = size.height - pad
        if (right <= left || bottom <= top) return@Canvas
        val zeroY = (top + bottom) / 2f

        drawLine(
            color = StudioBorder,
            start = Offset(left, zeroY),
            end = Offset(right, zeroY),
            strokeWidth = 1.dp.toPx(),
        )
        for (db in listOf(-12.0, 12.0)) {
            val y = dbToY(db, top, bottom)
            drawLine(
                color = StudioBorder.copy(alpha = 0.5f),
                start = Offset(left, y),
                end = Offset(right, y),
                strokeWidth = 1.dp.toPx(),
            )
        }

        val path = Path()
        val steps = 72
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val freq = 20.0 * (20000.0 / 20.0).pow(t.toDouble())
            val db = eqResponseDb(freq, lowDb, midDb, highDb)
            val x = left + (right - left) * t
            val y = dbToY(db.coerceIn(-15.0, 15.0), top, bottom)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path = path, color = color, style = Stroke(width = 2.dp.toPx()))
    }
}

private fun dbToY(db: Double, top: Float, bottom: Float): Float {
    val mid = (top + bottom) / 2f
    val range = (bottom - top) / 2f
    return mid - (db / 15.0).toFloat() * range
}

private fun eqResponseDb(freq: Double, lowDb: Float, midDb: Float, highDb: Float): Double {
    val sr = 48000.0
    return biquadResponseDb(freq, 0, 250.0, 0.7, lowDb.toDouble(), sr) +
        biquadResponseDb(freq, 1, 1000.0, 0.9, midDb.toDouble(), sr) +
        biquadResponseDb(freq, 2, 4000.0, 0.7, highDb.toDouble(), sr)
}

private fun biquadResponseDb(
    freq: Double,
    kind: Int,
    f0: Double,
    q: Double,
    db: Double,
    sampleRate: Double,
): Double {
    if (abs(db) < 0.05) return 0.0
    val a = 10.0.pow(db / 40.0)
    val w0 = 2.0 * PI * f0 / sampleRate
    val cosw = cos(w0)
    val sinw = sin(w0)
    var b0: Double
    var b1: Double
    var b2: Double
    var a0: Double
    var a1: Double
    var a2: Double
    if (kind == 1) {
        val alpha = sinw / (2.0 * q)
        b0 = 1.0 + alpha * a
        b1 = -2.0 * cosw
        b2 = 1.0 - alpha * a
        a0 = 1.0 + alpha / a
        a1 = -2.0 * cosw
        a2 = 1.0 - alpha / a
    } else {
        val alpha = sinw * 0.70710678118654752
        val shelf = 2.0 * sqrt(a) * alpha
        if (kind == 0) {
            b0 = a * ((a + 1.0) - (a - 1.0) * cosw + shelf)
            b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosw)
            b2 = a * ((a + 1.0) - (a - 1.0) * cosw - shelf)
            a0 = (a + 1.0) + (a - 1.0) * cosw + shelf
            a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosw)
            a2 = (a + 1.0) + (a - 1.0) * cosw - shelf
        } else {
            b0 = a * ((a + 1.0) + (a - 1.0) * cosw + shelf)
            b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosw)
            b2 = a * ((a + 1.0) + (a - 1.0) * cosw - shelf)
            a0 = (a + 1.0) - (a - 1.0) * cosw + shelf
            a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosw)
            a2 = (a + 1.0) - (a - 1.0) * cosw - shelf
        }
    }
    b0 /= a0
    b1 /= a0
    b2 /= a0
    a1 /= a0
    a2 /= a0
    val w = 2.0 * PI * freq / sampleRate
    val c1 = cos(w)
    val s1 = sin(w)
    val c2 = cos(2.0 * w)
    val s2 = sin(2.0 * w)
    val numRe = b0 + b1 * c1 + b2 * c2
    val numIm = -(b1 * s1 + b2 * s2)
    val denRe = 1.0 + a1 * c1 + a2 * c2
    val denIm = -(a1 * s1 + a2 * s2)
    val mag = sqrt(numRe * numRe + numIm * numIm) / sqrt(denRe * denRe + denIm * denIm)
    return 20.0 * log10(mag.coerceAtLeast(1e-9))
}


@Composable
private fun PresetDialog(
    index: Int,
    track: Track,
    userPresets: List<TrackPreset>,
    onApply: (TrackPreset) -> Unit,
    onSaveUserPreset: (String) -> Boolean,
    onDeleteUserPreset: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val name = track.name.ifBlank { "Track ${index + 1}" }
    var draft by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf<String?>(null) }
    val cleaned = cleanPresetName(draft)
    val duplicate = cleaned.isNotEmpty() && userPresets.any { it.name.equals(cleaned, ignoreCase = true) }
    val atLimit = !duplicate && userPresets.size >= MAX_USER_PRESETS
    val canSave = cleaned.isNotEmpty() && !track.frozen && !atLimit
    val previewHint = track.toPreset("").hint
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanelRaised,
        titleContentColor = StudioTextPrimary,
        textContentColor = StudioTextPrimary,
        title = {
            Column {
                Text(
                    text = "CHANNEL PRESET",
                    style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.3.sp),
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${(index + 1).toString().padStart(2, '0')} · $name",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = "Sets EQ, compressor, sends and de-esser in one tap. Undo restores the previous chain.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "MY PRESETS",
                        style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                        color = StudioTextSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${userPresets.size} / $MAX_USER_PRESETS",
                        style = StudioReadoutSmall.copy(fontSize = 8.5.sp),
                        color = StudioTextMuted,
                    )
                }
                if (userPresets.isEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "No saved presets yet. Tune this channel strip, then save it below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextMuted,
                    )
                    Spacer(Modifier.height(4.dp))
                } else {
                    Spacer(Modifier.height(2.dp))
                }
                userPresets.forEach { preset ->
                    if (confirmDelete != null && confirmDelete.equals(preset.name, ignoreCase = true)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "Delete " + preset.name + "?",
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            BarButton(
                                text = "KEEP",
                                onClick = { confirmDelete = null },
                                accent = false,
                                height = 28.dp,
                                modifier = Modifier.width(58.dp),
                                contentDescription = "Keep preset " + preset.name,
                            )
                            BarButton(
                                text = "DELETE",
                                onClick = {
                                    onDeleteUserPreset(preset.name)
                                    confirmDelete = null
                                },
                                danger = true,
                                height = 28.dp,
                                modifier = Modifier.width(70.dp),
                                contentDescription = "Confirm deleting preset " + preset.name,
                            )
                        }
                        Hairline()
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(4.dp))
                                    .clickable { onApply(preset) }
                                    .semantics(mergeDescendants = true) {
                                        role = Role.Button
                                        contentDescription = "Apply " + preset.name + " preset to $name"
                                    }
                                    .padding(vertical = 7.dp, horizontal = 6.dp),
                            ) {
                                Text(
                                    text = preset.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = StudioTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = preset.hint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StudioTextSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BarButton(
                                text = "DEL",
                                onClick = { confirmDelete = preset.name },
                                accent = false,
                                height = 26.dp,
                                modifier = Modifier.width(46.dp),
                                contentDescription = "Delete preset " + preset.name,
                            )
                        }
                        Hairline()
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "SAVE CURRENT STRIP",
                    style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "EQ, compressor, sends and de-esser on this channel right now: " + previewHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextMuted,
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = draft,
                    onValueChange = { if (it.length <= MAX_PRESET_NAME) draft = it },
                    singleLine = true,
                    label = { Text("Preset name") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Accent,
                        unfocusedBorderColor = StudioBorder,
                        focusedTextColor = StudioTextPrimary,
                        unfocusedTextColor = StudioTextPrimary,
                        cursorColor = Accent,
                        focusedLabelColor = Accent,
                        unfocusedLabelColor = StudioTextSecondary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = when {
                            track.frozen -> "Frozen track — unfreeze it in Track options to save its strip."
                            atLimit -> "Limit of $MAX_USER_PRESETS saved presets — delete one first."
                            duplicate -> "Same name replaces your saved preset."
                            else -> "Volume and pan are not saved; everything else on the strip is."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (track.frozen || atLimit) Accent else StudioTextMuted,
                        modifier = Modifier.weight(1f),
                    )
                    BarButton(
                        text = if (duplicate) "OVERWRITE" else "SAVE",
                        onClick = {
                            if (onSaveUserPreset(cleaned)) draft = ""
                        },
                        enabled = canSave,
                        active = true,
                        height = 32.dp,
                        modifier = Modifier.width(if (duplicate) 98.dp else 76.dp),
                        contentDescription = if (duplicate) "Overwrite saved preset" else "Save current strip as a preset",
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "BUILT-IN",
                    style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(2.dp))
                trackPresets().forEach { preset ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(4.dp))
                            .clickable { onApply(preset) }
                            .semantics(mergeDescendants = true) {
                                role = Role.Button
                                contentDescription = "Apply " + preset.name + " preset to $name"
                            }
                            .padding(vertical = 9.dp, horizontal = 6.dp),
                    ) {
                        Text(
                            text = preset.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = StudioTextPrimary,
                        )
                        Text(
                            text = preset.hint,
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextSecondary,
                        )
                    }
                    Hairline()
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "DONE",
                    style = StudioSectionLabel.copy(fontSize = 10.sp, letterSpacing = 1.1.sp),
                    color = Accent,
                )
            }
        },
    )
}
