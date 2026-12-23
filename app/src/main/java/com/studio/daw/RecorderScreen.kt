package com.studio.daw

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.studio.audio.AudioEngine
import com.studio.data.ProjectStore
import com.studio.data.model.Clip
import com.studio.design.Accent
import com.studio.design.CardSurface
import com.studio.design.PillButton
import com.studio.design.StudioSurface
import com.studio.design.StudioTextPrimary
import com.studio.design.StudioTextSecondary
import com.studio.design.StudioTheme
import kotlinx.coroutines.delay
import java.util.UUID

// Phase P1 Studio screen: one audio track, mic recording to WAV, takes listed
// underneath with a simple preview player (MediaPlayer, P1 only). The
// multi-track timeline/mixer arrives in P2.
@Composable
fun RecorderScreen(
    projectId: String,
    store: ProjectStore,
    onBack: () -> Unit,
) {
    SystemBarIcons(darkIcons = false)
    val context = LocalContext.current

    var project by remember(projectId) { mutableStateOf(store.loadProject(projectId)) }
    var recording by remember(projectId) { mutableStateOf(false) }
    var elapsedMs by remember(projectId) { mutableStateOf(0L) }
    var activeClipId by remember(projectId) { mutableStateOf<String?>(null) }
    var status by remember(projectId) { mutableStateOf<String?>(null) }
    var previewClipId by remember(projectId) { mutableStateOf<String?>(null) }
    var previewPlayer by remember(projectId) { mutableStateOf<MediaPlayer?>(null) }

    fun stopPreview() {
        val player = previewPlayer
        previewPlayer = null
        previewClipId = null
        if (player != null) {
            try {
                player.stop()
            } catch (_: IllegalStateException) {
                // Already completed/released; nothing to stop.
            }
            player.release()
        }
    }

    // Stops the native recording and, if usable audio was captured, registers
    // the take in the project manifest. Safe to call from the Stop button,
    // back navigation, and the lifecycle observer below.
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
        val updated = store.addClip(
            projectId,
            Clip(id = clipId, file = "clips/$clipId.wav", durationMs = durationMs),
        )
        if (updated == null) {
            file.delete()
            status = "Could not save the take."
        } else {
            project = updated
            status = "Take saved."
        }
    }

    fun beginRecording() {
        if (recording) {
            return
        }
        stopPreview()
        val clipId = UUID.randomUUID().toString()
        val file = store.newClipFile(projectId, clipId)
        if (AudioEngine.startRecording(file.absolutePath)) {
            activeClipId = clipId
            elapsedMs = 0L
            recording = true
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

    fun togglePreview(clip: Clip) {
        val current = project ?: return
        if (previewClipId == clip.id) {
            stopPreview()
            return
        }
        stopPreview()
        val file = store.clipFile(current, clip)
        if (!file.exists()) {
            status = "The take's audio file is missing."
            return
        }
        var player: MediaPlayer? = null
        try {
            player = MediaPlayer()
            player.setDataSource(file.absolutePath)
            player.setOnCompletionListener { finished ->
                if (previewPlayer === finished) {
                    previewPlayer = null
                    previewClipId = null
                }
                finished.release()
            }
            player.prepare()
            player.start()
            previewPlayer = player
            previewClipId = clip.id
        } catch (e: Exception) {
            player?.release()
            previewPlayer = null
            previewClipId = null
            status = "Could not play the take."
        }
    }

    // UI-only timer; the persisted duration comes from the native WAV writer.
    LaunchedEffect(recording) {
        if (recording) {
            val startedAt = SystemClock.elapsedRealtime()
            while (true) {
                elapsedMs = SystemClock.elapsedRealtime() - startedAt
                delay(50L)
            }
        }
    }

    // Leaving the app (home, screen off, app switch) finalises the take rather
    // than keeping a background microphone capture alive without a service.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                stopPreview()
                if (recording || activeClipId != null) {
                    finishRecording()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopPreview()
            if (recording || activeClipId != null) {
                finishRecording()
            } else {
                AudioEngine.stopRecording()
            }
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
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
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
                val clips = current.tracks.flatMap { it.clips }
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = {
                                stopPreview()
                                if (recording || activeClipId != null) {
                                    finishRecording()
                                }
                                onBack()
                            },
                        ) {
                            Text(
                                text = "Projects",
                                style = MaterialTheme.typography.titleMedium,
                                color = StudioTextPrimary,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = current.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = StudioTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(end = 12.dp),
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = formatTimer(if (recording) elapsedMs else 0L),
                            style = MaterialTheme.typography.displayLarge,
                            color = StudioTextPrimary,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = if (recording) "Recording from microphone" else "Record a take",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (recording) Accent else StudioTextSecondary,
                        )
                        Spacer(Modifier.height(24.dp))
                        PillButton(
                            text = if (recording) "Stop" else "Record",
                            onClick = { toggleRecord() },
                            modifier = Modifier.width(184.dp),
                            containerColor = if (recording) StudioTextPrimary else Accent,
                            contentColor = if (recording) StudioSurface else CardSurface,
                            icon = { RecordGlyph(recording = recording) },
                        )
                        status?.let { message ->
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = message,
                                style = MaterialTheme.typography.bodySmall,
                                color = StudioTextSecondary,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                    }

                    if (clips.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = "TAKES",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioTextSecondary,
                            )
                            Spacer(Modifier.height(4.dp))
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 180.dp),
                            ) {
                                itemsIndexed(clips, key = { _, clip -> clip.id }) { index, clip ->
                                    TakeRow(
                                        title = "Take ${index + 1}",
                                        durationMs = clip.durationMs,
                                        playing = previewClipId == clip.id,
                                        onToggle = { togglePreview(clip) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TakeRow(
    title: String,
    durationMs: Long,
    playing: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = StudioTextPrimary,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = formatDuration(durationMs),
            style = MaterialTheme.typography.bodyMedium,
            color = StudioTextSecondary,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onToggle) {
            Text(
                text = if (playing) "Stop" else "Play",
                style = MaterialTheme.typography.titleMedium,
                color = StudioTextPrimary,
            )
        }
    }
}

// Hand-drawn transport glyph: filled circle while idle, rounded square while
// recording. Inherits the button's content colour for correct contrast.
@Composable
private fun RecordGlyph(recording: Boolean) {
    val color = LocalContentColor.current
    Canvas(modifier = Modifier.size(16.dp)) {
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
                radius = size.minDimension * 0.36f,
            )
        }
    }
}
