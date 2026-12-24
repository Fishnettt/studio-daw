package com.studio.daw

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.studio.audio.AudioEngine
import com.studio.data.ProjectStore
import com.studio.data.WavFiles
import com.studio.data.model.Clip
import com.studio.data.model.MAX_TRACKS
import com.studio.data.model.Project
import com.studio.data.model.Track
import com.studio.data.model.totalDurationMs
import com.studio.design.Accent
import com.studio.design.CardSurface
import com.studio.design.PillButton
import com.studio.design.StudioSurface
import com.studio.design.StudioSurfaceElevated
import com.studio.design.StudioTextPrimary
import com.studio.design.StudioTextSecondary
import com.studio.design.StudioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

// P2 Studio editor: BandLab-style dark transport bar, pinch-zoom multi-track
// timeline (recording and WAV import each create a track at the playhead),
// and a bottom-sheet mixer. All audio goes through the native engine: the
// timeline is pushed once per structural change, mixer moves are pushed as
// live commands, and the playhead is polled from the engine's heard position.
@Composable
fun EditorScreen(
    projectId: String,
    store: ProjectStore,
    onBack: () -> Unit,
) {
    SystemBarIcons(darkIcons = false)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var project by remember(projectId) { mutableStateOf(store.loadProject(projectId)) }
    var recording by remember(projectId) { mutableStateOf(false) }
    var recordStartMs by remember(projectId) { mutableStateOf(0L) }
    var elapsedMs by remember(projectId) { mutableStateOf(0L) }
    var activeClipId by remember(projectId) { mutableStateOf<String?>(null) }
    var status by remember(projectId) { mutableStateOf<String?>(null) }
    var playing by remember(projectId) { mutableStateOf(false) }
    var playStartedAt by remember(projectId) { mutableStateOf(0L) }
    var loopEnabled by remember(projectId) { mutableStateOf(false) }
    var playheadMs by remember(projectId) { mutableStateOf(0L) }
    var engineReady by remember(projectId) { mutableStateOf(false) }
    var mixerOpen by remember(projectId) { mutableStateOf(false) }
    var exporting by remember(projectId) { mutableStateOf(false) }
    var exportResult by remember(projectId) { mutableStateOf<ExportResult?>(null) }
    var dpPerSecond by rememberSaveable(projectId) { mutableStateOf(36f) }

    fun persist() {
        val current = project ?: return
        project = store.saveProject(current)
    }

    fun updateTrack(index: Int, transform: (Track) -> Track) {
        val current = project ?: return
        if (index !in current.tracks.indices) return
        project = current.copy(
            tracks = current.tracks.mapIndexed { i, t -> if (i == index) transform(t) else t },
        )
    }

    fun changeVolume(index: Int, value: Float, persistNow: Boolean) {
        val v = value.coerceIn(0f, 1f)
        updateTrack(index) { it.copy(volume = v) }
        AudioEngine.setTrackGain(index, v)
        if (persistNow) persist()
    }

    fun changePan(index: Int, value: Float, persistNow: Boolean) {
        val p = value.coerceIn(-1f, 1f)
        updateTrack(index) { it.copy(pan = p) }
        AudioEngine.setTrackPan(index, p)
        if (persistNow) persist()
    }

    fun toggleMute(index: Int) {
        val track = project?.tracks?.getOrNull(index) ?: return
        val next = !track.muted
        updateTrack(index) { it.copy(muted = next) }
        AudioEngine.setTrackMuted(index, next)
        persist()
    }

    fun toggleSolo(index: Int) {
        val track = project?.tracks?.getOrNull(index) ?: return
        val next = !track.solo
        updateTrack(index) { it.copy(solo = next) }
        AudioEngine.setTrackSolo(index, next)
        persist()
    }

    fun changeMasterVolume(value: Float, persistNow: Boolean) {
        val current = project ?: return
        val v = value.coerceIn(0f, 1f)
        project = current.copy(masterVolume = v)
        AudioEngine.setMasterGain(v)
        if (persistNow) persist()
    }

    fun changeEq(index: Int, low: Float, mid: Float, high: Float) {
        val l = low.coerceIn(-12f, 12f)
        val m = mid.coerceIn(-12f, 12f)
        val h = high.coerceIn(-12f, 12f)
        updateTrack(index) { it.copy(eqLowDb = l, eqMidDb = m, eqHighDb = h) }
        AudioEngine.setTrackEq(index, l, m, h)
    }

    fun startExport() {
        if (exporting || recording) return
        val current = project ?: return
        if (current.totalDurationMs() <= 0L) {
            status = "Nothing to export yet."
            return
        }
        exporting = true
        status = "Rendering mixdown…"
        scope.launch {
            val (result, error) = withContext(Dispatchers.IO) {
                exportProject(context, store, current)
            }
            exporting = false
            if (result != null) {
                exportResult = result
                status = null
            } else {
                status = error ?: "Export failed."
            }
        }
    }

    fun finishRecording() {
        if (!recording && activeClipId == null) {
            return
        }
        val clipId = activeClipId
        val durationMs = AudioEngine.stopRecording()
        recording = false
        activeClipId = null
        elapsedMs = 0L
        if (clipId == null) {
            return
        }
        val file = store.newClipFile(projectId, clipId)
        if (durationMs <= 0L) {
            file.delete()
            status = "Nothing was recorded."
            return
        }
        val updated = store.addTrackWithClip(
            projectId,
            Clip(
                id = clipId,
                file = "clips/$clipId.wav",
                startMs = recordStartMs,
                durationMs = durationMs,
            ),
        )
        if (updated == null) {
            file.delete()
            status = "Could not save the take."
        } else {
            project = updated
            status = "Recorded ${formatDuration(durationMs)} on a new track."
        }
    }

    fun beginRecording() {
        if (recording) {
            return
        }
        if ((project?.tracks?.size ?: 0) >= MAX_TRACKS) {
            status = "8-track limit reached."
            return
        }
        if (playing) {
            AudioEngine.pause()
            playing = false
            playheadMs = AudioEngine.getPositionMs().coerceAtLeast(0L)
        }
        val clipId = UUID.randomUUID().toString()
        val startMs = playheadMs.coerceAtLeast(0L)
        val file = store.newClipFile(projectId, clipId)
        if (AudioEngine.startRecording(file.absolutePath)) {
            activeClipId = clipId
            recordStartMs = startMs
            elapsedMs = 0L
            recording = true
            playheadMs = startMs
            status = null
        } else {
            file.delete()
            status = "Could not start recording."
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            beginRecording()
        } else {
            status = "Microphone permission is required to record."
        }
    }

    fun toggleRecord() {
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

    fun seekTo(ms: Long) {
        if (recording) return
        val target = ms.coerceAtLeast(0L)
        AudioEngine.seek(target)
        playheadMs = target
    }

    fun togglePlay() {
        if (recording) return
        if (playing) {
            AudioEngine.pause()
            playing = false
            playheadMs = AudioEngine.getPositionMs().coerceAtLeast(0L)
            return
        }
        val current = project ?: return
        val duration = current.totalDurationMs()
        if (duration <= 0L) {
            status = "Add audio or record first."
            return
        }
        if (!loopEnabled && playheadMs >= duration) {
            AudioEngine.seek(0L)
            playheadMs = 0L
        }
        AudioEngine.play()
        playing = true
        playStartedAt = SystemClock.elapsedRealtime()
        status = null
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val current = project
            if (current == null) {
                status = "Project not found."
            } else if (current.tracks.size >= MAX_TRACKS) {
                status = "8-track limit reached."
            } else {
                val clipId = UUID.randomUUID().toString()
                val startMs = playheadMs.coerceAtLeast(0L)
                scope.launch {
                    val (updated, error) = withContext(Dispatchers.IO) {
                        importWav(context, store, projectId, uri, clipId, startMs)
                    }
                    if (updated != null) {
                        project = updated
                    }
                    status = error ?: "Audio added on a new track."
                }
            }
        }
    }

    // Engine session + lifecycle. Leaving the app (home, screen off) finalises
    // any take and pauses playback; leaving the editor shuts the engine down.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(projectId) {
        engineReady = AudioEngine.start()
        if (!engineReady) {
            status = "Audio engine could not start."
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                if (recording || activeClipId != null) {
                    finishRecording()
                }
                if (playing) {
                    AudioEngine.pause()
                    playing = false
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (recording || activeClipId != null) {
                finishRecording()
            }
            AudioEngine.pause()
            AudioEngine.stop()
        }
    }

    // Structural signature: the native timeline is only rebuilt when tracks or
    // clips change. Mixer moves never trigger a rebuild; they are live commands.
    val structureKey = project?.let { p ->
        p.tracks.joinToString("|") { track ->
            track.id + ":" + track.clips.joinToString(",") { clip ->
                clip.id + "@" + clip.startMs + "=" + clip.file
            }
        }
    } ?: ""

    LaunchedEffect(engineReady) {
        if (engineReady) {
            AudioEngine.seek(playheadMs.coerceAtLeast(0L))
        }
    }

    LaunchedEffect(structureKey, engineReady) {
        val current = project
        if (engineReady && current != null) {
            AudioEngine.setTimeline(buildTimelineDescriptor(current, store))
        }
    }

    val loopEndMs = project?.totalDurationMs() ?: 0L
    LaunchedEffect(loopEnabled, loopEndMs, engineReady) {
        if (engineReady) {
            AudioEngine.setLoop(loopEnabled, loopEndMs)
        }
    }

    // UI-only timer while recording; persisted duration comes from the WAV writer.
    LaunchedEffect(recording) {
        if (recording) {
            val startedAt = SystemClock.elapsedRealtime()
            while (true) {
                elapsedMs = SystemClock.elapsedRealtime() - startedAt
                delay(50L)
            }
        }
    }

    // Playhead polling: the engine reports the heard position, so the line on
    // screen tracks the audio without accumulating drift.
    LaunchedEffect(projectId, recording, engineReady) {
        if (!engineReady) return@LaunchedEffect
        while (true) {
            if (!recording) {
                if (playing && !AudioEngine.isPlaying() &&
                    SystemClock.elapsedRealtime() - playStartedAt > 400L
                ) {
                    playing = false
                }
                playheadMs = AudioEngine.getPositionMs().coerceAtLeast(0L)
            }
            delay(50L)
        }
    }

    StudioTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            val current = project
            if (current == null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = "Project not found",
                        style = MaterialTheme.typography.titleLarge,
                        color = StudioTextPrimary,
                    )
                    Spacer(Modifier.height(16.dp))
                    PillButton(text = "Back to projects", onClick = onBack)
                }
            } else {
                val tracks = current.tracks
                Column(modifier = Modifier.fillMaxSize()) {
                    // Transport bar: fixed at the top.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp, end = 10.dp, top = 4.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = {
                                if (recording || activeClipId != null) {
                                    finishRecording()
                                }
                                AudioEngine.pause()
                                playing = false
                                onBack()
                            },
                        ) {
                            Text(
                                text = "Back",
                                style = MaterialTheme.typography.titleMedium,
                                color = StudioTextPrimary,
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = current.name,
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = formatTimer(if (recording) elapsedMs else playheadMs),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = StudioTextPrimary,
                                )
                                if (recording) {
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "REC",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Accent,
                                    )
                                }
                            }
                        }
                        PillButton(
                            text = if (playing) "Pause" else "Play",
                            onClick = { togglePlay() },
                            modifier = Modifier.height(48.dp),
                            enabled = !recording,
                            icon = { TransportGlyph(playing = playing) },
                        )
                        Spacer(Modifier.width(6.dp))
                        PillButton(
                            text = if (recording) "Stop" else "Rec",
                            onClick = { toggleRecord() },
                            modifier = Modifier.height(48.dp),
                            containerColor = if (recording) StudioTextPrimary else Accent,
                            contentColor = if (recording) StudioSurface else CardSurface,
                            icon = { RecordGlyph(recording = recording) },
                        )
                    }

                    status?.let { message ->
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                        )
                    }

                    TimelineView(
                        tracks = tracks,
                        durationMs = current.totalDurationMs(),
                        playheadMs = if (recording) recordStartMs else playheadMs,
                        dpPerSecond = dpPerSecond,
                        onZoom = { dpPerSecond = it },
                        onSeek = { seekTo(it) },
                        onToggleMute = { toggleMute(it) },
                        onToggleSolo = { toggleSolo(it) },
                        clipFile = { clip -> store.clipFile(current, clip) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                    )

                    // Bottom toolbar: import, loop, mixer, offline export.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PillButton(
                            text = "Import",
                            onClick = {
                                val latest = project
                                if (recording) {
                                    status = "Stop recording first."
                                } else if ((latest?.tracks?.size ?: 0) >= MAX_TRACKS) {
                                    status = "8-track limit reached."
                                } else {
                                    importLauncher.launch(arrayOf("audio/*"))
                                }
                            },
                            modifier = Modifier.weight(1f),
                            enabled = !recording,
                            containerColor = StudioSurfaceElevated,
                            contentColor = StudioTextPrimary,
                        )
                        PillButton(
                            text = "Loop",
                            onClick = { loopEnabled = !loopEnabled },
                            modifier = Modifier.weight(1f),
                            containerColor = if (loopEnabled) StudioTextPrimary else StudioSurfaceElevated,
                            contentColor = if (loopEnabled) StudioSurface else StudioTextPrimary,
                        )
                        PillButton(
                            text = "Mixer",
                            onClick = { mixerOpen = true },
                            modifier = Modifier.weight(1f),
                            containerColor = StudioSurfaceElevated,
                            contentColor = StudioTextPrimary,
                        )
                        PillButton(
                            text = if (exporting) "…" else "Export",
                            onClick = { startExport() },
                            modifier = Modifier.weight(1f),
                            enabled = !recording && !exporting,
                            containerColor = StudioSurfaceElevated,
                            contentColor = StudioTextPrimary,
                        )
                    }
                }

                if (mixerOpen) {
                    MixerSheet(
                        tracks = tracks,
                        masterVolume = current.masterVolume,
                        onMasterVolumeChange = { value -> changeMasterVolume(value, false) },
                        onMasterVolumeFinished = { persist() },
                        onVolumeChange = { index, value -> changeVolume(index, value, false) },
                        onVolumeChangeFinished = { persist() },
                        onPanChange = { index, value -> changePan(index, value, false) },
                        onPanChangeFinished = { persist() },
                        onToggleMute = { toggleMute(it) },
                        onToggleSolo = { toggleSolo(it) },
                        onEqChange = { index, low, mid, high -> changeEq(index, low, mid, high) },
                        onEqFinished = { persist() },
                        onDismiss = { mixerOpen = false },
                    )
                }

                val result = exportResult
                if (result != null) {
                    AlertDialog(
                        onDismissRequest = { exportResult = null },
                        containerColor = StudioSurfaceElevated,
                        titleContentColor = StudioTextPrimary,
                        textContentColor = StudioTextPrimary,
                        title = {
                            Text(
                                text = "Mixdown ready",
                                style = MaterialTheme.typography.titleMedium,
                            )
                        },
                        text = {
                            Column {
                                Text(
                                    text = result.file.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = StudioTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "WAV · 48 kHz · 16-bit stereo · " +
                                        formatDuration(result.durationMs) + " · " +
                                        formatFileSize(result.file.length()),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StudioTextSecondary,
                                )
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = { shareWav(context, result.file) }) {
                                Text("Share", color = Accent)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { exportResult = null }) {
                                Text("Done", color = StudioTextSecondary)
                            }
                        },
                    )
                }
            }
        }
    }
}

private fun buildTimelineDescriptor(project: Project, store: ProjectStore): String = buildString {
    project.tracks.forEach { track ->
        append("TRACK\t").append(track.volume).append('\t').append(track.pan).append('\t')
        append(if (track.muted) '1' else '0').append('\t')
        append(if (track.solo) '1' else '0').append('\t')
        append(track.eqLowDb).append('\t').append(track.eqMidDb).append('\t')
        append(track.eqHighDb).append('\n')
    }
    append("MASTER\t").append(project.masterVolume).append('\n')
    project.tracks.forEachIndexed { index, track ->
        track.clips.forEach { clip ->
            append("CLIP\t").append(index).append('\t').append(clip.startMs).append('\t')
            append(store.clipFile(project, clip).absolutePath).append('\n')
        }
    }
}

private data class ExportResult(val file: File, val durationMs: Long)

private fun exportProject(
    context: Context,
    store: ProjectStore,
    project: Project,
): Pair<ExportResult?, String?> {
    val base = context.getExternalFilesDir(null) ?: context.filesDir
    val dir = File(base, "exports")
    if (!dir.exists() && !dir.mkdirs()) {
        return null to "Could not create the export folder."
    }
    val safeName = project.name.trim().lowercase()
        .replace(Regex("[^a-z0-9_-]+"), "_")
        .trim('_')
        .ifEmpty { "studio" }
        .take(32)
    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val file = File(dir, safeName + "_" + stamp + ".wav")
    val descriptor = buildTimelineDescriptor(project, store)
    val durationMs = AudioEngine.exportWav(descriptor, file.absolutePath)
    if (durationMs <= 0L) {
        file.delete()
        return null to "Export failed. Check that the clips still exist."
    }
    return ExportResult(file, durationMs) to null
}

private fun shareWav(context: Context, file: File) {
    try {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "audio/wav"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share mixdown"))
    } catch (e: Exception) {
        // Share sheet unavailable: the file still exists in exports/.
    }
}

private fun formatFileSize(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
    bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024f)
    else -> "$bytes B"
}

private fun importWav(
    context: Context,
    store: ProjectStore,
    projectId: String,
    uri: Uri,
    clipId: String,
    startMs: Long,
): Pair<Project?, String?> {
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
        return null to "Could not read the selected file."
    }
    val info = WavFiles.readInfo(file)
    if (info == null) {
        file.delete()
        return null to "Only WAV files (PCM or float) are supported."
    }
    val updated = store.addTrackWithClip(
        projectId,
        Clip(id = clipId, file = "clips/$clipId.wav", startMs = startMs, durationMs = info.durationMs),
    )
    if (updated == null) {
        file.delete()
        return null to "Could not add the track."
    }
    return updated to null
}

// Hand-drawn play/pause glyph: triangle while stopped, two bars while playing.
@Composable
private fun TransportGlyph(playing: Boolean) {
    val color = LocalContentColor.current
    Canvas(modifier = Modifier.size(14.dp)) {
        if (playing) {
            val barW = size.width * 0.26f
            val barH = size.height * 0.78f
            val top = (size.height - barH) / 2f
            drawRoundRect(
                color = color,
                topLeft = Offset(size.width * 0.16f, top),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(2.dp.toPx()),
            )
            drawRoundRect(
                color = color,
                topLeft = Offset(size.width * 0.58f, top),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(2.dp.toPx()),
            )
        } else {
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(size.width * 0.2f, size.height * 0.12f)
                lineTo(size.width * 0.86f, size.height * 0.5f)
                lineTo(size.width * 0.2f, size.height * 0.88f)
                close()
            }
            drawPath(path, color)
        }
    }
}

// Hand-drawn record glyph: filled circle while idle, rounded square while
// recording. Inherits the button's content colour for correct contrast.
@Composable
private fun RecordGlyph(recording: Boolean) {
    val color = LocalContentColor.current
    Canvas(modifier = Modifier.size(14.dp)) {
        if (recording) {
            drawRoundRect(
                color = color,
                topLeft = Offset(size.width * 0.18f, size.height * 0.18f),
                size = Size(size.width * 0.64f, size.height * 0.64f),
                cornerRadius = CornerRadius(2.dp.toPx()),
            )
        } else {
            drawCircle(
                color = color,
                radius = size.minDimension * 0.38f,
            )
        }
    }
}
