package com.studio.design

import androidx.compose.ui.graphics.Color

// Studio shell tokens: OLED-friendly near-black so track colours stay the only
// saturated hues on screen. Never swap these for a light palette inside Studio.
val StudioSurface = Color(0xFF0D0E11)
val StudioSurfaceElevated = Color(0xFF16181D)
val StudioBorder = Color(0xFF262A33)
val StudioTextPrimary = Color(0xFFF0F3F5)
val StudioTextSecondary = Color(0xFF8B919E)

// Track colour is data visualisation, not decoration: the same track must carry
// the same colour in the timeline, mixer strip and track header (P2).
val TrackColors: List<Color> = listOf(
    Color(0xFFFF334B), // signature red
    Color(0xFFFF8A3D), // orange
    Color(0xFFF2C94C), // yellow
    Color(0xFF27AE60), // green
    Color(0xFF2D9CDB), // blue
    Color(0xFF9B51E0), // purple
    Color(0xFFE91E8C), // magenta
    Color(0xFF00B8A9), // teal
)

// Interaction semantics for surfaces outside the Studio editor, e.g. the
// Project Browser and Settings (P1/P4).
val PageBackground = Color(0xFFF0F3F5)
val CardSurface = Color(0xFFFFFFFF)
val PrimaryAction = Color(0xFF0D0E11)
val Accent = Color(0xFFFF334B)
