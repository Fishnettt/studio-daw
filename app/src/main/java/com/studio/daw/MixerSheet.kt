package com.studio.daw

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import com.studio.audio.AudioEngine
import com.studio.data.model.MAX_TRACKS
import com.studio.data.model.Track
import com.studio.design.Accent
import com.studio.design.StudioBorder
import com.studio.design.StudioSurface
import com.studio.design.StudioSurfaceElevated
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

// Mixer bottom sheet: a Master strip followed by one narrow
// strip per track. Each track strip carries volume, pan, mute/solo and an EQ
// button that opens the 3-band Studio EQ with its live response curve. Values
// apply to the engine immediately while dragging and persist on release.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MixerSheet(
    tracks: List<Track>,
    masterVolume: Float,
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
    onDismiss: () -> Unit,
    simpleMode: Boolean = false,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = StudioSurfaceElevated,
        contentColor = StudioTextPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = StudioBorder) },
    ) {
        MixerPanel(
            tracks = tracks,
            masterVolume = masterVolume,
            onMasterVolumeChange = onMasterVolumeChange,
            onMasterVolumeFinished = onMasterVolumeFinished,
            onVolumeChange = onVolumeChange,
            onVolumeChangeFinished = onVolumeChangeFinished,
            onPanChange = onPanChange,
            onPanChangeFinished = onPanChangeFinished,
            onToggleMute = onToggleMute,
            onToggleSolo = onToggleSolo,
            onEqChange = onEqChange,
            onEqFinished = onEqFinished,
            simpleMode = simpleMode,
            modifier = Modifier.padding(bottom = 20.dp),
        )
    }
}

/**
 * Mixer strips shared by the Studio Mix view (full screen) and the
 * bottom-sheet mixer. Simple mode hides the pan slider and EQ button.
 */
@Composable
fun MixerPanel(
    tracks: List<Track>,
    masterVolume: Float,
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
    simpleMode: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var eqIndex by remember { mutableStateOf<Int?>(null) }
    var masterPeak by remember { mutableFloatStateOf(0f) }
    var trackPeaks by remember { mutableStateOf(List(MAX_TRACKS) { 0f }) }

    LaunchedEffect(Unit) {
        while (true) {
            masterPeak = AudioEngine.getMasterPeak()
            trackPeaks = List(MAX_TRACKS) { i -> AudioEngine.getTrackPeak(i) }
            delay(50L)
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Mix",
                style = MaterialTheme.typography.titleSmall,
                color = StudioTextPrimary,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "${tracks.size} of $MAX_TRACKS tracks",
                style = MaterialTheme.typography.bodySmall,
                color = StudioTextSecondary,
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MasterStrip(
                volume = masterVolume,
                peak = masterPeak,
                onChange = onMasterVolumeChange,
                onFinished = onMasterVolumeFinished,
            )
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
                )
            }
        }
        if (tracks.isEmpty()) {
            Text(
                text = "No tracks to mix yet. Add a track in Record view first.",
                style = MaterialTheme.typography.bodyMedium,
                color = StudioTextSecondary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
        } else if (simpleMode) {
            Text(
                text = "Simple mode shows volume, mute and solo. Switch to Pro for pan and EQ.",
                style = MaterialTheme.typography.labelSmall,
                color = StudioTextSecondary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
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
}

@Composable
private fun MasterStrip(
    volume: Float,
    peak: Float,
    onChange: (Float) -> Unit,
    onFinished: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(56.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(StudioSurface)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .width(24.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(StudioTextPrimary),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Master",
            style = MaterialTheme.typography.labelMedium,
            color = StudioTextSecondary,
            maxLines = 1,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "${(volume * 100f).roundToInt()}%",
            style = MaterialTheme.typography.labelSmall,
            color = StudioTextPrimary,
            maxLines = 1,
        )
        Spacer(Modifier.height(4.dp))
        VerticalFader(
            value = volume,
            color = StudioTextPrimary,
            onChange = onChange,
            onFinished = onFinished,
            modifier = Modifier
                .width(44.dp)
                .height(140.dp),
        )
        Spacer(Modifier.height(6.dp))
        MeterBar(
            peak = peak,
            color = StudioTextPrimary,
            modifier = Modifier
                .width(40.dp)
                .height(4.dp),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Out",
            style = MaterialTheme.typography.labelSmall,
            color = StudioTextSecondary,
            maxLines = 1,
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
) {
    val color = trackColor(track.colorIndex)
    val eqActive = abs(track.eqLowDb) >= 0.05f || abs(track.eqMidDb) >= 0.05f ||
        abs(track.eqHighDb) >= 0.05f
    Column(
        modifier = Modifier
            .width(56.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(StudioSurface)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .width(24.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(color),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "T${index + 1}",
            style = MaterialTheme.typography.labelMedium,
            color = StudioTextSecondary,
            maxLines = 1,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "${(track.volume * 100f).roundToInt()}%",
            style = MaterialTheme.typography.labelSmall,
            color = StudioTextPrimary,
            maxLines = 1,
        )
        Spacer(Modifier.height(4.dp))
        VerticalFader(
            value = track.volume,
            color = color,
            onChange = onVolumeChange,
            onFinished = onVolumeChangeFinished,
            modifier = Modifier
                .width(44.dp)
                .height(140.dp),
        )
        Spacer(Modifier.height(6.dp))
        MeterBar(
            peak = peak,
            color = color,
            modifier = Modifier
                .width(40.dp)
                .height(4.dp),
        )
        if (!simpleMode) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Pan",
                style = MaterialTheme.typography.labelSmall,
                color = StudioTextSecondary,
                maxLines = 1,
            )
            Slider(
                value = track.pan,
                onValueChange = onPanChange,
                onValueChangeFinished = onPanChangeFinished,
                valueRange = -1f..1f,
                colors = SliderDefaults.colors(
                    thumbColor = color,
                    activeTrackColor = color,
                    inactiveTrackColor = StudioBorder,
                    activeTickColor = Color.Transparent,
                    inactiveTickColor = Color.Transparent,
                ),
                modifier = Modifier.width(48.dp),
            )
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                TrackToggle(
                    label = "M",
                    active = track.muted,
                    activeColor = color,
                    onClick = onToggleMute,
                    modifier = Modifier.weight(1f),
                )
                TrackToggle(
                    label = "S",
                    active = track.solo,
                    activeColor = color,
                    onClick = onToggleSolo,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (eqActive) color else StudioBorder.copy(alpha = 0.7f))
                    .clickable(onClick = onOpenEq),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "EQ",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (eqActive) StudioSurface else StudioTextSecondary,
                    maxLines = 1,
                )
            }
        } else {
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                TrackToggle(
                    label = "M",
                    active = track.muted,
                    activeColor = color,
                    onClick = onToggleMute,
                    modifier = Modifier.weight(1f),
                )
                TrackToggle(
                    label = "S",
                    active = track.solo,
                    activeColor = color,
                    onClick = onToggleSolo,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

// Horizontal peak meter: -60 dB..0 dB mapped to 0..1 width.
@Composable
private fun MeterBar(peak: Float, color: Color, modifier: Modifier = Modifier) {
    val clamped = peak.coerceIn(0f, 1f)
    val level = if (clamped <= 0.0001f) {
        0f
    } else {
        ((20f * log10(clamped) + 60f) / 60f).coerceIn(0f, 1f)
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(2.dp))
            .background(StudioBorder.copy(alpha = 0.6f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(level)
                .height(4.dp)
                .background(if (level > 0.92f) Accent else color),
        )
    }
}

// Per-track Studio EQ: response curve + three band gains. The curve is
// computed from the same RBJ biquad formulas the native engine uses, so the
// picture matches what is heard (and what export renders).
@Composable
private fun EqDialog(
    index: Int,
    track: Track,
    onChange: (Float, Float, Float) -> Unit,
    onFinished: () -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val color = trackColor(track.colorIndex)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioSurfaceElevated,
        titleContentColor = StudioTextPrimary,
        textContentColor = StudioTextPrimary,
        title = {
            Text(
                text = "Track ${index + 1} · Studio EQ",
                style = MaterialTheme.typography.titleMedium,
            )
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
                style = MaterialTheme.typography.labelMedium,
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
            .clip(RoundedCornerShape(8.dp))
            .background(StudioSurface),
    ) {
        val pad = 8.dp.toPx()
        val left = pad
        val right = size.width - pad
        val top = pad
        val bottom = size.height - pad
        if (right <= left || bottom <= top) return@Canvas
        val zeroY = (top + bottom) / 2f

        // Grid: 0 dB line and the +/-12 dB rails.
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
private fun VerticalFader(
    value: Float,
    color: Color,
    onChange: (Float) -> Unit,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestValue by rememberUpdatedState(value)
    val latestOnChange by rememberUpdatedState(onChange)
    val latestOnFinished by rememberUpdatedState(onFinished)
    var heightPx by remember { mutableFloatStateOf(1f) }
    var dragValue by remember { mutableFloatStateOf(0f) }

    Canvas(
        modifier = modifier
            .onSizeChanged { heightPx = it.height.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val v = (1f - offset.y / heightPx).coerceIn(0f, 1f)
                    latestOnChange(v)
                    latestOnFinished()
                }
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { dragValue = latestValue },
                    onDragEnd = { latestOnFinished() },
                    onDragCancel = { latestOnFinished() },
                ) { change, dragAmount ->
                    change.consume()
                    dragValue = (dragValue - dragAmount / heightPx).coerceIn(0f, 1f)
                    latestOnChange(dragValue)
                }
            },
    ) {
        val inset = 8.dp.toPx()
        val top = inset
        val bottom = size.height - inset
        val cx = size.width / 2f
        val railWidth = 4.dp.toPx()
        drawRoundRect(
            color = StudioBorder,
            topLeft = Offset(cx - railWidth / 2f, top),
            size = Size(railWidth, bottom - top),
            cornerRadius = CornerRadius(railWidth / 2f),
        )
        val level = value.coerceIn(0f, 1f)
        val y = bottom - (bottom - top) * level
        drawRoundRect(
            color = color,
            topLeft = Offset(cx - railWidth / 2f, y),
            size = Size(railWidth, (bottom - y).coerceAtLeast(0f)),
            cornerRadius = CornerRadius(railWidth / 2f),
        )
        val thumbHalfW = 10.dp.toPx()
        val thumbHalfH = 6.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(cx - thumbHalfW, y - thumbHalfH),
            size = Size(thumbHalfW * 2f, thumbHalfH * 2f),
            cornerRadius = CornerRadius(4.dp.toPx()),
        )
    }
}
