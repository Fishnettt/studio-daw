package com.studio.daw

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.studio.design.Accent
import com.studio.design.StudioBorder
import com.studio.design.StudioHairline
import com.studio.design.StudioMeterHigh
import com.studio.design.StudioMeterLow
import com.studio.design.StudioMeterMid
import com.studio.design.StudioPanel
import com.studio.design.StudioPanelRaised
import com.studio.design.StudioPanelSunken
import com.studio.design.StudioReadoutMedium
import com.studio.design.StudioReadoutSmall
import com.studio.design.StudioSectionLabel
import com.studio.design.StudioSurface
import com.studio.design.StudioTextMuted
import com.studio.design.StudioTextPrimary
import com.studio.design.StudioTextSecondary
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin

// Shared hardware-style chrome for the Studio shell: dark panels with thin
// borders, squared deck keys, LED meters, rotary knobs and faders. Sections
// stay visually separate instead of floating as rounded cards.
private val ControlShape = RoundedCornerShape(4.dp)

@Composable
internal fun Hairline(
    modifier: Modifier = Modifier,
    color: Color = StudioHairline,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(color),
    )
}

@Composable
internal fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    trailingColor: Color = StudioTextSecondary,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text.uppercase(),
            style = StudioSectionLabel,
            color = StudioTextSecondary,
            maxLines = 1,
        )
        if (trailing != null) {
            Spacer(Modifier.weight(1f))
            Text(
                text = trailing,
                style = StudioReadoutSmall,
                color = trailingColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun StudioPanel(
    modifier: Modifier = Modifier,
    color: Color = StudioPanel,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(color)
            .border(1.dp, StudioBorder, shape),
        content = content,
    )
}

@Composable
internal fun LedDot(
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 6.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(1.dp))
            .background(color),
    )
}

/**
 * Hardware tab strip: rectangular keys sharing one hairline frame, active tab
 * carries a 2 dp top accent line. Used for Record / Mix and bottom navigation.
 */
@Composable
internal fun StudioTabs(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 42.dp,
) {
    Row(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(4.dp))
            .background(StudioPanelSunken)
            .border(1.dp, StudioBorder, RoundedCornerShape(4.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labels.forEachIndexed { index, label ->
            val active = index == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(height)
                    .background(if (active) StudioPanelRaised else Color.Transparent)
                    .clickable(enabled = enabled) { if (!active) onSelect(index) }
                    .semantics {
                        role = Role.Tab
                        contentDescription = if (active) "$label, selected" else label
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (active) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(2.dp)
                            .background(Accent),
                    )
                }
                Text(
                    text = label.uppercase(),
                    style = StudioSectionLabel.copy(letterSpacing = 1.3.sp),
                    color = if (active) StudioTextPrimary else StudioTextSecondary,
                    maxLines = 1,
                )
            }
            if (index < labels.lastIndex) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(height)
                        .background(StudioHairline),
                )
            }
        }
    }
}

/**
 * Square deck key: icon above a tiny caps label. Transport keys and hardware
 * mode toggles use this instead of round floating buttons.
 */
@Composable
internal fun DeckButton(
    label: String,
    icon: StudioIconKind,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    enabled: Boolean = true,
    accent: Boolean = true,
    filled: Boolean = false,
    danger: Boolean = false,
    iconTint: Color = StudioTextPrimary,
    height: Dp = 52.dp,
    iconSize: Dp = 20.dp,
) {
    val activeColor = if (danger) Accent else Accent
    val bg = when {
        filled && enabled -> StudioTextPrimary
        active -> if (accent) activeColor.copy(alpha = 0.18f) else StudioPanelRaised
        else -> StudioPanelRaised
    }
    val borderColor = when {
        filled && enabled -> StudioTextPrimary
        active -> activeColor
        else -> StudioBorder
    }
    val contentColor = when {
        !enabled -> StudioTextMuted
        filled -> StudioSurface
        active && accent -> activeColor
        else -> iconTint
    }
    val shape = RoundedCornerShape(4.dp)
    Column(
        modifier = modifier
            .height(height)
            .clip(shape)
            .background(bg)
            .border(1.dp, borderColor, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics {
                role = Role.Button
                contentDescription = if (active) "$label, on" else label
            }
            .padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        StudioIcon(
            kind = icon,
            tint = contentColor,
            modifier = Modifier.size(iconSize),
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = label.uppercase(),
            style = StudioSectionLabel.copy(fontSize = 8.5.sp, letterSpacing = 0.8.sp),
            color = if (filled) StudioSurface.copy(alpha = 0.7f) else contentColor,
            maxLines = 1,
        )
    }
}

/** Horizontal hardware key: optional icon + label. Used in tool rows and panels. */
@Composable
internal fun BarButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: StudioIconKind? = null,
    active: Boolean = false,
    enabled: Boolean = true,
    accent: Boolean = true,
    danger: Boolean = false,
    height: Dp = 36.dp,
    contentDescription: String? = null,
) {
    val activeColor = if (danger) Accent else Accent
    val shape = RoundedCornerShape(4.dp)
    val contentColor = when {
        !enabled -> StudioTextMuted
        active && accent -> activeColor
        danger -> Accent
        else -> StudioTextPrimary
    }
    Row(
        modifier = modifier
            .height(height)
            .clip(shape)
            .background(if (enabled) StudioPanelRaised else StudioPanelRaised.copy(alpha = 0.4f))
            .border(1.dp, if (active) activeColor else StudioBorder, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics {
                role = Role.Button
                this.contentDescription = contentDescription ?: text
            }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            StudioIcon(
                kind = icon,
                tint = contentColor,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text.uppercase(),
            style = StudioSectionLabel.copy(fontSize = 10.sp, letterSpacing = 1.1.sp),
            color = contentColor,
            maxLines = 1,
        )
    }
}

/**
 * Rotary knob with an arc readout, 0..1. Drag vertically to change. When
 * [bipolar] is true the arc grows from the top-centre (useful for pan).
 */
@Composable
internal fun StudioKnob(
    value: Float,
    onChange: (Float) -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    color: Color = Accent,
    enabled: Boolean = true,
    bipolar: Boolean = false,
    size: Dp = 46.dp,
    onFinished: () -> Unit = {},
) {
    val latestValue by rememberUpdatedState(value)
    val latestOnChange by rememberUpdatedState(onChange)
    val latestOnFinished by rememberUpdatedState(onFinished)
    val density = LocalDensity.current
    val rangePx = with(density) { 140.dp.toPx() }

    Canvas(
        modifier = modifier
            .size(size)
            .semantics {
                role = Role.Button
                this.contentDescription = contentDescription
                progressBarRangeInfo = ProgressBarRangeInfo(value.coerceIn(0f, 1f), 0f..1f)
            }
            .pointerInput(enabled, bipolar) {
                if (!enabled) return@pointerInput
                var current = latestValue
                detectVerticalDragGestures(
                    onDragStart = { current = latestValue },
                    onDragEnd = { latestOnFinished() },
                    onDragCancel = { latestOnFinished() },
                ) { change, dragAmount ->
                    change.consume()
                    current = (current - dragAmount / rangePx).coerceIn(0f, 1f)
                    latestOnChange(current)
                }
            },
    ) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val r = this.size.minDimension / 2f - 3.dp.toPx()
        val stroke = 2.5.dp.toPx()
        drawCircle(StudioPanelSunken, r, Offset(cx, cy))
        drawCircle(StudioBorder, r, Offset(cx, cy), style = Stroke(1.dp.toPx()))
        val start = 135f
        val sweep = 270f
        drawArc(
            color = StudioBorder,
            startAngle = start,
            sweepAngle = sweep,
            useCenter = false,
            topLeft = Offset(cx - r, cy - r),
            size = Size(r * 2f, r * 2f),
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
        val knobColor = if (enabled) color else StudioTextMuted
        if (bipolar) {
            val delta = value.coerceIn(0f, 1f) * sweep - sweep / 2f
            if (abs(delta) > 0.5f) {
                drawArc(
                    color = knobColor,
                    startAngle = start + sweep / 2f,
                    sweepAngle = delta,
                    useCenter = false,
                    topLeft = Offset(cx - r, cy - r),
                    size = Size(r * 2f, r * 2f),
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
        } else {
            val sweepValue = sweep * value.coerceIn(0f, 1f)
            if (sweepValue > 0.5f) {
                drawArc(
                    color = knobColor,
                    startAngle = start,
                    sweepAngle = sweepValue,
                    useCenter = false,
                    topLeft = Offset(cx - r, cy - r),
                    size = Size(r * 2f, r * 2f),
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
        }
        val angle = Math.toRadians((start + sweep * value.coerceIn(0f, 1f)).toDouble())
        val dx = cos(angle).toFloat()
        val dy = sin(angle).toFloat()
        drawLine(
            color = if (enabled) StudioTextPrimary else StudioTextMuted,
            start = Offset(cx + dx * r * 0.22f, cy + dy * r * 0.22f),
            end = Offset(cx + dx * r * 0.66f, cy + dy * r * 0.66f),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawCircle(knobColor, r * 0.13f, Offset(cx, cy))
    }
}

@Composable
internal fun LabeledKnob(
    label: String,
    valueText: String,
    value: Float,
    onChange: (Float) -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    color: Color = Accent,
    enabled: Boolean = true,
    bipolar: Boolean = false,
    size: Dp = 44.dp,
    onFinished: () -> Unit = {},
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        StudioKnob(
            value = value,
            onChange = onChange,
            contentDescription = contentDescription,
            color = color,
            enabled = enabled,
            bipolar = bipolar,
            size = size,
            onFinished = onFinished,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label.uppercase(),
            style = StudioSectionLabel.copy(fontSize = 8.5.sp, letterSpacing = 0.9.sp),
            color = StudioTextSecondary,
            maxLines = 1,
        )
        Text(
            text = valueText,
            style = StudioReadoutSmall.copy(fontSize = 10.sp),
            color = if (enabled) StudioTextPrimary else StudioTextMuted,
            maxLines = 1,
        )
    }
}

/**
 * Vertical channel fader with a recessed rail, tick marks and a wide cap.
 * Value is 0..1 (linear gain).
 */
@Composable
internal fun StudioFader(
    value: Float,
    color: Color,
    onChange: (Float) -> Unit,
    onFinished: () -> Unit,
    contentDescription: String,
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
            .semantics {
                role = Role.Button
                this.contentDescription = contentDescription
                progressBarRangeInfo = ProgressBarRangeInfo(value.coerceIn(0f, 1f), 0f..1f)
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
        val inset = 12.dp.toPx()
        val top = inset
        val bottom = size.height - inset
        val cx = size.width / 2f
        val railWidth = 6.dp.toPx()
        val railLeft = cx - railWidth / 2f

        // Tick scale on the left of the rail (every 25%).
        for (i in 0..4) {
            val y = bottom - (bottom - top) * (i / 4f)
            val tickW = if (i == 0 || i == 4) 8.dp.toPx() else 5.dp.toPx()
            drawLine(
                color = StudioBorder,
                start = Offset(cx - railWidth / 2f - 4.dp.toPx() - tickW, y),
                end = Offset(cx - railWidth / 2f - 4.dp.toPx(), y),
                strokeWidth = 1.dp.toPx(),
            )
        }

        // Recessed rail.
        drawRoundRect(
            color = StudioPanelSunken,
            topLeft = Offset(railLeft, top),
            size = Size(railWidth, bottom - top),
            cornerRadius = CornerRadius(railWidth / 2f),
        )
        drawRoundRect(
            color = StudioBorder,
            topLeft = Offset(railLeft, top),
            size = Size(railWidth, bottom - top),
            cornerRadius = CornerRadius(railWidth / 2f),
            style = Stroke(1.dp.toPx()),
        )

        val level = value.coerceIn(0f, 1f)
        val y = bottom - (bottom - top) * level
        // Filled lower part of the rail.
        drawRoundRect(
            color = color.copy(alpha = 0.55f),
            topLeft = Offset(railLeft + 1.dp.toPx(), y),
            size = Size(railWidth - 2.dp.toPx(), (bottom - y).coerceAtLeast(0f)),
            cornerRadius = CornerRadius(railWidth / 2f),
        )

        // Fader cap: dark body, colour-tinted edge, white centre line.
        val capHalfW = 14.dp.toPx()
        val capHalfH = 8.dp.toPx()
        drawRoundRect(
            color = StudioPanelRaised,
            topLeft = Offset(cx - capHalfW, y - capHalfH),
            size = Size(capHalfW * 2f, capHalfH * 2f),
            cornerRadius = CornerRadius(3.dp.toPx()),
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(cx - capHalfW, y - capHalfH),
            size = Size(capHalfW * 2f, capHalfH * 2f),
            cornerRadius = CornerRadius(3.dp.toPx()),
            style = Stroke(1.5.dp.toPx()),
        )
        drawLine(
            color = StudioTextPrimary,
            start = Offset(cx - 8.dp.toPx(), y),
            end = Offset(cx + 8.dp.toPx(), y),
            strokeWidth = 1.5.dp.toPx(),
            cap = StrokeCap.Round,
        )
    }
}

private fun peakToLevel(peak: Float): Float {
    val clamped = peak.coerceIn(0f, 1f)
    return if (clamped <= 0.0001f) {
        0f
    } else {
        ((20f * log10(clamped) + 60f) / 60f).coerceIn(0f, 1f)
    }
}

/** Segmented LED peak meter driven by the real engine peak (0..1). */
@Composable
internal fun VerticalMeter(
    peak: Float,
    modifier: Modifier = Modifier,
    segments: Int = 14,
) {
    val level = peakToLevel(peak)
    Canvas(modifier = modifier) {
        if (segments <= 0) return@Canvas
        val gap = 1.5.dp.toPx()
        val segH = ((size.height - gap * (segments - 1)) / segments).coerceAtLeast(1f)
        val litCount = (level * segments).toInt().coerceIn(if (level > 0.001f) 1 else 0, segments)
        for (i in 0 until segments) {
            val fraction = (i + 1).toFloat() / segments
            val color = when {
                fraction > 0.9f -> StudioMeterHigh
                fraction > 0.72f -> StudioMeterMid
                else -> StudioMeterLow
            }
            val y = size.height - (i + 1) * segH - i * gap
            drawRoundRect(
                color = color.copy(alpha = if (i < litCount) 1f else 0.14f),
                topLeft = Offset(0f, y),
                size = Size(size.width, segH),
                cornerRadius = CornerRadius(1.dp.toPx()),
            )
        }
    }
}

/** Thin horizontal LED meter used in track headers. */
@Composable
internal fun HorizontalMeter(
    peak: Float,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val level = peakToLevel(peak)
    Box(
        modifier = modifier
            .height(3.dp)
            .clip(RoundedCornerShape(1.dp))
            .background(StudioPanelSunken),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(level)
                .height(3.dp)
                .background(if (level > 0.9f) StudioMeterHigh else color),
        )
    }
}
