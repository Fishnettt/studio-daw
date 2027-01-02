package com.studio.daw

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studio.data.model.CLIP_STRETCH_MAX
import com.studio.data.model.CLIP_STRETCH_MIN
import com.studio.data.model.CLIP_STRETCH_STEP
import com.studio.data.model.Clip
import com.studio.data.model.safeStretch
import com.studio.design.Accent
import com.studio.design.StudioPanelRaised
import com.studio.design.StudioReadoutSmall
import com.studio.design.StudioSectionLabel
import com.studio.design.StudioTextMuted
import com.studio.design.StudioTextPrimary
import com.studio.design.StudioTextSecondary
import java.util.Locale

@Composable
internal fun ClipStretchDialog(
    clip: Clip,
    bpm: Int,
    timeSigNum: Int,
    timeSigDen: Int,
    locked: Boolean,
    onStretch: (Float) -> Unit,
    onReset: () -> Unit,
    onFitBars: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val stretch = clip.safeStretch()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioPanelRaised,
        titleContentColor = StudioTextPrimary,
        textContentColor = StudioTextPrimary,
        title = {
            Column {
                Text(
                    text = "STRETCH & TEMPO",
                    style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.3.sp),
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Fit selected clip",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Time-stretch changes the clip's length and keeps its pitch. Speed still changes length and pitch together.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "STRETCH",
                        style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                        color = StudioTextSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    BarButton(
                        text = "−",
                        onClick = { onStretch(-CLIP_STRETCH_STEP) },
                        enabled = !locked && stretch > CLIP_STRETCH_MIN + 0.001f,
                        accent = false,
                        height = 34.dp,
                        modifier = Modifier.weight(0.7f),
                        contentDescription = "Shorten stretched clip by 5 percent",
                    )
                    Text(
                        text = formatClipStretch(stretch),
                        style = StudioReadoutSmall,
                        color = if (stretch != 1f) StudioTextPrimary else StudioTextMuted,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.width(52.dp),
                    )
                    BarButton(
                        text = "+",
                        onClick = { onStretch(CLIP_STRETCH_STEP) },
                        enabled = !locked && stretch < CLIP_STRETCH_MAX - 0.001f,
                        accent = false,
                        height = 34.dp,
                        modifier = Modifier.weight(0.7f),
                        contentDescription = "Lengthen stretched clip by 5 percent",
                    )
                    BarButton(
                        text = "100%",
                        onClick = onReset,
                        enabled = !locked && stretch != 1f,
                        accent = false,
                        height = 34.dp,
                        modifier = Modifier.weight(0.9f),
                        contentDescription = "Reset clip stretch to 100 percent",
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = String.format(Locale.US, "Length %.2f s", clip.durationMs / 1000.0),
                    style = StudioReadoutSmall,
                    color = StudioTextMuted,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "FIT TO PROJECT TEMPO",
                    style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    intArrayOf(1, 2, 4).forEach { bars ->
                        BarButton(
                            text = if (bars == 1) "1 BAR" else "$bars BARS",
                            onClick = { onFitBars(bars) },
                            enabled = !locked,
                            accent = false,
                            height = 34.dp,
                            modifier = Modifier.weight(1f),
                            contentDescription = if (bars == 1) {
                                "Fit clip to 1 bar at the project tempo"
                            } else {
                                "Fit clip to $bars bars at the project tempo"
                            },
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = String.format(
                        Locale.US,
                        "Uses the tempo map (%d BPM base, %d/%d). Pitch and Speed are unchanged.",
                        bpm,
                        timeSigNum,
                        timeSigDen,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextMuted,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", color = Accent)
            }
        },
    )
}
