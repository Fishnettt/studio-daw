package com.studio.daw

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studio.data.model.BeatPattern
import com.studio.data.model.MelodyPattern
import com.studio.data.model.TempoChange
import com.studio.design.StudioSectionLabel
import com.studio.design.StudioTextMuted

/**
 * Beat tab workspace with one switch between the drum step sequencer and the
 * melody piano roll. Kept out of EditorScreen so its main content lambda stays
 * under the JVM method-size limit.
 */
@Composable
internal fun BeatWorkspace(
    beat: BeatPattern,
    melody: MelodyPattern,
    bpm: Int,
    timeSigNum: Int,
    timeSigDen: Int,
    tempoChanges: List<TempoChange>,
    playing: Boolean,
    playheadMs: Long,
    locked: Boolean,
    page: Int,
    onPageChange: (Int) -> Unit,
    onBeatChange: (BeatPattern, String?) -> Unit,
    onMelodyChange: (MelodyPattern, String?) -> Unit,
    onPreviewDrum: (Int, Float) -> Unit,
    onPreviewMelody: (Int, Float, Int) -> Unit,
    onImportMidi: () -> Unit,
    onOpenDrumMixer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BarButton(
                text = "Drums",
                onClick = { onPageChange(0) },
                active = page == 0,
                enabled = !locked,
                height = 34.dp,
                contentDescription = "Edit the drum pattern",
            )
            BarButton(
                text = "Melody",
                onClick = { onPageChange(1) },
                active = page == 1,
                enabled = !locked,
                height = 34.dp,
                contentDescription = "Edit the melody piano roll",
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = if (page == 0) "Step sequencer" else "Piano roll · beat strip",
                style = StudioSectionLabel.copy(fontSize = 8.5.sp, letterSpacing = 0.7.sp),
                color = StudioTextMuted,
                maxLines = 1,
            )
        }
        if (page == 0) {
            BeatPanel(
                beat = beat,
                bpm = bpm,
                timeSigNum = timeSigNum,
                timeSigDen = timeSigDen,
                tempoChanges = tempoChanges,
                playing = playing,
                playheadMs = playheadMs,
                locked = locked,
                onBeatChange = onBeatChange,
                onPreview = onPreviewDrum,
                onImportMidi = onImportMidi,
                onOpenDrumMixer = onOpenDrumMixer,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
        } else {
            MelodyPanel(
                melody = melody,
                bpm = bpm,
                timeSigNum = timeSigNum,
                timeSigDen = timeSigDen,
                tempoChanges = tempoChanges,
                playing = playing,
                playheadMs = playheadMs,
                locked = locked,
                onMelodyChange = onMelodyChange,
                onPreview = onPreviewMelody,
                onImportMidi = onImportMidi,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
        }
    }
}
