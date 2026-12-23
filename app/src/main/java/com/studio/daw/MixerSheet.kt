package com.studio.daw

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import com.studio.data.model.MAX_TRACKS
import com.studio.data.model.Track
import com.studio.design.StudioBorder
import com.studio.design.StudioSurface
import com.studio.design.StudioSurfaceElevated
import com.studio.design.StudioTextPrimary
import com.studio.design.StudioTextSecondary
import kotlin.math.roundToInt

// BandLab-style mixer: a bottom sheet over the timeline with one narrow channel
// strip per track (vertical volume fader, pan, mute, solo). Values apply to the
// engine immediately while dragging and persist to the project on release.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MixerSheet(
    tracks: List<Track>,
    onVolumeChange: (Int, Float) -> Unit,
    onVolumeChangeFinished: (Int) -> Unit,
    onPanChange: (Int, Float) -> Unit,
    onPanChangeFinished: (Int) -> Unit,
    onToggleMute: (Int) -> Unit,
    onToggleSolo: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = StudioSurfaceElevated,
        contentColor = StudioTextPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = StudioBorder) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 20.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Mixer",
                    style = MaterialTheme.typography.titleMedium,
                    color = StudioTextPrimary,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "${tracks.size} of $MAX_TRACKS tracks",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
            }
            Spacer(Modifier.height(12.dp))
            if (tracks.isEmpty()) {
                Text(
                    text = "No tracks to mix yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = StudioTextSecondary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    tracks.forEachIndexed { index, track ->
                        ChannelStrip(
                            index = index,
                            track = track,
                            onVolumeChange = { onVolumeChange(index, it) },
                            onVolumeChangeFinished = { onVolumeChangeFinished(index) },
                            onPanChange = { onPanChange(index, it) },
                            onPanChangeFinished = { onPanChangeFinished(index) },
                            onToggleMute = { onToggleMute(index) },
                            onToggleSolo = { onToggleSolo(index) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelStrip(
    index: Int,
    track: Track,
    onVolumeChange: (Float) -> Unit,
    onVolumeChangeFinished: () -> Unit,
    onPanChange: (Float) -> Unit,
    onPanChangeFinished: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleSolo: () -> Unit,
) {
    val color = trackColor(track.colorIndex)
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
    }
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
