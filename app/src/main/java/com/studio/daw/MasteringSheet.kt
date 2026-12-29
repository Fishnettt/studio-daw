package com.studio.daw

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studio.audio.AudioEngine
import com.studio.data.model.Project
import com.studio.data.model.planMastering
import com.studio.design.Accent
import com.studio.design.StudioBorder
import com.studio.design.StudioPanel
import com.studio.design.StudioPanelRaised
import com.studio.design.StudioReadoutSmall
import com.studio.design.StudioSectionLabel
import com.studio.design.StudioTextMuted
import com.studio.design.StudioTextPrimary
import com.studio.design.StudioTextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private data class LoudnessUi(
    val integratedLufs: Float,
    val truePeakDb: Float,
    val samplePeakDb: Float,
    val durationMs: Float,
)

private val MASTER_TARGETS = listOf(
    "STREAM" to -14f,
    "PODCAST" to -16f,
    "DYNAMIC" to -18f,
)

private val MASTER_TARGET_NOTES = listOf(
    "Streaming standard — Spotify, YouTube, Apple Music.",
    "Podcast and spoken-word level — leaves room for speech dynamics.",
    "More dynamics for club, film or further mastering.",
)

private fun fmtTenths(value: Float): String {
    val rounded = (value * 10f).roundToInt() / 10f
    return String.format(Locale.US, "%.1f", rounded)
}

private fun fmtSigned(value: Float): String {
    val s = fmtTenths(value)
    return if (value >= 0f) "+" + s else s
}

private fun fmtLengthMs(ms: Float): String {
    val tenths = (ms / 100f).roundToInt().coerceAtLeast(0)
    val minutes = tenths / 600
    val seconds = (tenths % 600) / 10
    val fraction = tenths % 10
    return String.format(Locale.US, "%d:%02d.%d", minutes, seconds, fraction)
}

/**
 * Master bus loudness mastering: renders the current mix offline, measures
 * integrated LUFS and true peak (BS.1770-4), suggests a mastering trim for the
 * chosen loudness target, previews A/B against the current master without
 * committing, and applies the trim with the limiter on.
 */
@Composable
internal fun MasteringDialog(
    project: Project,
    masterVolume: Float,
    currentTrimDb: Float,
    limiterEnabled: Boolean,
    descriptor: String,
    locked: Boolean,
    onApply: (trimDb: Float, targetLufs: Float) -> Unit,
    onClearTrim: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var targetIndex by remember { mutableIntStateOf(0) }
    val targetLufs = MASTER_TARGETS[targetIndex].second
    var retry by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var failure by remember { mutableStateOf<String?>(null) }
    var measured by remember { mutableStateOf<LoudnessUi?>(null) }
    var previewB by remember { mutableStateOf(false) }
    val finished = remember { mutableStateOf(false) }

    val plan = measured?.let {
        planMastering(it.integratedLufs, it.truePeakDb, targetLufs, currentTrimDb)
    }

    fun previewCurrent() {
        AudioEngine.setMasterTrimDb(currentTrimDb)
        AudioEngine.setMasterGain(masterVolume.coerceIn(0f, 2f))
        AudioEngine.setLimiterEnabled(limiterEnabled)
    }

    fun previewMastered(planTrimDb: Float) {
        AudioEngine.setMasterTrimDb(planTrimDb)
        AudioEngine.setMasterGain(masterVolume.coerceIn(0f, 2f))
        AudioEngine.setLimiterEnabled(true)
    }

    LaunchedEffect(retry) {
        loading = true
        failure = null
        measured = null
        val result = withContext(Dispatchers.IO) {
            val tmp = File(context.cacheDir, "master_analyze.wav")
            try {
                if (tmp.exists()) tmp.delete()
                val renderedMs = AudioEngine.exportWav(descriptor, tmp.absolutePath, 24)
                if (renderedMs <= 0L) return@withContext null
                AudioEngine.measureLoudness(tmp.absolutePath)
            } catch (t: Throwable) {
                null
            } finally {
                if (tmp.exists()) tmp.delete()
            }
        }
        if (result != null && result.size >= 4) {
            measured = LoudnessUi(result[0], result[1], result[2], result[3])
        } else {
            failure = "Nothing to measure yet — add a clip or beat first, then try again."
        }
        loading = false
    }

    DisposableEffect(Unit) {
        onDispose {
            if (!finished.value) previewCurrent()
        }
    }

    // Keep the audible B preview in step when the target or trim changes.
    LaunchedEffect(plan?.newTrimDb, previewB) {
        if (previewB && !locked && plan != null) previewMastered(plan.newTrimDb)
    }

    fun cancel() {
        if (finished.value) return
        finished.value = true
        previewCurrent()
        onDismiss()
    }

    fun apply() {
        val p = plan ?: return
        if (locked || finished.value) return
        finished.value = true
        onApply(p.newTrimDb, targetLufs)
    }

    fun clearTrim() {
        if (locked || finished.value) return
        finished.value = true
        onClearTrim()
    }

    AlertDialog(
        onDismissRequest = { cancel() },
        containerColor = StudioPanelRaised,
        titleContentColor = StudioTextPrimary,
        textContentColor = StudioTextPrimary,
        title = {
            Column {
                Text(
                    text = "MASTERING",
                    style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.3.sp),
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Loudness · " + project.name.ifBlank { "Untitled" },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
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
                    text = "Measures the full mix like a streaming service does, then trims the master to your target. The limiter stays on to catch peaks. Undo restores the old master.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(10.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(3.dp))
                        .background(StudioPanel)
                        .border(1.dp, StudioBorder, RoundedCornerShape(3.dp))
                        .padding(10.dp),
                ) {
                    val data = measured
                    when {
                        loading -> {
                            Text(
                                text = "ANALYZING MIX…",
                                style = StudioReadoutSmall.copy(fontSize = 11.sp),
                                color = StudioTextPrimary,
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = "Rendering the full mix offline for loudness and peaks.",
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextMuted,
                            )
                        }
                        data == null -> {
                            Text(
                                text = failure ?: "Analysis failed.",
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextSecondary,
                            )
                            Spacer(Modifier.height(6.dp))
                            BarButton(
                                text = "TRY AGAIN",
                                onClick = { retry++ },
                                accent = false,
                                height = 30.dp,
                                modifier = Modifier.fillMaxWidth(),
                                contentDescription = "Analyze the mix again",
                            )
                        }
                        else -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Bottom,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "INTEGRATED",
                                        style = StudioSectionLabel.copy(fontSize = 8.5.sp, letterSpacing = 1.sp),
                                        color = StudioTextSecondary,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = fmtTenths(data.integratedLufs) + " LUFS",
                                        style = StudioReadoutSmall.copy(fontSize = 16.sp),
                                        color = Accent,
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "TRUE PEAK",
                                        style = StudioSectionLabel.copy(fontSize = 8.5.sp, letterSpacing = 1.sp),
                                        color = StudioTextSecondary,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = fmtTenths(data.truePeakDb) + " dBTP",
                                        style = StudioReadoutSmall.copy(fontSize = 11.sp),
                                        color = StudioTextPrimary,
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "SAMPLE PEAK " + fmtTenths(data.samplePeakDb) + " dBFS",
                                    style = StudioReadoutSmall.copy(fontSize = 8.5.sp),
                                    color = StudioTextSecondary,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                )
                                Text(
                                    text = "LENGTH " + fmtLengthMs(data.durationMs),
                                    style = StudioReadoutSmall.copy(fontSize = 8.5.sp),
                                    color = StudioTextSecondary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    text = "TARGET LOUDNESS",
                    style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                    color = StudioTextSecondary,
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    MASTER_TARGETS.forEachIndexed { index, (label, lufs) ->
                        BarButton(
                            text = lufs.toInt().toString() + " LUFS",
                            onClick = { targetIndex = index },
                            active = targetIndex == index,
                            enabled = !loading && measured != null && !locked,
                            height = 30.dp,
                            modifier = Modifier.weight(1f),
                            contentDescription = label + " loudness target, " + lufs.toInt() + " LUFS",
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))
                Text(
                    text = MASTER_TARGETS[targetIndex].first + ": " + MASTER_TARGET_NOTES[targetIndex],
                    style = MaterialTheme.typography.bodySmall,
                    color = StudioTextMuted,
                )

                val p = plan
                if (p != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "SUGGESTED MASTER",
                        style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                        color = StudioTextSecondary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (abs(p.gainDb) < 0.05f) {
                            "No trim change needed for " + targetLufs.toInt() + " LUFS."
                        } else {
                            "Trim " + fmtSigned(currentTrimDb) + " dB → " + fmtSigned(p.newTrimDb) +
                                " dB (" + fmtSigned(p.gainDb) + " dB)"
                        },
                        style = StudioReadoutSmall.copy(fontSize = 11.sp),
                        color = StudioTextPrimary,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "Est. " + fmtTenths(p.predictedLufs) + " LUFS · " +
                            if (p.limiterEngages) {
                                "peaks held near " + fmtTenths(p.predictedPeakDb) + " dBFS by limiter"
                            } else {
                                "peak " + fmtTenths(p.predictedPeakDb) + " dBTP"
                            },
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextSecondary,
                    )
                    if (p.limitedByTrimRange) {
                        Text(
                            text = "Capped at the ±12 dB mastering range. Adjust track or master levels for more.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Accent,
                        )
                    }
                    if (p.gainDb > 0.05f) {
                        Text(
                            text = "Estimate assumes the limiter only trims peaks. Reopen mastering after applying to re-measure.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextMuted,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "A / B COMPARE",
                        style = StudioSectionLabel.copy(fontSize = 9.sp, letterSpacing = 1.1.sp),
                        color = StudioTextSecondary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        BarButton(
                            text = "A CURRENT",
                            onClick = {
                                previewB = false
                                previewCurrent()
                            },
                            active = !previewB,
                            enabled = !locked,
                            height = 32.dp,
                            modifier = Modifier.weight(1f),
                            contentDescription = "Preview the current master",
                        )
                        BarButton(
                            text = "B MASTERED",
                            onClick = { previewB = true },
                            active = previewB,
                            enabled = !locked,
                            height = 32.dp,
                            modifier = Modifier.weight(1f),
                            contentDescription = "Preview the mastered result",
                        )
                    }
                    Text(
                        text = "Tap while playing to compare; Cancel restores the current master.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StudioTextMuted,
                    )
                }

                if (abs(currentTrimDb) > 0.01f) {
                    Spacer(Modifier.height(8.dp))
                    BarButton(
                        text = "CLEAR TRIM (" + fmtSigned(currentTrimDb) + " dB)",
                        onClick = { clearTrim() },
                        enabled = !locked && !loading,
                        accent = false,
                        height = 30.dp,
                        modifier = Modifier.fillMaxWidth(),
                        contentDescription = "Remove the mastering trim",
                    )
                }
                if (locked) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Stop recording or exporting to preview and apply.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Accent,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BarButton(
                        text = "CANCEL",
                        onClick = { cancel() },
                        accent = false,
                        height = 34.dp,
                        modifier = Modifier.weight(1f),
                        contentDescription = "Cancel mastering",
                    )
                    BarButton(
                        text = if (loading) "ANALYZING…" else "APPLY MASTER",
                        onClick = { apply() },
                        enabled = !locked && !loading && p != null,
                        active = true,
                        height = 34.dp,
                        modifier = Modifier.weight(1.4f),
                        contentDescription = "Apply mastering trim and turn the limiter on",
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {},
    )
}
