package com.studio.daw

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studio.design.Accent
import com.studio.design.StudioBorder
import com.studio.design.StudioPanelRaised
import com.studio.design.StudioTextPrimary

// Hand-drawn vector icons (no icon font dependency, no emoji): consistent
// 24 dp grid, round joins/caps, tinted by the caller.
enum class StudioIconKind {
    Back, Undo, Redo, More, Play, Pause, Record, Stop, Rewind,
    Loop, Click, Mixer, Plus, Trash, Scissors, Copy, Close,
    Up, Down, Export, Import, Minus, Check, Home, Library, Template, Chevron,
}

@Composable
fun StudioIcon(
    kind: StudioIconKind,
    tint: Color,
    modifier: Modifier = Modifier,
    stroke: Dp = 2.dp,
) {
    Canvas(modifier = modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val sw = stroke.toPx()
        fun o(x: Float, y: Float) = Offset(x * w, y * h)
        val strokeStyle = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float, style: Stroke = strokeStyle) {
            drawLine(tint, o(x1, y1), o(x2, y2), strokeWidth = style.width, cap = style.cap)
        }
        fun poly(points: List<Pair<Float, Float>>, close: Boolean = false, fill: Boolean = false) {
            val path = Path().apply {
                points.forEachIndexed { i, (x, y) ->
                    if (i == 0) moveTo(x * w, y * h) else lineTo(x * w, y * h)
                }
                if (close) close()
            }
            if (fill) drawPath(path, tint) else drawPath(path, tint, style = strokeStyle)
        }

        when (kind) {
            StudioIconKind.Back -> poly(listOf(0.62f to 0.16f, 0.28f to 0.5f, 0.62f to 0.84f))
            StudioIconKind.Undo -> {
                val path = Path().apply {
                    moveTo(0.78f * w, 0.80f * h)
                    cubicTo(0.78f * w, 0.46f * h, 0.58f * w, 0.34f * h, 0.26f * w, 0.36f * h)
                }
                drawPath(path, tint, style = strokeStyle)
                poly(listOf(0.42f to 0.20f, 0.26f to 0.36f, 0.42f to 0.52f))
            }
            StudioIconKind.Redo -> {
                val path = Path().apply {
                    moveTo(0.22f * w, 0.80f * h)
                    cubicTo(0.22f * w, 0.46f * h, 0.42f * w, 0.34f * h, 0.74f * w, 0.36f * h)
                }
                drawPath(path, tint, style = strokeStyle)
                poly(listOf(0.58f to 0.20f, 0.74f to 0.36f, 0.58f to 0.52f))
            }
            StudioIconKind.More -> {
                for (x in listOf(0.22f, 0.5f, 0.78f)) {
                    drawCircle(tint, radius = 0.085f * w, center = o(x, 0.5f))
                }
            }
            StudioIconKind.Play -> poly(
                listOf(0.26f to 0.14f, 0.86f to 0.5f, 0.26f to 0.86f), close = true, fill = true,
            )
            StudioIconKind.Pause -> {
                drawRoundRect(tint, o(0.22f, 0.16f), Size(0.20f * w, 0.68f * h), CornerRadius(0.05f * w))
                drawRoundRect(tint, o(0.58f, 0.16f), Size(0.20f * w, 0.68f * h), CornerRadius(0.05f * w))
            }
            StudioIconKind.Record -> drawCircle(tint, radius = 0.31f * w, center = o(0.5f, 0.5f))
            StudioIconKind.Stop -> drawRoundRect(
                tint, o(0.22f, 0.22f), Size(0.56f * w, 0.56f * h), CornerRadius(0.08f * w),
            )
            StudioIconKind.Rewind -> {
                drawRoundRect(tint, o(0.16f, 0.2f), Size(0.09f * w, 0.6f * h), CornerRadius(0.03f * w))
                poly(listOf(0.86f to 0.18f, 0.36f to 0.5f, 0.86f to 0.82f), close = true, fill = true)
            }
            StudioIconKind.Loop -> {
                line(0.26f, 0.32f, 0.74f, 0.32f)
                poly(listOf(0.60f to 0.17f, 0.76f to 0.32f, 0.60f to 0.47f))
                line(0.74f, 0.68f, 0.26f, 0.68f)
                poly(listOf(0.40f to 0.53f, 0.24f to 0.68f, 0.40f to 0.83f))
            }
            StudioIconKind.Click -> {
                poly(listOf(0.22f to 0.84f, 0.50f to 0.16f, 0.78f to 0.84f), close = true)
                line(0.50f, 0.30f, 0.68f, 0.68f)
                drawCircle(tint, radius = 1.8.dp.toPx(), center = o(0.50f, 0.22f))
            }
            StudioIconKind.Mixer -> {
                val xs = listOf(0.24f to 0.34f, 0.5f to 0.64f, 0.76f to 0.44f)
                for ((x, knobY) in xs) {
                    line(x, 0.14f, x, 0.86f, Stroke(sw * 0.8f, cap = StrokeCap.Round))
                    drawCircle(tint, radius = 0.09f * w, center = o(x, knobY))
                }
            }
            StudioIconKind.Plus -> {
                line(0.5f, 0.2f, 0.5f, 0.8f)
                line(0.2f, 0.5f, 0.8f, 0.5f)
            }
            StudioIconKind.Minus -> line(0.2f, 0.5f, 0.8f, 0.5f)
            StudioIconKind.Check -> poly(listOf(0.2f to 0.52f, 0.42f to 0.74f, 0.82f to 0.28f))
            StudioIconKind.Trash -> {
                line(0.16f, 0.28f, 0.84f, 0.28f)
                poly(listOf(0.4f to 0.16f, 0.6f to 0.16f))
                poly(listOf(0.26f to 0.28f, 0.3f to 0.86f, 0.7f to 0.86f, 0.74f to 0.28f))
                line(0.42f, 0.42f, 0.42f, 0.72f)
                line(0.58f, 0.42f, 0.58f, 0.72f)
            }
            StudioIconKind.Scissors -> {
                drawCircle(tint, radius = 0.13f * w, center = o(0.28f, 0.74f), style = strokeStyle)
                drawCircle(tint, radius = 0.13f * w, center = o(0.72f, 0.74f), style = strokeStyle)
                line(0.37f, 0.62f, 0.72f, 0.16f)
                line(0.63f, 0.62f, 0.28f, 0.16f)
            }
            StudioIconKind.Copy -> {
                drawRoundRect(
                    tint, o(0.38f, 0.14f), Size(0.46f * w, 0.56f * h),
                    CornerRadius(0.08f * w), style = strokeStyle,
                )
                drawRoundRect(
                    tint, o(0.16f, 0.30f), Size(0.46f * w, 0.56f * h),
                    CornerRadius(0.08f * w), style = strokeStyle,
                )
            }
            StudioIconKind.Close -> {
                line(0.24f, 0.24f, 0.76f, 0.76f)
                line(0.76f, 0.24f, 0.24f, 0.76f)
            }
            StudioIconKind.Up -> poly(listOf(0.2f to 0.62f, 0.5f to 0.32f, 0.8f to 0.62f))
            StudioIconKind.Down -> poly(listOf(0.2f to 0.38f, 0.5f to 0.68f, 0.8f to 0.38f))
            StudioIconKind.Export -> {
                line(0.5f, 0.72f, 0.5f, 0.2f)
                poly(listOf(0.32f to 0.38f, 0.5f to 0.20f, 0.68f to 0.38f))
                poly(listOf(0.18f to 0.62f, 0.18f to 0.84f, 0.82f to 0.84f, 0.82f to 0.62f))
            }
            StudioIconKind.Import -> {
                line(0.5f, 0.2f, 0.5f, 0.68f)
                poly(listOf(0.32f to 0.52f, 0.5f to 0.70f, 0.68f to 0.52f))
                poly(listOf(0.18f to 0.62f, 0.18f to 0.84f, 0.82f to 0.84f, 0.82f to 0.62f))
            }
            StudioIconKind.Home -> {
                poly(listOf(0.14f to 0.5f, 0.5f to 0.16f, 0.86f to 0.5f))
                poly(listOf(0.24f to 0.44f, 0.24f to 0.84f, 0.76f to 0.84f, 0.76f to 0.44f))
            }
            StudioIconKind.Library -> {
                poly(listOf(0.14f to 0.32f, 0.42f to 0.32f, 0.5f to 0.42f, 0.86f to 0.42f, 0.86f to 0.82f, 0.14f to 0.82f), close = true)
                line(0.14f, 0.48f, 0.86f, 0.48f)
            }
            StudioIconKind.Template -> {
                poly(listOf(0.16f to 0.2f, 0.84f to 0.2f, 0.84f to 0.8f, 0.16f to 0.8f), close = true)
                line(0.16f, 0.38f, 0.84f, 0.38f)
                line(0.42f, 0.38f, 0.42f, 0.8f)
                line(0.42f, 0.59f, 0.84f, 0.59f)
            }
            StudioIconKind.Chevron -> poly(listOf(0.38f to 0.2f, 0.66f to 0.5f, 0.38f to 0.8f))
        }
    }
}

/** 48 dp touch-target icon button with an optional circular background. */
@Composable
fun StudioIconButton(
    kind: StudioIconKind,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = StudioTextPrimary,
    active: Boolean = false,
    activeTint: Color = Accent,
    background: Color = Color.Transparent,
    iconSize: Dp = 22.dp,
) {
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(background)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics {
                this.contentDescription = contentDescription
                role = Role.Button
            },
        contentAlignment = Alignment.Center,
    ) {
        StudioIcon(
            kind = kind,
            tint = if (!enabled) tint.copy(alpha = 0.3f) else if (active) activeTint else tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

/** Compact 40 dp high text chip used for Snap / tempo / info-strip controls. */
@Composable
fun StudioChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    activeColor: Color = Accent,
    contentDescription: String? = null,
) {
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier = modifier
            .height(36.dp)
            .clip(shape)
            .background(if (active) activeColor.copy(alpha = 0.16f) else StudioPanelRaised)
            .border(1.dp, if (active) activeColor.copy(alpha = 0.75f) else StudioBorder, shape)
            .clickable(onClick = onClick)
            .semantics {
                if (contentDescription != null) this.contentDescription = contentDescription
                role = Role.Button
            }
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.4.sp),
            color = if (active) activeColor else StudioTextPrimary,
            maxLines = 1,
        )
    }
}

/** 40 dp high labelled action chip for the selected-clip bar. */
@Composable
fun StudioActionChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: StudioIconKind? = null,
    enabled: Boolean = true,
    tint: Color = StudioTextPrimary,
    container: Color = StudioPanelRaised,
) {
    val shape = RoundedCornerShape(4.dp)
    Row(
        modifier = modifier
            .height(38.dp)
            .clip(shape)
            .background(if (enabled) container else container.copy(alpha = 0.4f))
            .border(1.dp, StudioBorder, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics {
                role = Role.Button
                contentDescription = text
            }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        val c = if (enabled) tint else tint.copy(alpha = 0.35f)
        if (icon != null) {
            StudioIcon(kind = icon, tint = c, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = c,
            maxLines = 1,
        )
    }
}
