package com.studio.daw

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studio.data.model.Clip
import com.studio.data.model.safeStretch
import com.studio.design.StudioReadoutSmall
import com.studio.design.StudioSectionLabel
import com.studio.design.StudioTextMuted
import com.studio.design.StudioTextPrimary
import com.studio.design.StudioTextSecondary
import kotlin.math.roundToInt

/** Clip gain, tape speed, pitch and stretch controls for the selected clip. */
@Composable
internal fun ClipDspControls(
    clip: Clip,
    locked: Boolean,
    tuning: Boolean,
    normalizing: Boolean,
    onGain: (Float) -> Unit,
    onSpeed: (Float) -> Unit,
    onPitch: (Float) -> Unit,
    onOpenStretch: () -> Unit,
    onAutoTune: () -> Unit,
    onNormalize: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = "CLIP",
            style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
            color = StudioTextSecondary,
            maxLines = 1,
        )
        BarButton(
            text = "−",
            onClick = { onGain(-1f) },
            enabled = !locked && clip.gainDb > -24f,
            accent = false,
            height = 30.dp,
            modifier = Modifier.width(30.dp),
            contentDescription = "Lower clip gain by 1 dB",
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "GAIN",
                style = StudioSectionLabel.copy(fontSize = 7.sp, letterSpacing = 0.6.sp),
                color = StudioTextMuted,
                maxLines = 1,
            )
            Text(
                text = formatClipGainDb(clip.gainDb),
                style = StudioReadoutSmall,
                color = if (clip.gainDb != 0f) StudioTextPrimary else StudioTextMuted,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.width(40.dp),
            )
        }
        BarButton(
            text = "+",
            onClick = { onGain(1f) },
            enabled = !locked && clip.gainDb < 12f,
            accent = false,
            height = 30.dp,
            modifier = Modifier.width(30.dp),
            contentDescription = "Raise clip gain by 1 dB",
        )
        BarButton(
            text = "−",
            onClick = { onSpeed(-0.05f) },
            enabled = !locked && clip.speed > 0.5f,
            accent = false,
            height = 30.dp,
            modifier = Modifier.width(30.dp),
            contentDescription = "Slow the clip down by 5 percent",
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "SPEED",
                style = StudioSectionLabel.copy(fontSize = 7.sp, letterSpacing = 0.6.sp),
                color = StudioTextMuted,
                maxLines = 1,
            )
            Text(
                text = formatClipSpeed(clip.speed),
                style = StudioReadoutSmall,
                color = if (clip.speed != 1f) StudioTextPrimary else StudioTextMuted,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.width(38.dp),
            )
        }
        BarButton(
            text = "+",
            onClick = { onSpeed(0.05f) },
            enabled = !locked && clip.speed < 2f,
            accent = false,
            height = 30.dp,
            modifier = Modifier.width(30.dp),
            contentDescription = "Speed the clip up by 5 percent",
        )
    }
    Spacer(Modifier.height(4.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = "PITCH",
            style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
            color = StudioTextSecondary,
            maxLines = 1,
        )
        BarButton(
            text = "−",
            onClick = { onPitch(-1f) },
            enabled = !locked && clip.pitchSemitones > -12f,
            accent = false,
            height = 30.dp,
            modifier = Modifier.width(30.dp),
            contentDescription = "Lower clip pitch by 1 semitone",
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "SEMITONES",
                style = StudioSectionLabel.copy(fontSize = 7.sp, letterSpacing = 0.6.sp),
                color = StudioTextMuted,
                maxLines = 1,
            )
            Text(
                text = formatClipPitch(clip.pitchSemitones),
                style = StudioReadoutSmall,
                color = if (clip.pitchSemitones != 0f) StudioTextPrimary else StudioTextMuted,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.width(46.dp),
            )
        }
        BarButton(
            text = "+",
            onClick = { onPitch(1f) },
            enabled = !locked && clip.pitchSemitones < 12f,
            accent = false,
            height = 30.dp,
            modifier = Modifier.width(30.dp),
            contentDescription = "Raise clip pitch by 1 semitone",
        )
        Text(
            text = "no speed change",
            style = StudioSectionLabel.copy(fontSize = 7.sp, letterSpacing = 0.4.sp),
            color = StudioTextMuted,
            maxLines = 1,
        )
    }
    Spacer(Modifier.height(4.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        BarButton(
            text = if (tuning) "TUNING…" else "AUTO-TUNE",
            onClick = onAutoTune,
            enabled = !locked && !tuning && !normalizing,
            accent = false,
            height = 30.dp,
            modifier = Modifier.weight(1f),
            contentDescription = "Auto-tune selected clip",
        )
        BarButton(
            text = if (normalizing) "NORM…" else "NORM",
            onClick = onNormalize,
            enabled = !locked && !tuning && !normalizing,
            accent = false,
            height = 30.dp,
            modifier = Modifier.weight(1f),
            contentDescription = "Normalize selected clip peak to minus 1 dBFS",
        )
        BarButton(
            text = "STRETCH " + (clip.safeStretch() * 100f).roundToInt() + "%",
            onClick = onOpenStretch,
            enabled = !locked,
            accent = true,
            active = clip.safeStretch() != 1f,
            height = 30.dp,
            modifier = Modifier.weight(1f),
            contentDescription = "Stretch and tempo fit for selected clip",
        )
    }
}
