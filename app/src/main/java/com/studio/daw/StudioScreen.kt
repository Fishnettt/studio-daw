package com.studio.daw

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import com.studio.design.Accent
import com.studio.design.PillButton
import com.studio.design.StudioSurface
import com.studio.design.StudioTextSecondary

// Phase P0 screen: the only interactive element is the engine's Play/Stop
// button. Everything visual comes from core:design tokens.
@Composable
fun StudioScreen(
    running: Boolean,
    failed: Boolean,
    onToggle: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioSurface)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(20.dp))
            Text(
                text = "STUDIO",
                style = MaterialTheme.typography.labelSmall,
                color = StudioTextSecondary,
            )

            Spacer(Modifier.weight(1f))

            PillButton(
                text = if (running) "Stop" else "Play",
                onClick = onToggle,
                modifier = Modifier.width(184.dp),
                icon = { TransportGlyph(playing = running) },
            )

            Spacer(Modifier.height(16.dp))

            Text(
                text = when {
                    running -> "Engine running · outputting silence"
                    failed -> "Audio engine failed to start"
                    else -> "Engine stopped"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (failed && !running) Accent else StudioTextSecondary,
            )

            Spacer(Modifier.weight(1f))
        }
    }
}

// Hand-drawn transport glyph: no emoji or icon font, and it inherits the
// button's content colour so contrast stays correct.
@Composable
private fun TransportGlyph(playing: Boolean) {
    val color = LocalContentColor.current
    Canvas(modifier = Modifier.size(18.dp)) {
        if (playing) {
            drawRoundRect(
                color = color,
                topLeft = Offset(size.width * 0.22f, size.height * 0.22f),
                size = Size(size.width * 0.56f, size.height * 0.56f),
                cornerRadius = CornerRadius(2.dp.toPx()),
            )
        } else {
            val triangle = Path().apply {
                moveTo(size.width * 0.24f, size.height * 0.14f)
                lineTo(size.width * 0.86f, size.height * 0.50f)
                lineTo(size.width * 0.24f, size.height * 0.86f)
                close()
            }
            drawPath(triangle, color)
        }
    }
}
